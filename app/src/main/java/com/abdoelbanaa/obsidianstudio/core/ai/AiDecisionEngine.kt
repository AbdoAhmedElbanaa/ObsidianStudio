package com.abdoelbanaa.obsidianstudio.core.ai

import kotlin.math.roundToInt

sealed class AiActionDirective {
    data object None : AiActionDirective()
    data class PromptUser(
        val targetClass: AiWorkloadClass,
        val confidencePct: Int,
        val features: AiFeatureVector
    ) : AiActionDirective()

    data class ApplySilent(
        val targetClass: AiWorkloadClass,
        val confidencePct: Int,
        val features: AiFeatureVector,
        val reason: String
    ) : AiActionDirective()

    data class RestorePrevious(
        val restoreProfileId: String,
        val exitedClass: AiWorkloadClass
    ) : AiActionDirective()
}

class AiDecisionEngine {

    private var candidateClass: AiWorkloadClass? = null
    private var candidateSinceMs: Long = 0L

    var activeBoostedClass: AiWorkloadClass? = null
        private set
    private var savedBaselineProfileId: String = "stock_obsidian"
    private var exitIdleSinceMs: Long = 0L

    private val lastPromptedByKey = HashMap<String, Long>()

    fun baselineProfileId(): String = savedBaselineProfileId

    fun computeScheduleBias(config: AiConfig, hour24: Int): Pair<String, FloatArray> {
        val bias = FloatArray(6)
        val tags = mutableListOf<String>()

        if (config.nightQuietWindow.isActiveAt(hour24)) {
            bias[AiWorkloadClass.IDLE_BATTERY.kernelId] += 0.45f
            bias[AiWorkloadClass.GAMING.kernelId] -= 0.15f
            tags.add("Night Quiet")
        }
        if (config.workCodingWindow.isActiveAt(hour24)) {
            bias[AiWorkloadClass.HEAVY_COMPUTE.kernelId] += 0.30f
            bias[AiWorkloadClass.DAILY_SMOOTH.kernelId] += 0.15f
            tags.add("Work/Dev")
        }
        if (config.gamingPrimeWindow.isActiveAt(hour24)) {
            bias[AiWorkloadClass.GAMING.kernelId] += 0.35f
            tags.add("Gaming Prime")
        }
        return tags.joinToString(" · ") to bias
    }

    fun evaluate(
        nowMs: Long,
        hour24: Int,
        config: AiConfig,
        features: AiFeatureVector,
        kernelLink: KernelAiTelemetry,
        currentActiveProfileId: String,
        appMemory: AiAppMemoryEntry?,
        perAppRuleActive: Boolean = false
    ): Pair<AiInferenceResult, AiActionDirective> {
        val t0 = System.nanoTime()
        val (schedTag, schedBias) = computeScheduleBias(config, hour24)

        val (rawWinner, probs) = ObsidianNeuralModel.infer(
            features = features,
            appMemory = appMemory,
            scheduleBias = schedBias,
            thermalTempTriggerC = config.thermalTempTriggerC,
            thermalSlopeTrigger = config.thermalSlopeTriggerCPerMin,
            lowBatThresholdPct = config.lowBatteryThresholdPct
        )
        val infUs = ((System.nanoTime() - t0) / 1000L).coerceAtLeast(1L)

        val hasKernelOverride = kernelLink.available && kernelLink.overrideClass in 0..5
        val winner = if (hasKernelOverride) AiWorkloadClass.fromKernelId(kernelLink.overrideClass) else rawWinner
        val confPct = if (hasKernelOverride) 100 else ((probs[winner] ?: 0f) * 100f).roundToInt().coerceIn(0, 100)

        val result = AiInferenceResult(
            timestampMs = nowMs,
            winner = winner,
            confidencePct = confPct,
            probabilities = probs.mapKeys { it.key.kernelName },
            inferenceMicros = infUs,
            features = features,
            kernelLink = kernelLink,
            activeScheduleTag = schedTag,
            currentlyBoostedClass = activeBoostedClass,
            decisionReason = when {
                hasKernelOverride -> "Kernel Override"
                perAppRuleActive -> "Per-App Rule Active"
                features.fastChargeGuardActive -> "FastCharge Thermal Guard"
                else -> ""
            }
        )

        if (!config.enabled || config.operatingMode == AiOperatingMode.SHADOW) {
            return result to AiActionDirective.None
        }

        // 1. Check exit auto-restore if currently boosted into any workload
        val boosted = activeBoostedClass
        if (boosted != null && config.autoRestoreOnExit && !hasKernelOverride) {
            val stillInBoosted = when (boosted) {
                AiWorkloadClass.GAMING -> (winner == AiWorkloadClass.GAMING) ||
                    (features.isGameCategory && features.gpuBusyPct >= 18f)
                AiWorkloadClass.HEAVY_COMPUTE -> (winner == AiWorkloadClass.HEAVY_COMPUTE) ||
                    (features.isDevComputeApp && (features.bigLoadPct >= 45f || features.littleLoadPct >= 55f))
                AiWorkloadClass.MEDIA -> (winner == AiWorkloadClass.MEDIA) ||
                    (features.isMediaApp && !features.isGameCategory && features.bigLoadPct < 55f)
                AiWorkloadClass.THERMAL_GUARD -> (winner == AiWorkloadClass.THERMAL_GUARD) ||
                    features.fastChargeGuardActive ||
                    features.socTempC >= (config.thermalTempTriggerC - 3.5f)
                AiWorkloadClass.IDLE_BATTERY -> (winner == AiWorkloadClass.IDLE_BATTERY) ||
                    (!features.isCharging && features.batteryPct in 1..(config.lowBatteryThresholdPct + 3))
                AiWorkloadClass.DAILY_SMOOTH -> true
            }
            if (!stillInBoosted) {
                if (exitIdleSinceMs == 0L) {
                    exitIdleSinceMs = nowMs
                } else if (nowMs - exitIdleSinceMs >= config.exitRestoreSeconds * 1000L) {
                    val exited = boosted
                    activeBoostedClass = null
                    exitIdleSinceMs = 0L
                    return result.copy(currentlyBoostedClass = null) to AiActionDirective.RestorePrevious(
                        restoreProfileId = savedBaselineProfileId,
                        exitedClass = exited
                    )
                }
            } else {
                exitIdleSinceMs = 0L
            }
        }

        // 2. If a manual Per-App Profile rule owns this foreground app, let it run unless THERMAL_GUARD intervenes
        if (perAppRuleActive && winner != AiWorkloadClass.THERMAL_GUARD && !hasKernelOverride) {
            candidateClass = null
            candidateSinceMs = 0L
            return result to AiActionDirective.None
        }

        val nightQuiet = config.nightQuietWindow.isActiveAt(hour24)

        // 3. Actionable classes: GAMING, HEAVY_COMPUTE, MEDIA, THERMAL_GUARD, IDLE_BATTERY
        val isActionable = when (winner) {
            AiWorkloadClass.GAMING -> true
            AiWorkloadClass.HEAVY_COMPUTE -> true
            AiWorkloadClass.MEDIA -> config.mediaPackEnabled &&
                (config.mediaProfileId != currentActiveProfileId || config.mediaDcDimming || hasKernelOverride)
            AiWorkloadClass.THERMAL_GUARD -> config.thermalGuardEnabled &&
                (hasKernelOverride ||
                    features.fastChargeGuardActive ||
                    features.socTempC >= config.thermalTempTriggerC ||
                    features.tempSlopeCPerMin >= config.thermalSlopeTriggerCPerMin)
            AiWorkloadClass.IDLE_BATTERY -> hasKernelOverride ||
                (config.lowBatteryGuardEnabled &&
                    !features.isCharging && features.batteryPct in 1..config.lowBatteryThresholdPct) ||
                (nightQuiet && config.nightWakelockBoost && !features.isGameCategory &&
                    features.gpuBusyPct < 15f && features.bigLoadPct < 20f)
            AiWorkloadClass.DAILY_SMOOTH -> false
        }

        if (!isActionable || confPct < config.confidenceThresholdPct || winner == activeBoostedClass) {
            if (winner != candidateClass) {
                candidateClass = null
                candidateSinceMs = 0L
            }
            return result to AiActionDirective.None
        }

        // 4. Entry Hold debounce (Thermal Guard escalates faster: 2s max; Kernel Override immediate)
        if (!hasKernelOverride) {
            if (winner != candidateClass) {
                candidateClass = winner
                candidateSinceMs = nowMs
                return result to AiActionDirective.None
            }
            val reqHoldMs = if (winner == AiWorkloadClass.THERMAL_GUARD) {
                minOf(config.entryHoldSeconds, 2) * 1000L
            } else {
                config.entryHoldSeconds * 1000L
            }
            if (nowMs - candidateSinceMs < reqHoldMs) {
                return result to AiActionDirective.None
            }
        }

        // 5. Respect app-level IGNORE policy (except critical Thermal Guard & manual kernel override)
        if (appMemory?.policy == AiAppPolicy.IGNORE && winner != AiWorkloadClass.THERMAL_GUARD && !hasKernelOverride) {
            return result to AiActionDirective.None
        }

        // 6. Decide Silent Auto vs Interactive Prompt
        val forceSilentAuto = when (config.operatingMode) {
            AiOperatingMode.AUTONOMOUS -> true
            AiOperatingMode.HYBRID -> hasKernelOverride ||
                (appMemory?.policy == AiAppPolicy.AUTO) ||
                (winner == AiWorkloadClass.THERMAL_GUARD) ||
                (winner == AiWorkloadClass.IDLE_BATTERY && nightQuiet)
            AiOperatingMode.ADVISORY -> hasKernelOverride
            AiOperatingMode.SHADOW -> return result to AiActionDirective.None
        }

        if (forceSilentAuto) {
            if (activeBoostedClass == null) {
                savedBaselineProfileId = currentActiveProfileId
            }
            activeBoostedClass = winner
            exitIdleSinceMs = 0L
            candidateClass = null
            val reason = when {
                hasKernelOverride -> "Kernel Override"
                features.fastChargeGuardActive && winner == AiWorkloadClass.THERMAL_GUARD -> "FastCharge Thermal Guard"
                appMemory?.policy == AiAppPolicy.AUTO -> "Whitelisted Auto App"
                winner == AiWorkloadClass.IDLE_BATTERY && nightQuiet -> "Night Quiet Saver"
                else -> config.operatingMode.titleEn
            }
            return result.copy(currentlyBoostedClass = winner, decisionReason = reason) to AiActionDirective.ApplySilent(
                targetClass = winner,
                confidencePct = confPct,
                features = features,
                reason = reason
            )
        }

        // 7. Prompt mode — suppress prompts during Night Quiet Window (except thermal emergency)
        if (nightQuiet && winner != AiWorkloadClass.THERMAL_GUARD) {
            return result to AiActionDirective.None
        }

        val promptKey = "${winner.kernelName}:${features.foregroundPackage}"
        val lastPrompt = lastPromptedByKey[promptKey]
        val cooldownMs = config.notificationCooldownMinutes * 60_000L
        if (lastPrompt != null && nowMs - lastPrompt < cooldownMs) {
            return result to AiActionDirective.None
        }

        lastPromptedByKey[promptKey] = nowMs
        candidateClass = null
        return result to AiActionDirective.PromptUser(
            targetClass = winner,
            confidencePct = confPct,
            features = features
        )
    }

    fun markManuallyActivated(targetClass: AiWorkloadClass, baselineProfileId: String) {
        if (activeBoostedClass == null) {
            savedBaselineProfileId = baselineProfileId
        }
        activeBoostedClass = targetClass
        exitIdleSinceMs = 0L
        candidateClass = null
    }

    fun requestManualRestore(): Pair<String, AiWorkloadClass>? {
        val exited = activeBoostedClass ?: return null
        val baseline = savedBaselineProfileId
        activeBoostedClass = null
        exitIdleSinceMs = 0L
        candidateClass = null
        candidateSinceMs = 0L
        return baseline to exited
    }

    fun syncExternalBaselineProfile(profileId: String) {
        if (profileId.isBlank()) return
        savedBaselineProfileId = profileId
    }

    fun clearCooldowns() {
        lastPromptedByKey.clear()
        candidateClass = null
        activeBoostedClass = null
        exitIdleSinceMs = 0L
    }

    companion object {
        fun computeOnlineFeedback(
            existing: AiAppMemoryEntry?,
            packageName: String,
            appLabel: String,
            workload: AiWorkloadClass,
            accepted: Boolean,
            alwaysAuto: Boolean
        ): AiAppMemoryEntry {
            val base = existing ?: AiAppMemoryEntry(packageName = packageName, appLabel = appLabel)
            val delta = if (accepted) 0.35f else -0.45f
            val newGameBias = if (workload == AiWorkloadClass.GAMING) {
                (base.gamingBias + delta).coerceIn(-2.0f, 2.0f)
            } else base.gamingBias
            val newComputeBias = if (workload == AiWorkloadClass.HEAVY_COMPUTE) {
                (base.computeBias + delta).coerceIn(-2.0f, 2.0f)
            } else base.computeBias
            val newMediaBias = if (workload == AiWorkloadClass.MEDIA) {
                (base.mediaBias + delta).coerceIn(-2.0f, 2.0f)
            } else base.mediaBias
            val nextPolicy = when {
                alwaysAuto -> AiAppPolicy.AUTO
                !accepted && base.dismissCount + 1 >= 3 -> AiAppPolicy.IGNORE
                else -> base.policy
            }
            return base.copy(
                appLabel = appLabel.ifBlank { base.appLabel },
                policy = nextPolicy,
                gamingBias = newGameBias,
                computeBias = newComputeBias,
                mediaBias = newMediaBias,
                acceptCount = base.acceptCount + if (accepted) 1 else 0,
                dismissCount = base.dismissCount + if (!accepted) 1 else 0,
                lastSeenMs = System.currentTimeMillis()
            )
        }
    }
}

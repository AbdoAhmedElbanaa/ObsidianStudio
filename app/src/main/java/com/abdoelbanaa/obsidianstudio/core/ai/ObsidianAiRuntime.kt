package com.abdoelbanaa.obsidianstudio.core.ai

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import androidx.core.app.NotificationCompat
import com.abdoelbanaa.obsidianstudio.MainActivity
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.R
import com.abdoelbanaa.obsidianstudio.core.data.AppPreferences
import com.abdoelbanaa.obsidianstudio.core.data.ObsidianDatabase
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelRepository
import com.abdoelbanaa.obsidianstudio.core.model.AppLanguage
import com.abdoelbanaa.obsidianstudio.core.model.HardwareSnapshot
import com.abdoelbanaa.obsidianstudio.core.profiles.ProfileEngine
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import com.abdoelbanaa.obsidianstudio.service.AiNotificationActionReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ObsidianAiRuntime(
    private val context: Context,
    private val db: ObsidianDatabase,
    private val prefs: AppPreferences,
    private val kernelRepo: KernelRepository,
    private val profileEngine: ProfileEngine
) {
    private val decisionEngine = AiDecisionEngine()
    private val evalMutex = Mutex()
    private val pkgMetaCache = ConcurrentHashMap<String, Pair<String, Boolean>>()

    @Volatile
    private var lastEvalElapsedMs: Long = 0L

    private val _liveState = MutableStateFlow(AiInferenceResult())
    val liveState: StateFlow<AiInferenceResult> = _liveState.asStateFlow()

    private val _decisions = MutableStateFlow<List<AiDecisionEvent>>(emptyList())
    val decisions: StateFlow<List<AiDecisionEvent>> = _decisions.asStateFlow()

    private val _appMemories = MutableStateFlow<List<AiAppMemoryEntry>>(emptyList())
    val appMemories: StateFlow<List<AiAppMemoryEntry>> = _appMemories.asStateFlow()

    private var prevTempC: Float = 0f
    private var prevTempTimeMs: Long = 0L
    private var cachedSlope: Float = 0f

    fun reloadLogs() {
        _decisions.value = db.getRecentAiDecisions(80)
        _appMemories.value = db.getAllAiAppMemories()
    }

    suspend fun evaluateRealtime(
        snap: HardwareSnapshot,
        executeDirectives: Boolean = true
    ): AiInferenceResult = withContext(Dispatchers.IO) {
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (!executeDirectives && lastEvalElapsedMs > 0L && nowElapsed - lastEvalElapsedMs < 750L) {
            return@withContext _liveState.value
        }
        evalMutex.withLock {
            val recheckElapsed = android.os.SystemClock.elapsedRealtime()
            if (!executeDirectives && lastEvalElapsedMs > 0L && recheckElapsed - lastEvalElapsedMs < 750L) {
                return@withLock _liveState.value
            }
            val now = System.currentTimeMillis()
            val cfg = prefs.aiConfig.value
            val kTel = KernelAiBridge.readTelemetry()

            val (fgPkg, fgLabel, isGameCat) = detectForegroundAppContext(now)
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        // Use true chassis/skin thermal zone for AI thermal modeling.
        // Only trust kTel.tempSocC when the updated Obsidian kernel (which exposes temp_cpu_mc separately)
        // confirms temp_soc_mc is a genuine skin sensor rather than raw CPU die silicon temperature.
        val skinFromZones = KernelParsers.extractSkinTempC(snap.topThermals, snap.batteryTempC)
        val kernelHasSkinSensor = kTel.available && kTel.tempSocC in 10f..85f && kTel.tempCpuC > 5f
        val effSocTemp = if (kernelHasSkinSensor) kTel.tempSocC else skinFromZones
        val slopeCPerMin = if (kernelHasSkinSensor) {
            kTel.tempSlopeCPerMin
        } else {
            if (prevTempTimeMs > 0L && now - prevTempTimeMs >= 3000L) {
                val dtMin = (now - prevTempTimeMs) / 60_000f
                if (dtMin > 0.01f) {
                    cachedSlope = ((effSocTemp - prevTempC) / dtMin).coerceIn(-20f, 20f)
                }
                prevTempC = effSocTemp
                prevTempTimeMs = now
            } else if (prevTempTimeMs == 0L) {
                prevTempC = effSocTemp
                prevTempTimeMs = now
            }
            cachedSlope
        }

        val littleCores = snap.cores.filter { it.clusterId == 0 && it.online }
        val bigCores = snap.cores.filter { it.clusterId == 1 && it.online }
        val littleLoadSnap = if (littleCores.isNotEmpty()) littleCores.map { it.loadPercent }.average().toFloat() else snap.cpuTotalLoadPct
        val bigLoadSnap = if (bigCores.isNotEmpty()) bigCores.map { it.loadPercent }.average().toFloat() else snap.cpuTotalLoadPct

        val features = AiFeatureVector(
            littleLoadPct = if (kTel.available) kTel.littleLoad.toFloat() else littleLoadSnap,
            bigLoadPct = if (kTel.available) kTel.bigLoad.toFloat() else bigLoadSnap,
            littleFreqPct = if (kTel.available) kTel.littleFreqPct.toFloat()
            else if (snap.littleMaxKhz > 0) (snap.littleCurKhz * 100f / snap.littleMaxKhz) else 0f,
            bigFreqPct = if (kTel.available) kTel.bigFreqPct.toFloat()
            else if (snap.bigMaxKhz > 0) (snap.bigCurKhz * 100f / snap.bigMaxKhz) else 0f,
            gpuBusyPct = if (kTel.available && kTel.gpuBusy > 0) kTel.gpuBusy.toFloat() else snap.gpuBusyPct,
            gpuFreqMhz = if (kTel.available && kTel.gpuMhz > 0) kTel.gpuMhz else snap.gpuFreqMhz,
            psiCpuPct = if (kTel.available) kTel.psiCpu.toFloat() else snap.psiCpu.someAvg10,
            psiMemPct = if (kTel.available) kTel.psiMem.toFloat() else snap.psiMem.someAvg10,
            psiIoPct = if (kTel.available) kTel.psiIo.toFloat() else snap.psiIo.someAvg10,
            socTempC = effSocTemp,
            batTempC = if (kTel.available && kTel.tempBatC > 5f) kTel.tempBatC else snap.batteryTempC,
            tempSlopeCPerMin = slopeCPerMin,
            touchRatePerSec = if (kTel.available) kTel.touchRate.toFloat() else 0f,
            batteryPct = snap.batteryPct,
            isCharging = snap.batteryStatus.equals("Charging", ignoreCase = true),
            isGameCategory = isGameCat,
            isLandscape = isLandscape,
            foregroundPackage = fgPkg,
            foregroundLabel = fgLabel,
            fromKernelModule = kTel.available
        )

        val hour24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val appMem = if (fgPkg.isNotBlank()) db.getAiAppMemory(fgPkg) else null

        val (result, directive) = decisionEngine.evaluate(
            nowMs = now,
            hour24 = hour24,
            config = cfg,
            features = features,
            kernelLink = kTel,
            currentActiveProfileId = prefs.settings.value.activeProfileId,
            appMemory = appMem
        )
        _liveState.value = result
        lastEvalElapsedMs = android.os.SystemClock.elapsedRealtime()

        if (executeDirectives) {
            handleDirective(directive, cfg, result)
        }
        result
        }
    }

    private suspend fun handleDirective(
        directive: AiActionDirective,
        cfg: AiConfig,
        result: AiInferenceResult
    ) {
        when (directive) {
            AiActionDirective.None -> Unit
            is AiActionDirective.ApplySilent -> {
                val summary = applyWorkloadPack(directive.targetClass, cfg, directive.features)
                logDecision(
                    cls = directive.targetClass,
                    conf = directive.confidencePct,
                    pkg = directive.features.foregroundPackage,
                    label = directive.features.foregroundLabel,
                    action = if (directive.targetClass == AiWorkloadClass.THERMAL_GUARD) "THERMAL_INTERVENED" else "AUTO_APPLIED",
                    details = "${directive.reason} → $summary",
                    infUs = result.inferenceMicros
                )
                if (cfg.showQuietToastInAuto) {
                    postQuietInfoNotification(directive.targetClass, summary)
                }
            }
            is AiActionDirective.PromptUser -> {
                postActionablePrompt(directive.targetClass, directive.confidencePct, directive.features)
                logDecision(
                    cls = directive.targetClass,
                    conf = directive.confidencePct,
                    pkg = directive.features.foregroundPackage,
                    label = directive.features.foregroundLabel,
                    action = "PROMPTED",
                    details = "GPU ${directive.features.gpuBusyPct.toInt()}% · BIG ${directive.features.bigLoadPct.toInt()}% · ${"%.1f".format(directive.features.socTempC)}°C",
                    infUs = result.inferenceMicros
                )
            }
            is AiActionDirective.RestorePrevious -> {
                val prof = profileEngine.findById(directive.restoreProfileId) ?: profileEngine.findById("stock_obsidian")
                if (prof != null) {
                    profileEngine.applyProfile(prof)
                }
                if (directive.exitedClass == AiWorkloadClass.GAMING) {
                    if (cfg.gamingAutoBypassCharge) {
                        kernelRepo.setChargeBypass(false)
                    }
                    if (cfg.gamingThermalSconfig && RootShell.exists(KernelPaths.XIAOMI_THERMAL_SCONFIG)) {
                        RootShell.writeNode(KernelPaths.XIAOMI_THERMAL_SCONFIG, "0", "AI Thermal Default Restore")
                    }
                    if (RootShell.exists(KernelPaths.ADRENO_IDLER_ACTIVE)) {
                        RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, "Y", "AI Restore Adreno Idler", recordAudit = false)
                    }
                }
                logDecision(
                    cls = AiWorkloadClass.DAILY_SMOOTH,
                    conf = result.confidencePct,
                    pkg = result.features.foregroundPackage,
                    label = result.features.foregroundLabel,
                    action = "RESTORED",
                    details = "Exited ${directive.exitedClass.titleEn} → Restored ${prof?.nameEn ?: "BatteryPro Default"}",
                    infUs = result.inferenceMicros
                )
            }
        }
    }

    suspend fun applyWorkloadPack(
        target: AiWorkloadClass,
        cfg: AiConfig = prefs.aiConfig.value,
        features: AiFeatureVector = _liveState.value.features
    ): String = withContext(Dispatchers.IO) {
        val actions = mutableListOf<String>()
        when (target) {
            AiWorkloadClass.GAMING -> {
                profileEngine.findById(cfg.gamingProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (cfg.gamingInstantBoost) {
                    kernelRepo.setGovernorParam(0, "gaming", "boost", "1")
                    kernelRepo.setGovernorParam(6, "gaming", "boost", "1")
                    actions.add("Boost")
                }
                if (cfg.gamingGpuNoNap) {
                    RootShell.writeNode("${KernelPaths.KGSL_ROOT}/force_no_nap", "1", "AI GPU No-Nap")
                    if (RootShell.exists(KernelPaths.ADRENO_IDLER_ACTIVE)) {
                        RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, "N", "AI Pause Adreno Idler", recordAudit = false)
                    }
                    actions.add("GPU No-Nap")
                }
                if (cfg.gamingAutoBypassCharge && features.isCharging) {
                    kernelRepo.setChargeBypass(true)
                    actions.add("Charge Bypass")
                }
                if (cfg.gamingDropCaches) {
                    kernelRepo.dropCaches(3)
                    actions.add("Drop Caches")
                }
                if (cfg.gamingThermalSconfig && RootShell.exists(KernelPaths.XIAOMI_THERMAL_SCONFIG)) {
                    RootShell.writeNode(KernelPaths.XIAOMI_THERMAL_SCONFIG, "9", "AI Thermal Gaming")
                    actions.add("Thermal Gaming")
                }
            }
            AiWorkloadClass.HEAVY_COMPUTE -> {
                profileEngine.findById(cfg.computeProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (cfg.computeEnsureMglru) {
                    RootShell.writeNode(KernelPaths.MGLRU_ENABLED, "7", "AI MGLRU")
                    actions.add("MGLRU")
                }
                if (cfg.computeZramCompact) {
                    kernelRepo.compactZram()
                    actions.add("ZRAM Compact")
                }
            }
            AiWorkloadClass.THERMAL_GUARD -> {
                profileEngine.findById(cfg.thermalFallbackProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (cfg.thermalPauseCharging && features.isCharging) {
                    kernelRepo.setChargeBypass(true)
                    actions.add("Charge Paused")
                }
            }
            AiWorkloadClass.IDLE_BATTERY -> {
                profileEngine.findById(cfg.lowBatteryProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
            }
            else -> {
                profileEngine.findById("stock_obsidian")?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
            }
        }
        actions.joinToString(" + ").ifBlank { target.titleEn }
    }

    suspend fun handleUserNotificationAction(
        workload: AiWorkloadClass,
        packageName: String,
        appLabel: String,
        accepted: Boolean,
        alwaysAuto: Boolean
    ) = withContext(Dispatchers.IO) {
        val cfg = prefs.aiConfig.value
        val baseline = prefs.settings.value.activeProfileId

        if (accepted) {
            decisionEngine.markManuallyActivated(workload, baseline)
            val applied = applyWorkloadPack(workload, cfg, _liveState.value.features)
            logDecision(
                cls = workload,
                conf = _liveState.value.confidencePct,
                pkg = packageName,
                label = appLabel,
                action = if (alwaysAuto) "USER_ALWAYS_AUTO" else "USER_ACCEPTED",
                details = applied,
                infUs = _liveState.value.inferenceMicros
            )
        } else {
            logDecision(
                cls = workload,
                conf = _liveState.value.confidencePct,
                pkg = packageName,
                label = appLabel,
                action = "USER_DISMISSED",
                details = "Dismissed by user — online model bias calibrated",
                infUs = _liveState.value.inferenceMicros
            )
        }

        if (packageName.isNotBlank()) {
            val existing = db.getAiAppMemory(packageName)
            val updated = AiDecisionEngine.computeOnlineFeedback(
                existing = existing,
                packageName = packageName,
                appLabel = appLabel.ifBlank { packageName },
                workload = workload,
                accepted = accepted,
                alwaysAuto = alwaysAuto
            )
            db.saveAiAppMemory(updated)
            _appMemories.value = db.getAllAiAppMemories()
        }

        if (cfg.syncWeightsToKernel) {
            syncAggregatedWeightsToKernel()
        }
    }

    suspend fun syncAggregatedWeightsToKernel(): Boolean = withContext(Dispatchers.IO) {
        val all = db.getAllAiAppMemories()
        val avgGame = if (all.isNotEmpty()) all.map { it.gamingBias }.average().toFloat() else 0f
        val avgComp = if (all.isNotEmpty()) all.map { it.computeBias }.average().toFloat() else 0f
        // Map [-2..+2] to Q10 kernel bias [-300..+300]
        val w = listOf(
            0,
            0,
            0,
            (avgComp * 150f).toInt().coerceIn(-400, 400),
            (avgGame * 150f).toInt().coerceIn(-400, 400),
            0
        )
        KernelAiBridge.syncCalibratedWeights(w)
    }

    fun triggerSimulationPrompt(workload: AiWorkloadClass = AiWorkloadClass.GAMING) {
        val simFeat = _liveState.value.features.copy(
            gpuBusyPct = if (workload == AiWorkloadClass.GAMING) 84f else 14f,
            bigLoadPct = 86f,
            socTempC = if (workload == AiWorkloadClass.THERMAL_GUARD) 48.5f else 39.4f,
            foregroundPackage = "com.obsidian.demo.${workload.kernelName}",
            foregroundLabel = if (workload == AiWorkloadClass.GAMING) "Gaming Session (Test)" else "Heavy Task (Test)"
        )
        postActionablePrompt(workload, 95, simFeat)
    }

    fun postActionablePrompt(
        workload: AiWorkloadClass,
        confidencePct: Int,
        features: AiFeatureVector
    ) {
        val isAr = prefs.settings.value.language == AppLanguage.ARABIC ||
            (prefs.settings.value.language == AppLanguage.SYSTEM && Locale.getDefault().language.startsWith("ar"))

        val appText = features.foregroundLabel.ifBlank { features.foregroundPackage }
        val (title, body) = when (workload) {
            AiWorkloadClass.GAMING -> if (isAr) {
                "🎮 Obsidian AI — تم اكتشاف جلسة ألعاب ($confidencePct%)" to
                    "${if (appText.isNotBlank()) "$appText · " else ""}GPU ${features.gpuBusyPct.toInt()}% · BIG ${features.bigLoadPct.toInt()}% — هل تريد تفعيل وضع الألعاب والتحسينات الآن؟"
            } else {
                "🎮 Obsidian AI — Gaming Detected ($confidencePct%)" to
                    "${if (appText.isNotBlank()) "$appText · " else ""}GPU ${features.gpuBusyPct.toInt()}% · BIG ${features.bigLoadPct.toInt()}% — Enable Gaming Pro & Boost now?"
            }
            AiWorkloadClass.HEAVY_COMPUTE -> if (isAr) {
                "💻 Obsidian AI — حمل برمجة/معالجة ثقيل ($confidencePct%)" to
                    "BIG ${features.bigLoadPct.toInt()}% · LITTLE ${features.littleLoadPct.toInt()}% — هل تريد تفعيل وضع DevKit المستدام؟"
            } else {
                "💻 Obsidian AI — Heavy Compute Detected ($confidencePct%)" to
                    "BIG ${features.bigLoadPct.toInt()}% · LITTLE ${features.littleLoadPct.toInt()}% — Switch to sustained DevKit mode?"
            }
            AiWorkloadClass.THERMAL_GUARD -> if (isAr) {
                "🌡️ Obsidian AI — تنبيه حراري استباقي (${"%.1f".format(features.socTempC)}°C)" to
                    "معدل الارتفاع +${"%.1f".format(features.tempSlopeCPerMin)}°C/د — هل تريد تفعيل الحماية الحرارية؟"
            } else {
                "🌡️ Obsidian AI — Predictive Thermal Alert (${"%.1f".format(features.socTempC)}°C)" to
                    "Rising +${"%.1f".format(features.tempSlopeCPerMin)}°C/min — Activate Thermal Guard?"
            }
            else -> if (isAr) {
                "🔋 Obsidian AI — توصية توفير البطارية (${features.batteryPct}%)" to
                    "البطارية منخفضة — هل تريد التبديل إلى Ultra Battery (SchedSave)؟"
            } else {
                "🔋 Obsidian AI — Battery Saver Suggested (${features.batteryPct}%)" to
                    "Battery is low — Switch to Ultra Battery (SchedSave)?"
            }
        }

        val openAppPi = PendingIntent.getActivity(
            context, 200,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        fun actionPi(action: String, reqCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                reqCode,
                Intent(context, AiNotificationActionReceiver::class.java).apply {
                    this.action = action
                    putExtra(AiNotificationActionReceiver.EXTRA_CLASS_ID, workload.kernelId)
                    putExtra(AiNotificationActionReceiver.EXTRA_PKG, features.foregroundPackage)
                    putExtra(AiNotificationActionReceiver.EXTRA_LABEL, appText)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(context, ObsidianApplication.CHANNEL_AI_PROMPTS)
            .setSmallIcon(R.drawable.ic_tile_profile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(openAppPi)
            .addAction(0, if (isAr) "تفعيل الآن" else "Boost Now", actionPi(AiNotificationActionReceiver.ACTION_ACTIVATE, 201))
            .addAction(0, if (isAr) "تلقائي دائماً" else "Always Auto", actionPi(AiNotificationActionReceiver.ACTION_ALWAYS_AUTO, 202))
            .addAction(0, if (isAr) "تجاهل" else "Dismiss", actionPi(AiNotificationActionReceiver.ACTION_DISMISS, 203))
            .build()
        nm.notify(AI_PROMPT_NOTIF_ID, notif)
    }

    private fun postQuietInfoNotification(cls: AiWorkloadClass, summary: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(context, ObsidianApplication.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_tile_profile)
            .setContentTitle("Obsidian AI · ${cls.titleEn}")
            .setContentText(summary)
            .setSilent(true)
            .setAutoCancel(true)
            .build()
        nm.notify(AI_INFO_NOTIF_ID, notif)
    }

    private fun logDecision(
        cls: AiWorkloadClass,
        conf: Int,
        pkg: String,
        label: String,
        action: String,
        details: String,
        infUs: Long
    ) {
        db.insertAiDecision(
            AiDecisionEvent(
                timestampMs = System.currentTimeMillis(),
                detectedClass = cls,
                confidencePct = conf,
                packageName = pkg,
                appLabel = label,
                actionTaken = action,
                details = details,
                inferenceMicros = infUs
            )
        )
        _decisions.value = db.getRecentAiDecisions(80)
    }

    private fun detectForegroundAppContext(now: Long): Triple<String, String, Boolean> {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return Triple("", "", false)
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 20_000L, now)
            val pkg = stats?.maxByOrNull { it.lastTimeUsed }?.packageName.orEmpty()
            if (pkg.isBlank() || pkg == context.packageName) return Triple(pkg, "", false)
            val cached = pkgMetaCache[pkg]
            if (cached != null) return Triple(pkg, cached.first, cached.second)
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            val label = pm.getApplicationLabel(ai).toString()
            val isGame = (ai.category == ApplicationInfo.CATEGORY_GAME) ||
                pkg.contains("game", ignoreCase = true) ||
                pkg.contains("pubg", ignoreCase = true) ||
                pkg.contains("igame", ignoreCase = true) ||
                pkg.contains("genshin", ignoreCase = true) ||
                pkg.contains("codm", ignoreCase = true) ||
                pkg.contains("freefire", ignoreCase = true) ||
                pkg.contains("mobilelegends", ignoreCase = true)
            pkgMetaCache[pkg] = label to isGame
            Triple(pkg, label, isGame)
        } catch (_: Throwable) {
            Triple("", "", false)
        }
    }

    fun resetLearning() {
        db.clearAllAiAppMemories()
        decisionEngine.clearCooldowns()
        _appMemories.value = emptyList()
    }

    fun clearHistory() {
        db.clearAiDecisions()
        _decisions.value = emptyList()
    }

    companion object {
        const val AI_PROMPT_NOTIF_ID = 4150
        const val AI_INFO_NOTIF_ID = 4151
    }
}

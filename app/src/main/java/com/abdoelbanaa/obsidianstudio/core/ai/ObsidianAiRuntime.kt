package com.abdoelbanaa.obsidianstudio.core.ai

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Process
import androidx.core.app.NotificationCompat
import com.abdoelbanaa.obsidianstudio.MainActivity
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.R
import com.abdoelbanaa.obsidianstudio.core.data.AppPreferences
import com.abdoelbanaa.obsidianstudio.core.data.ObsidianDatabase
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelRepository
import com.abdoelbanaa.obsidianstudio.core.kernel.WakelockCatalog
import com.abdoelbanaa.obsidianstudio.core.model.AppLanguage
import com.abdoelbanaa.obsidianstudio.core.model.HardwareSnapshot
import com.abdoelbanaa.obsidianstudio.core.model.VibrationConfig
import com.abdoelbanaa.obsidianstudio.core.model.VibrationPreset
import com.abdoelbanaa.obsidianstudio.core.model.WakelockPowerConfig
import com.abdoelbanaa.obsidianstudio.core.model.WakelockPowerPreset
import com.abdoelbanaa.obsidianstudio.core.profiles.ProfileEngine
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import com.abdoelbanaa.obsidianstudio.service.AiNotificationActionReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private data class CachedAppCategory(
    val label: String,
    val isGame: Boolean,
    val isDevCompute: Boolean,
    val isMedia: Boolean
)

private data class SessionMutationState(
    var activeSession: AiActiveSession? = null,
    var bypassActivatedByAi: Boolean = false,
    var fastChargeModeOverridden: Boolean = false,
    var thermalSconfigOverridden: Boolean = false,
    var gpuNoNapOverridden: Boolean = false,
    var adrenoIdlerOverridden: Boolean = false,
    var mglruOverridden: Boolean = false,
    var wakelockOverridden: Boolean = false,
    var hapticsOverridden: Boolean = false,
    var dcDimmingOverridden: Boolean = false
) {
    fun reset() {
        activeSession = null
        bypassActivatedByAi = false
        fastChargeModeOverridden = false
        thermalSconfigOverridden = false
        gpuNoNapOverridden = false
        adrenoIdlerOverridden = false
        mglruOverridden = false
        wakelockOverridden = false
        hapticsOverridden = false
        dcDimmingOverridden = false
    }

    fun controlledSubsystemSet(): Set<AiSubsystem> = buildSet {
        if (activeSession != null) add(AiSubsystem.CPU_PROFILES)
        if (gpuNoNapOverridden || adrenoIdlerOverridden) add(AiSubsystem.GPU_IDLER)
        if (mglruOverridden) add(AiSubsystem.MEMORY_ZRAM)
        if (bypassActivatedByAi || fastChargeModeOverridden) add(AiSubsystem.FAST_CHARGE)
        if (wakelockOverridden) add(AiSubsystem.WAKELOCK_POWER)
        if (hapticsOverridden) add(AiSubsystem.HAPTICS)
        if (dcDimmingOverridden) add(AiSubsystem.DISPLAY)
        if (thermalSconfigOverridden || activeSession?.targetClass == AiWorkloadClass.THERMAL_GUARD) add(AiSubsystem.THERMAL)
    }
}

class ObsidianAiRuntime(
    private val context: Context,
    private val db: ObsidianDatabase,
    private val prefs: AppPreferences,
    private val kernelRepo: KernelRepository,
    private val profileEngine: ProfileEngine
) {
    private val decisionEngine = AiDecisionEngine()
    private val evalMutex = Mutex()
    private val pkgMetaCache = ConcurrentHashMap<String, CachedAppCategory>()
    private val session = SessionMutationState()

    @Volatile
    private var nightCoolChargingOverridden: Boolean = false

    @Volatile
    private var lastEvalElapsedMs: Long = 0L

    private val _liveState = MutableStateFlow(AiInferenceResult())
    val liveState: StateFlow<AiInferenceResult> = _liveState.asStateFlow()

    private val _decisions = MutableStateFlow<List<AiDecisionEvent>>(emptyList())
    val decisions: StateFlow<List<AiDecisionEvent>> = _decisions.asStateFlow()

    private val _appMemories = MutableStateFlow<List<AiAppMemoryEntry>>(emptyList())
    val appMemories: StateFlow<List<AiAppMemoryEntry>> = _appMemories.asStateFlow()

    private val _liveEvents = MutableSharedFlow<AiLiveFeedbackEvent>(extraBufferCapacity = 16)
    val liveEvents: SharedFlow<AiLiveFeedbackEvent> = _liveEvents.asSharedFlow()

    private var prevTempC: Float = 0f
    private var prevTempTimeMs: Long = 0L
    private var cachedSlope: Float = 0f

    fun reloadLogs() {
        _decisions.value = db.getRecentAiDecisions(80)
        _appMemories.value = db.getAllAiAppMemories()
    }

    // --- Cross-Subsystem Coordination Predicates (used by MonitorService, Tiles & UI) ---

    fun isManagingChargeBypass(): Boolean = session.bypassActivatedByAi
    fun isManagingFastCharge(): Boolean = session.fastChargeModeOverridden || nightCoolChargingOverridden
    fun isManagingWakelock(): Boolean = session.wakelockOverridden || session.adrenoIdlerOverridden
    fun isManagingHaptics(): Boolean = session.hapticsOverridden
    fun isManagingDisplay(): Boolean = session.dcDimmingOverridden
    fun isThermalGuardActive(): Boolean = decisionEngine.activeBoostedClass == AiWorkloadClass.THERMAL_GUARD
    fun isNightCoolChargingActive(): Boolean = nightCoolChargingOverridden
    fun currentActiveSession(): AiActiveSession? = session.activeSession

    fun notifyExternalProfileApplied(profileId: String) {
        if (decisionEngine.activeBoostedClass == null) {
            decisionEngine.syncExternalBaselineProfile(profileId)
        }
    }

    fun notifyExternalChargeBypassChanged(bypassOn: Boolean) {
        // User manually controlled Charge Bypass from UI or Quick Settings tile -> yield AI bypass hold
        if (!bypassOn || session.bypassActivatedByAi) {
            session.bypassActivatedByAi = false
            syncSessionToLiveState()
        }
    }

    fun hasUsageAccessPermission(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) {
            false
        }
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

            val (fgPkg, appCat) = detectForegroundAppContext(now)
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            // Use true chassis/skin thermal zone for AI thermal modeling.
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

            val isCharging = snap.batteryStatus.equals("Charging", ignoreCase = true) ||
                snap.batteryStatus.equals("Full", ignoreCase = true) ||
                snap.chargingTruth.usbPresent ||
                snap.chargingSuspended
            val fastChargeMode = if (snap.chargingTruth.supported) snap.chargingTruth.mode else prefs.fastChargeConfig.value.mode
            val fastChargeGuardActive = snap.chargingTruth.guardState in setOf("SOFT_THERM", "CRIT_STOP", "COLD_STOP", "OV_CLAMP", "SOFT_THROTTLE", "HOT_STOP")
            val wlActive = snap.wakelockBlockerEnabled && snap.wakelockBlockedRulesCount > 0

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
                isCharging = isCharging,
                isGameCategory = appCat.isGame,
                isLandscape = isLandscape,
                foregroundPackage = fgPkg,
                foregroundLabel = appCat.label,
                fromKernelModule = kTel.available,
                isDevComputeApp = appCat.isDevCompute,
                isMediaApp = appCat.isMedia,
                fastChargeMode = fastChargeMode,
                fastChargeGuardActive = fastChargeGuardActive,
                wakelockBlockerActive = wlActive
            )

            val hour24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val appMem = if (fgPkg.isNotBlank()) db.getAiAppMemory(fgPkg) else null
            val perAppRuleActive = isManualPerAppRuleActive(fgPkg)

            val (baseResult, directive) = decisionEngine.evaluate(
                nowMs = now,
                hour24 = hour24,
                config = cfg,
                features = features,
                kernelLink = kTel,
                currentActiveProfileId = prefs.settings.value.activeProfileId,
                appMemory = appMem,
                perAppRuleActive = perAppRuleActive
            )

            if (executeDirectives) {
                reconcileNightCoolCharging(cfg, hour24, isCharging, snap)
                handleDirective(directive, cfg, baseResult, snap)
            }

            val enriched = baseResult.copy(
                currentlyBoostedClass = decisionEngine.activeBoostedClass,
                activeSession = session.activeSession,
                nightCoolChargingActive = nightCoolChargingOverridden
            )
            _liveState.value = enriched
            lastEvalElapsedMs = android.os.SystemClock.elapsedRealtime()
            enriched
        }
    }

    private suspend fun reconcileNightCoolCharging(
        cfg: AiConfig,
        hour24: Int,
        isCharging: Boolean,
        snap: HardwareSnapshot
    ) {
        if (!cfg.enabled || cfg.operatingMode == AiOperatingMode.SHADOW) return
        val inNight = cfg.nightCoolCharging && cfg.nightQuietWindow.isActiveAt(hour24)
        val savedFcMode = prefs.fastChargeConfig.value.mode
        val liveFcMode = if (snap.chargingTruth.supported) snap.chargingTruth.mode else savedFcMode

        if (inNight && isCharging) {
            if (!nightCoolChargingOverridden && !session.fastChargeModeOverridden && savedFcMode > 0 && liveFcMode > 0) {
                if (kernelRepo.setFastChargeMode(0)) {
                    nightCoolChargingOverridden = true
                    logDecision(
                        cls = AiWorkloadClass.IDLE_BATTERY,
                        conf = 100,
                        pkg = "",
                        label = "Night Cool Charging",
                        action = "AUTO_APPLIED",
                        details = "Night Quiet → FastChargePro stepped down ($savedFcMode → Stock 0) with True-Charge preserved",
                        infUs = 1L
                    )
                    emitFeedback(
                        workload = AiWorkloadClass.IDLE_BATTERY,
                        isRestore = false,
                        titleAr = "شحن ليلي بارد نشط (Obsidian AI)",
                        titleEn = "Night Cool Charging Active",
                        detailAr = "تم تهدئة الشحن لـ Stock للحفاظ على البطارية",
                        detailEn = "FastCharge stepped down to Stock overnight",
                        badge = "COOL CHG",
                        affected = setOf(AiSubsystem.FAST_CHARGE),
                        showToast = cfg.showQuietToastInAuto
                    )
                }
            }
        } else if (nightCoolChargingOverridden) {
            nightCoolChargingOverridden = false
            if (!session.fastChargeModeOverridden) {
                kernelRepo.setFastChargeMode(savedFcMode)
                emitFeedback(
                    workload = AiWorkloadClass.DAILY_SMOOTH,
                    isRestore = true,
                    titleAr = "تمت استعادة وضع الشحن السريع",
                    titleEn = "FastChargePro Mode Restored",
                    detailAr = "انتهت نافذة الهدوء الليلي",
                    detailEn = "Night Quiet window ended",
                    badge = "MODE $savedFcMode",
                    affected = setOf(AiSubsystem.FAST_CHARGE),
                    showToast = false
                )
            }
        }
    }

    private suspend fun handleDirective(
        directive: AiActionDirective,
        cfg: AiConfig,
        result: AiInferenceResult,
        snap: HardwareSnapshot
    ) {
        when (directive) {
            AiActionDirective.None -> Unit
            is AiActionDirective.ApplySilent -> {
                val (summary, touched) = applyWorkloadPackInternal(
                    target = directive.targetClass,
                    cfg = cfg,
                    features = directive.features,
                    triggeredBy = "AUTO"
                )
                logDecision(
                    cls = directive.targetClass,
                    conf = directive.confidencePct,
                    pkg = directive.features.foregroundPackage,
                    label = directive.features.foregroundLabel,
                    action = if (directive.targetClass == AiWorkloadClass.THERMAL_GUARD) "THERMAL_INTERVENED" else "AUTO_APPLIED",
                    details = "${directive.reason} → $summary",
                    infUs = result.inferenceMicros
                )
                emitFeedback(
                    workload = directive.targetClass,
                    isRestore = false,
                    titleAr = "AI فعّل ${directive.targetClass.titleAr}",
                    titleEn = "AI activated ${directive.targetClass.titleEn}",
                    detailAr = summary.take(56),
                    detailEn = summary.take(56),
                    badge = "${directive.confidencePct}%",
                    affected = touched,
                    showToast = cfg.showQuietToastInAuto || directive.targetClass == AiWorkloadClass.THERMAL_GUARD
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
                val (restoredSummary, touched) = restoreSessionInternal(
                    restoreProfileId = directive.restoreProfileId,
                    exitedClass = directive.exitedClass,
                    snap = snap
                )
                logDecision(
                    cls = AiWorkloadClass.DAILY_SMOOTH,
                    conf = result.confidencePct,
                    pkg = result.features.foregroundPackage,
                    label = result.features.foregroundLabel,
                    action = "RESTORED",
                    details = "Exited ${directive.exitedClass.titleEn} → $restoredSummary",
                    infUs = result.inferenceMicros
                )
                emitFeedback(
                    workload = directive.exitedClass,
                    isRestore = true,
                    titleAr = "AI استعاد الإعدادات الأساسية",
                    titleEn = "AI restored baseline settings",
                    detailAr = restoredSummary.take(56),
                    detailEn = restoredSummary.take(56),
                    badge = "RESTORED",
                    affected = touched,
                    showToast = cfg.showQuietToastInAuto
                )
            }
        }
    }

    /**
     * Public manual activation (from ObsidianAiScreen or Quick Triggers):
     * records session state, decision history, and full subsystem restoration snapshot.
     */
    suspend fun activateWorkloadManually(
        target: AiWorkloadClass,
        cfg: AiConfig = prefs.aiConfig.value
    ): String = withContext(Dispatchers.IO) {
        evalMutex.withLock {
            val baseline = prefs.settings.value.activeProfileId
            if (target == AiWorkloadClass.DAILY_SMOOTH) {
                val manualRestore = decisionEngine.requestManualRestore()
                if (manualRestore != null) {
                    val (restoredSummary, touched) = restoreSessionInternal(
                        restoreProfileId = "daily_smooth",
                        exitedClass = manualRestore.second,
                        snap = null
                    )
                    logDecision(
                        cls = target,
                        conf = 100,
                        pkg = "",
                        label = "Manual Control",
                        action = "RESTORED",
                        details = "Manual switch → $restoredSummary",
                        infUs = 1L
                    )
                    syncSessionToLiveState()
                    emitFeedback(
                        workload = target,
                        isRestore = true,
                        titleAr = "تمت استعادة الوضع اليومي السلس",
                        titleEn = "Restored Daily Smooth",
                        detailAr = restoredSummary.take(56),
                        detailEn = restoredSummary.take(56),
                        badge = "DAILY",
                        affected = touched,
                        showToast = false
                    )
                    return@withLock restoredSummary
                }
            }
            if (target != AiWorkloadClass.DAILY_SMOOTH) {
                decisionEngine.markManuallyActivated(target, baseline)
            }
            val (summary, touched) = applyWorkloadPackInternal(
                target = target,
                cfg = cfg,
                features = _liveState.value.features,
                triggeredBy = "MANUAL"
            )
            logDecision(
                cls = target,
                conf = 100,
                pkg = _liveState.value.features.foregroundPackage,
                label = "Manual Trigger",
                action = "MANUAL_APPLIED",
                details = summary,
                infUs = _liveState.value.inferenceMicros
            )
            syncSessionToLiveState()
            emitFeedback(
                workload = target,
                isRestore = false,
                titleAr = "تم تفعيل ${target.titleAr}",
                titleEn = "Applied ${target.titleEn}",
                detailAr = summary.take(56),
                detailEn = summary.take(56),
                badge = target.kernelName.uppercase(),
                affected = touched,
                showToast = false
            )
            summary
        }
    }

    /**
     * One-tap restore from any active AI boosted/guarded state back to user's saved baseline.
     */
    suspend fun exitActiveBoostAndRestore(): String? = withContext(Dispatchers.IO) {
        evalMutex.withLock {
            val pair = decisionEngine.requestManualRestore() ?: return@withLock null
            val (baselineId, exitedClass) = pair
            val (summary, touched) = restoreSessionInternal(
                restoreProfileId = baselineId,
                exitedClass = exitedClass,
                snap = null
            )
            logDecision(
                cls = AiWorkloadClass.DAILY_SMOOTH,
                conf = 100,
                pkg = _liveState.value.features.foregroundPackage,
                label = "Manual Restore",
                action = "RESTORED",
                details = "User restored from ${exitedClass.titleEn} → $summary",
                infUs = 1L
            )
            syncSessionToLiveState()
            emitFeedback(
                workload = exitedClass,
                isRestore = true,
                titleAr = "تمت استعادة الإعدادات الأساسية",
                titleEn = "Baseline settings restored",
                detailAr = summary.take(56),
                detailEn = summary.take(56),
                badge = "RESTORED",
                affected = touched,
                showToast = false
            )
            summary
        }
    }

    suspend fun applyWorkloadPack(
        target: AiWorkloadClass,
        cfg: AiConfig = prefs.aiConfig.value,
        features: AiFeatureVector = _liveState.value.features
    ): String = withContext(Dispatchers.IO) {
        applyWorkloadPackInternal(target, cfg, features, triggeredBy = "MANUAL").first
    }

    private suspend fun applyWorkloadPackInternal(
        target: AiWorkloadClass,
        cfg: AiConfig,
        features: AiFeatureVector,
        triggeredBy: String
    ): Pair<String, Set<AiSubsystem>> {
        val actions = mutableListOf<String>()
        val touched = linkedSetOf(AiSubsystem.CPU_PROFILES)
        val savedFc = prefs.fastChargeConfig.value
        val savedWl = prefs.wakelockConfig.value
        val hour24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        when (target) {
            AiWorkloadClass.GAMING -> {
                profileEngine.findById(cfg.gamingProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (cfg.gamingInstantBoost) {
                    kernelRepo.setGovernorParam(0, "gaming", "boost", "1")
                    kernelRepo.setGovernorParam(6, "gaming", "boost", "1")
                    actions.add("Instant Boost")
                }
                if (cfg.gamingGpuNoNap) {
                    if (RootShell.writeNode("${KernelPaths.KGSL_ROOT}/force_no_nap", "1", "AI GPU No-Nap")) {
                        session.gpuNoNapOverridden = true
                    }
                    if (RootShell.exists(KernelPaths.ADRENO_IDLER_ACTIVE)) {
                        if (RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, "N", "AI Pause Adreno Idler", recordAudit = false)) {
                            session.adrenoIdlerOverridden = true
                        }
                    }
                    touched.add(AiSubsystem.GPU_IDLER)
                    actions.add("GPU No-Nap")
                }
                if (cfg.gamingAutoBypassCharge && features.isCharging) {
                    if (kernelRepo.setChargeBypass(true)) {
                        session.bypassActivatedByAi = true
                        touched.add(AiSubsystem.FAST_CHARGE)
                        actions.add("Charge Bypass")
                    }
                } else if (cfg.gamingStepDownFastCharge && features.isCharging && savedFc.mode > 0) {
                    if (kernelRepo.setFastChargeMode(0)) {
                        session.fastChargeModeOverridden = true
                        touched.add(AiSubsystem.FAST_CHARGE)
                        actions.add("Cool Charge")
                    }
                }
                if (cfg.gamingHapticsBoost) {
                    val punch = VibrationPreset.BUILT_IN.firstOrNull { it.id == "gaming_punch" }
                    if (punch != null) {
                        val boostCfg = prefs.vibrationConfig.value.copy(
                            ulevel = punch.ulevel,
                            gain = punch.gain,
                            ramVbatComp = punch.ramVbatComp,
                            contDrvLvl = punch.contDrvLvl,
                            contDrvLvlOv = punch.contDrvLvlOv,
                            contNumBrk = punch.contNumBrk,
                            motorProtectEnabled = punch.motorProtectEnabled
                        )
                        val res = kernelRepo.applyVibrationConfig(boostCfg, includeSystem = false, recordAudit = true)
                        if (res.hwApplied > 0) {
                            session.hapticsOverridden = true
                            touched.add(AiSubsystem.HAPTICS)
                            actions.add("4D Haptics")
                        }
                    }
                }
                if (cfg.gamingDropCaches) {
                    kernelRepo.dropCaches(3)
                    touched.add(AiSubsystem.MEMORY_ZRAM)
                    actions.add("Drop Caches")
                }
                if (cfg.gamingThermalSconfig && RootShell.exists(KernelPaths.XIAOMI_THERMAL_SCONFIG)) {
                    if (RootShell.writeNode(KernelPaths.XIAOMI_THERMAL_SCONFIG, "9", "AI Thermal Gaming")) {
                        session.thermalSconfigOverridden = true
                        touched.add(AiSubsystem.THERMAL)
                        actions.add("Thermal Gaming")
                    }
                }
            }

            AiWorkloadClass.HEAVY_COMPUTE -> {
                profileEngine.findById(cfg.computeProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (cfg.computeEnsureMglru && RootShell.exists(KernelPaths.MGLRU_ENABLED)) {
                    if (RootShell.writeNode(KernelPaths.MGLRU_ENABLED, "7", "AI MGLRU")) {
                        session.mglruOverridden = true
                        touched.add(AiSubsystem.MEMORY_ZRAM)
                        actions.add("MGLRU")
                    }
                }
                if (cfg.computeZramCompact) {
                    kernelRepo.compactZram()
                    touched.add(AiSubsystem.MEMORY_ZRAM)
                    actions.add("ZRAM Compact")
                }
                if (cfg.computeStepDownFastCharge && features.isCharging && savedFc.mode > 0) {
                    if (kernelRepo.setFastChargeMode(0)) {
                        session.fastChargeModeOverridden = true
                        touched.add(AiSubsystem.FAST_CHARGE)
                        actions.add("Cool Charge")
                    }
                }
            }

            AiWorkloadClass.MEDIA -> {
                profileEngine.findById(cfg.mediaProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (RootShell.exists(KernelPaths.ADRENO_IDLER_ACTIVE)) {
                    if (RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, "Y", "AI Media Adreno Idler", recordAudit = false)) {
                        session.adrenoIdlerOverridden = true
                        touched.add(AiSubsystem.GPU_IDLER)
                        actions.add("Adreno Idler")
                    }
                }
                if (cfg.mediaDcDimming && RootShell.exists(KernelPaths.ANTI_FLICKER_ROOT)) {
                    if (RootShell.writeNode("${KernelPaths.ANTI_FLICKER_ROOT}/dc", "1", "AI Media Anti-Flicker DC")) {
                        session.dcDimmingOverridden = true
                        touched.add(AiSubsystem.DISPLAY)
                        actions.add("DC Dimming")
                    }
                }
            }

            AiWorkloadClass.THERMAL_GUARD -> {
                touched.add(AiSubsystem.THERMAL)
                profileEngine.findById(cfg.thermalFallbackProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                if (cfg.thermalStepDownFastCharge && savedFc.mode > 0) {
                    if (kernelRepo.setFastChargeMode(0)) {
                        session.fastChargeModeOverridden = true
                        touched.add(AiSubsystem.FAST_CHARGE)
                        actions.add("FastCharge → Stock")
                    }
                }
                if (cfg.thermalPauseCharging && features.isCharging) {
                    if (kernelRepo.setChargeBypass(true)) {
                        session.bypassActivatedByAi = true
                        touched.add(AiSubsystem.FAST_CHARGE)
                        actions.add("Charge Paused")
                    }
                }
                if (session.thermalSconfigOverridden && RootShell.exists(KernelPaths.XIAOMI_THERMAL_SCONFIG)) {
                    RootShell.writeNode(KernelPaths.XIAOMI_THERMAL_SCONFIG, "0", "AI Thermal Guard Cooldown")
                    session.thermalSconfigOverridden = false
                }
                if (RootShell.exists(KernelPaths.ADRENO_IDLER_ACTIVE)) {
                    if (RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, "Y", "AI Thermal Adreno Idler", recordAudit = false)) {
                        session.adrenoIdlerOverridden = true
                        touched.add(AiSubsystem.GPU_IDLER)
                    }
                }
            }

            AiWorkloadClass.IDLE_BATTERY -> {
                profileEngine.findById(cfg.lowBatteryProfileId)?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
                val inNight = cfg.nightQuietWindow.isActiveAt(hour24)
                val wantWlBoost = cfg.lowBatteryWakelockBoost || (inNight && cfg.nightWakelockBoost)
                if (wantWlBoost) {
                    val safePreset = WakelockPowerPreset.BUILT_IN.firstOrNull { it.id == "batterypro_safe" }
                    val safeSaved = savedWl.blockedWakelocks.filterNot { WakelockCatalog.isWifiDataPathLock(it) }
                    val effectiveRules = safeSaved.ifEmpty { safePreset?.blockedWakelocks.orEmpty() }
                    val powerSaverWlCfg = WakelockPowerConfig(
                        blockerEnabled = true,
                        strictSafety = true,
                        blockedWakelocks = effectiveRules,
                        lpmDeepSleepEnabled = true,
                        wqPowerEfficient = true,
                        pmAsyncEnabled = true,
                        pmFreezeTimeoutMs = savedWl.pmFreezeTimeoutMs,
                        gpuIdleTimerMs = 48,
                        adrenoIdlerActive = true,
                        vmStatInterval = 30,
                        vmDirtyWriteback = 1500
                    )
                    val res = kernelRepo.applyFullWakelockPowerConfig(
                        config = powerSaverWlCfg,
                        includeDoze = false,
                        includeAppRules = false,
                        recordAudit = true
                    )
                    if (res.ok) {
                        session.wakelockOverridden = true
                        session.adrenoIdlerOverridden = true
                        touched.add(AiSubsystem.WAKELOCK_POWER)
                        touched.add(AiSubsystem.GPU_IDLER)
                        actions.add("WakelockPro Safe (${effectiveRules.size}r) + LPM")
                    }
                }
                if (inNight && cfg.nightDcDimming && RootShell.exists(KernelPaths.ANTI_FLICKER_ROOT)) {
                    if (RootShell.writeNode("${KernelPaths.ANTI_FLICKER_ROOT}/dc", "1", "AI Night Anti-Flicker DC")) {
                        session.dcDimmingOverridden = true
                        touched.add(AiSubsystem.DISPLAY)
                        actions.add("Night DC")
                    }
                }
            }

            AiWorkloadClass.DAILY_SMOOTH -> {
                profileEngine.findById("daily_smooth")?.let {
                    profileEngine.applyProfile(it)
                    actions.add(it.nameEn)
                }
            }
        }

        val summary = actions.joinToString(" + ").ifBlank { target.titleEn }
        if (target != AiWorkloadClass.DAILY_SMOOTH) {
            session.activeSession = AiActiveSession(
                targetClass = target,
                startedAtMs = session.activeSession?.takeIf { it.targetClass == target }?.startedAtMs ?: System.currentTimeMillis(),
                baselineProfileId = decisionEngine.baselineProfileId(),
                triggeredBy = triggeredBy,
                controlledSubsystems = session.controlledSubsystemSet().map { it.key },
                appliedSummary = summary
            )
        }
        return summary to touched
    }

    private suspend fun restoreSessionInternal(
        restoreProfileId: String,
        exitedClass: AiWorkloadClass,
        snap: HardwareSnapshot?
    ): Pair<String, Set<AiSubsystem>> {
        val restoredItems = mutableListOf<String>()
        val touched = linkedSetOf(AiSubsystem.CPU_PROFILES)

        // 1. Restore baseline KernelProfile
        val prof = profileEngine.findById(restoreProfileId) ?: profileEngine.findById("stock_obsidian")
        if (prof != null) {
            profileEngine.applyProfile(prof)
            restoredItems.add(prof.nameEn)
        }

        // 2. Release Charge Bypass ONLY if AI engaged it AND Charge Guard does not currently require bypass!
        if (session.bypassActivatedByAi) {
            val guardNeedsBypass = shouldChargeGuardHoldBypass(snap)
            if (!guardNeedsBypass) {
                kernelRepo.setChargeBypass(false)
                restoredItems.add("Charging Resumed")
            } else {
                restoredItems.add("Bypass Kept (Charge Guard)")
            }
            touched.add(AiSubsystem.FAST_CHARGE)
        }

        // 3. Restore FastChargePro mode (respecting Night Cool Charging if still active!)
        if (session.fastChargeModeOverridden) {
            val savedFcMode = prefs.fastChargeConfig.value.mode
            if (!nightCoolChargingOverridden) {
                kernelRepo.setFastChargeMode(savedFcMode)
                restoredItems.add("FastCharge Mode $savedFcMode")
            }
            touched.add(AiSubsystem.FAST_CHARGE)
        }

        // 4. Restore Xiaomi Thermal sconfig
        if (session.thermalSconfigOverridden && RootShell.exists(KernelPaths.XIAOMI_THERMAL_SCONFIG)) {
            RootShell.writeNode(KernelPaths.XIAOMI_THERMAL_SCONFIG, "0", "AI Thermal Default Restore")
            touched.add(AiSubsystem.THERMAL)
            restoredItems.add("Thermal Default")
        }

        // 5. Restore GPU force_no_nap & Adreno Idler to user's EXACT saved WakelockPowerConfig!
        val savedWl = prefs.wakelockConfig.value
        if (session.gpuNoNapOverridden) {
            RootShell.writeNode("${KernelPaths.KGSL_ROOT}/force_no_nap", "0", "AI Restore GPU Nap", recordAudit = false)
            touched.add(AiSubsystem.GPU_IDLER)
        }
        if (session.adrenoIdlerOverridden && RootShell.exists(KernelPaths.ADRENO_IDLER_ACTIVE)) {
            val wantIdler = if (savedWl.adrenoIdlerActive) "Y" else "N"
            RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, wantIdler, "AI Restore Adreno Idler", recordAudit = false)
            touched.add(AiSubsystem.GPU_IDLER)
        }

        // 6. Restore MGLRU to BatteryPro V2 safe OFF default if AI enabled it
        if (session.mglruOverridden && RootShell.exists(KernelPaths.MGLRU_ENABLED)) {
            RootShell.writeNode(KernelPaths.MGLRU_ENABLED, "0", "AI Restore MGLRU OFF", recordAudit = false)
            touched.add(AiSubsystem.MEMORY_ZRAM)
        }

        // 7. Restore Wakelock & Power Studio config to user's saved baseline
        if (session.wakelockOverridden) {
            if (savedWl.hasCustomSaved) {
                kernelRepo.applyFullWakelockPowerConfig(
                    config = savedWl,
                    includeDoze = false,
                    includeAppRules = false,
                    recordAudit = false
                )
            } else {
                kernelRepo.setWakelockBlockerEnabled(savedWl.blockerEnabled)
            }
            touched.add(AiSubsystem.WAKELOCK_POWER)
            restoredItems.add("Wakelock Baseline")
        }

        // 8. Restore AW8624 Linear Haptics to user's saved VibrationConfig
        if (session.hapticsOverridden) {
            val savedVib = prefs.vibrationConfig.value
            val restoreVib = if (savedVib.hasCustomSaved) {
                savedVib
            } else {
                val stock = VibrationPreset.BUILT_IN.first()
                VibrationConfig(
                    ulevel = stock.ulevel,
                    gain = stock.gain,
                    ramVbatComp = stock.ramVbatComp,
                    contDrvLvl = stock.contDrvLvl,
                    contDrvLvlOv = stock.contDrvLvlOv,
                    contNumBrk = stock.contNumBrk,
                    motorProtectEnabled = stock.motorProtectEnabled
                )
            }
            kernelRepo.applyVibrationConfig(restoreVib, includeSystem = false, recordAudit = false)
            touched.add(AiSubsystem.HAPTICS)
            restoredItems.add("Haptics Baseline")
        }

        // 9. Restore Display Anti-Flicker DC to user's saved DisplayConfig
        if (session.dcDimmingOverridden && RootShell.exists(KernelPaths.ANTI_FLICKER_ROOT)) {
            val wantDc = if (prefs.displayConfig.value.antiFlickerDc > 0) "1" else "0"
            RootShell.writeNode("${KernelPaths.ANTI_FLICKER_ROOT}/dc", wantDc, "AI Restore Anti-Flicker DC", recordAudit = false)
            touched.add(AiSubsystem.DISPLAY)
            restoredItems.add("Display DC Baseline")
        }

        session.reset()
        return restoredItems.joinToString(" + ").ifBlank { "Restored (${exitedClass.titleEn})" } to touched
    }

    private suspend fun shouldChargeGuardHoldBypass(snap: HardwareSnapshot?): Boolean {
        val s = prefs.settings.value
        if (!s.chargeGuardEnabled) return false
        val quick = if (snap == null) runCatching { kernelRepo.readQuickBatteryForGuard() }.getOrNull() else null
        val batPct = snap?.batteryPct ?: (if (quick?.valid == true) quick.pct else 0)
        val batTemp = snap?.batteryTempC ?: (if (quick?.valid == true) quick.tempC else 0f)
        if (batPct <= 0) return false
        return batPct >= s.chargeStopPct || batTemp >= s.chargeMaxTempC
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
            evalMutex.withLock {
                decisionEngine.markManuallyActivated(workload, baseline)
                val (applied, touched) = applyWorkloadPackInternal(
                    target = workload,
                    cfg = cfg,
                    features = _liveState.value.features,
                    triggeredBy = "USER_ACCEPTED"
                )
                logDecision(
                    cls = workload,
                    conf = _liveState.value.confidencePct,
                    pkg = packageName,
                    label = appLabel,
                    action = if (alwaysAuto) "USER_ALWAYS_AUTO" else "USER_ACCEPTED",
                    details = applied,
                    infUs = _liveState.value.inferenceMicros
                )
                syncSessionToLiveState()
                emitFeedback(
                    workload = workload,
                    isRestore = false,
                    titleAr = "تم تفعيل ${workload.titleAr}",
                    titleEn = "Activated ${workload.titleEn}",
                    detailAr = applied.take(56),
                    detailEn = applied.take(56),
                    badge = if (alwaysAuto) "AUTO" else "OK",
                    affected = touched,
                    showToast = true
                )
            }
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
        val avgMedia = if (all.isNotEmpty()) all.map { it.mediaBias }.average().toFloat() else 0f
        val avgComp = if (all.isNotEmpty()) all.map { it.computeBias }.average().toFloat() else 0f
        val avgGame = if (all.isNotEmpty()) all.map { it.gamingBias }.average().toFloat() else 0f
        // Map [-2..+2] to Q10 kernel bias [-400..+400] for [IDLE, DAILY, MEDIA, COMPUTE, GAMING, THERMAL]
        val w = listOf(
            0,
            0,
            (avgMedia * 150f).toInt().coerceIn(-400, 400),
            (avgComp * 150f).toInt().coerceIn(-400, 400),
            (avgGame * 150f).toInt().coerceIn(-400, 400),
            0
        )
        KernelAiBridge.syncCalibratedWeights(w)
    }

    fun triggerSimulationPrompt(workload: AiWorkloadClass = AiWorkloadClass.GAMING) {
        val simFeat = _liveState.value.features.copy(
            gpuBusyPct = when (workload) {
                AiWorkloadClass.GAMING -> 84f
                AiWorkloadClass.MEDIA -> 28f
                else -> 14f
            },
            bigLoadPct = if (workload == AiWorkloadClass.MEDIA) 18f else 86f,
            socTempC = if (workload == AiWorkloadClass.THERMAL_GUARD) 48.5f else 39.4f,
            foregroundPackage = "com.obsidian.demo.${workload.kernelName}",
            foregroundLabel = when (workload) {
                AiWorkloadClass.GAMING -> "Gaming Session (Test)"
                AiWorkloadClass.MEDIA -> "4K Video Stream (Test)"
                AiWorkloadClass.THERMAL_GUARD -> "Thermal Stress (Test)"
                else -> "Heavy Task (Test)"
            }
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
            AiWorkloadClass.MEDIA -> if (isAr) {
                "🎬 Obsidian AI — تشغيل فيديو وبث ($confidencePct%)" to
                    "${if (appText.isNotBlank()) "$appText · " else ""}GPU ${features.gpuBusyPct.toInt()}% — هل تريد تفعيل حزمة الوسائط الموفرة والسلسة؟"
            } else {
                "🎬 Obsidian AI — Media Playback Detected ($confidencePct%)" to
                    "${if (appText.isNotBlank()) "$appText · " else ""}GPU ${features.gpuBusyPct.toInt()}% — Enable smooth efficient Media Pack?"
            }
            AiWorkloadClass.THERMAL_GUARD -> if (isAr) {
                "🌡️ Obsidian AI — تنبيه حراري استباقي (${"%.1f".format(features.socTempC)}°C)" to
                    "معدل الارتفاع +${"%.1f".format(features.tempSlopeCPerMin)}°C/د — هل تريد تفعيل الحماية الحرارية وتهدئة الشحن؟"
            } else {
                "🌡️ Obsidian AI — Predictive Thermal Alert (${"%.1f".format(features.socTempC)}°C)" to
                    "Rising +${"%.1f".format(features.tempSlopeCPerMin)}°C/min — Activate Thermal Guard & Cool Charging?"
            }
            else -> if (isAr) {
                "🔋 Obsidian AI — توصية توفير البطارية (${features.batteryPct}%)" to
                    "البطارية منخفضة — هل تريد تفعيل Ultra Battery وحماية WakelockPro؟"
            } else {
                "🔋 Obsidian AI — Battery Saver Suggested (${features.batteryPct}%)" to
                    "Battery is low — Enable Ultra Battery & WakelockPro Safe Saver?"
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

    private fun emitFeedback(
        workload: AiWorkloadClass,
        isRestore: Boolean,
        titleAr: String,
        titleEn: String,
        detailAr: String,
        detailEn: String,
        badge: String,
        affected: Set<AiSubsystem>,
        showToast: Boolean
    ) {
        _liveEvents.tryEmit(
            AiLiveFeedbackEvent(
                workload = workload,
                isRestore = isRestore,
                titleAr = titleAr,
                titleEn = titleEn,
                detailAr = detailAr,
                detailEn = detailEn,
                badge = badge,
                affectedSubsystems = affected,
                showToast = showToast
            )
        )
    }

    private fun syncSessionToLiveState() {
        _liveState.value = _liveState.value.copy(
            currentlyBoostedClass = decisionEngine.activeBoostedClass,
            activeSession = session.activeSession,
            nightCoolChargingActive = nightCoolChargingOverridden
        )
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

    private fun isManualPerAppRuleActive(fgPkg: String): Boolean {
        if (fgPkg.isBlank() || !prefs.settings.value.perAppEnabled) return false
        return try {
            db.getPerAppRules().any { it.enabled && it.packageName == fgPkg }
        } catch (_: Throwable) {
            false
        }
    }

    private fun detectForegroundAppContext(now: Long): Pair<String, CachedAppCategory> {
        val empty = "" to CachedAppCategory("", isGame = false, isDevCompute = false, isMedia = false)
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return empty
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 20_000L, now)
            val pkg = stats?.maxByOrNull { it.lastTimeUsed }?.packageName.orEmpty()
            if (pkg.isBlank() || pkg == context.packageName) return pkg to CachedAppCategory("", false, false, false)
            pkgMetaCache[pkg]?.let { return pkg to it }

            val pm = context.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            val label = pm.getApplicationLabel(ai).toString()
            val lower = pkg.lowercase(Locale.US)

            val isGame = (ai.category == ApplicationInfo.CATEGORY_GAME) ||
                GAME_PKG_HINTS.any { lower.contains(it) }
            val isDev = !isGame && DEV_COMPUTE_PKG_HINTS.any { lower.contains(it) }
            val isMedia = !isGame && !isDev && (
                ai.category == ApplicationInfo.CATEGORY_VIDEO ||
                    ai.category == ApplicationInfo.CATEGORY_AUDIO ||
                    MEDIA_PKG_HINTS.any { lower.contains(it) }
                )

            val cat = CachedAppCategory(label, isGame = isGame, isDevCompute = isDev, isMedia = isMedia)
            pkgMetaCache[pkg] = cat
            pkg to cat
        } catch (_: Throwable) {
            empty
        }
    }

    fun resetLearning() {
        db.clearAllAiAppMemories()
        decisionEngine.clearCooldowns()
        session.reset()
        nightCoolChargingOverridden = false
        _appMemories.value = emptyList()
        syncSessionToLiveState()
    }

    fun clearHistory() {
        db.clearAiDecisions()
        _decisions.value = emptyList()
    }

    companion object {
        const val AI_PROMPT_NOTIF_ID = 4150
        const val AI_INFO_NOTIF_ID = 4151

        private val GAME_PKG_HINTS = listOf(
            "game", "pubg", "igame", "genshin", "codm", "freefire", "mobilelegends",
            "wildrift", "mihoyo", "supercell", "epicgames", "minecraft", "roblox",
            "activision", "gameloft", "ppsspp", "dolphinemu", "citra", "yuzu", "aethersx2", "nethersx2"
        )

        private val DEV_COMPUTE_PKG_HINTS = listOf(
            "termux", "aide", "vscode", "acode", "spck", "pydroid", "cxxdroid",
            "capcut", "lemon.lvoverseas", "lightroom", "kinemaster", "inshot",
            "blender", "ffmpeg", "zarchiver", "winlator", "mobox", "geekbench", "antutu", "3dmark"
        )

        private val MEDIA_PKG_HINTS = listOf(
            "youtube", "revanced", "newpipe", "netflix", "twitch", "vlc", "mxtech",
            "primevideo", "amazon.avod", "disney", "spotify", "mpv", "kodi", "plex",
            "shahid", "watchit", "crunchyroll", "tiktok", "musically", "bilibili", "deezer", "anghami"
        )
    }
}

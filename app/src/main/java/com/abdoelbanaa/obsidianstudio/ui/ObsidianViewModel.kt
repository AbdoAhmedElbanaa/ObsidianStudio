package com.abdoelbanaa.obsidianstudio.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.core.ai.*
import com.abdoelbanaa.obsidianstudio.core.analytics.BatteryAnalyticsEngine
import com.abdoelbanaa.obsidianstudio.core.data.UserSettings
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.kernel.WakelockCatalog
import com.abdoelbanaa.obsidianstudio.core.model.*
import com.abdoelbanaa.obsidianstudio.core.root.RootDiagnostics
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import com.abdoelbanaa.obsidianstudio.service.ObsidianMonitorService
import com.abdoelbanaa.obsidianstudio.ui.components.ActionToastClassifier
import com.abdoelbanaa.obsidianstudio.ui.components.ActionToastPhase
import com.abdoelbanaa.obsidianstudio.ui.components.ActionToastState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class InstalledAppInfo(
    val packageName: String,
    val label: String
)

data class TelemetryHistory(
    val cpuLoads: List<Float> = emptyList(),
    val gpuBusy: List<Float> = emptyList(),
    val powerWatts: List<Float> = emptyList(),
    val tempsC: List<Float> = emptyList(),
    val netTotalKbps: List<Float> = emptyList()
)

class ObsidianViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ObsidianApplication
    val prefs = app.preferences
    val settings: StateFlow<UserSettings> = prefs.settings
    val aiConfig: StateFlow<AiConfig> = prefs.aiConfig
    val displayConfig: StateFlow<DisplayConfig> = prefs.displayConfig
    val vibrationConfig: StateFlow<VibrationConfig> = prefs.vibrationConfig
    val fastChargeConfig: StateFlow<FastChargeConfig> = prefs.fastChargeConfig
    val wakelockConfig: StateFlow<WakelockPowerConfig> = prefs.wakelockConfig
    val customWakelockPresets: StateFlow<List<WakelockPowerPreset>> = prefs.customWakelockPresets
    val wakelockBaseline: StateFlow<WakelockBaselineSnapshot?> = prefs.wakelockBaseline
    val customVibrationPresets: StateFlow<List<VibrationPreset>> = prefs.customVibrationPresets
    val aiLiveState: StateFlow<AiInferenceResult> = app.aiRuntime.liveState
    val aiDecisions: StateFlow<List<AiDecisionEvent>> = app.aiRuntime.decisions
    val aiAppMemories: StateFlow<List<AiAppMemoryEntry>> = app.aiRuntime.appMemories
    val rootDiagnostics: StateFlow<RootDiagnostics> = RootShell.diagnostics
    val auditLog: StateFlow<List<ChangeAuditEntry>> = RootShell.auditLog

    private val repo = app.kernelRepository
    private val profileEngine = app.profileEngine
    private val reportGenerator = app.reportGenerator
    private val aiRuntime = app.aiRuntime
    private val db = app.database

    val snapshot: StateFlow<HardwareSnapshot> = app.liveSnapshot

    private val _history = MutableStateFlow(TelemetryHistory())
    val history: StateFlow<TelemetryHistory> = _history.asStateFlow()

    private val _cpuState = MutableStateFlow(CpuFullState())
    val cpuState: StateFlow<CpuFullState> = _cpuState.asStateFlow()

    private val _gpuState = MutableStateFlow(GpuDevfreqState())
    val gpuState: StateFlow<GpuDevfreqState> = _gpuState.asStateFlow()

    private val _memState = MutableStateFlow(MemoryZramState())
    val memState: StateFlow<MemoryZramState> = _memState.asStateFlow()

    private val _displayState = MutableStateFlow(DisplayState())
    val displayState: StateFlow<DisplayState> = _displayState.asStateFlow()

    private val _vibrationState = MutableStateFlow(VibrationState())
    val vibrationState: StateFlow<VibrationState> = _vibrationState.asStateFlow()

    private val _storageNet = MutableStateFlow(StorageNetworkState())
    val storageNet: StateFlow<StorageNetworkState> = _storageNet.asStateFlow()

    private val _thermalState = MutableStateFlow(ThermalFullState())
    val thermalState: StateFlow<ThermalFullState> = _thermalState.asStateFlow()

    private val _integrityState = MutableStateFlow(ObsidianIntegrityState())
    val integrityState: StateFlow<ObsidianIntegrityState> = _integrityState.asStateFlow()

    private val _profiles = MutableStateFlow<List<KernelProfile>>(emptyList())
    val profiles: StateFlow<List<KernelProfile>> = _profiles.asStateFlow()

    private val _perAppRules = MutableStateFlow<List<PerAppRule>>(emptyList())
    val perAppRules: StateFlow<List<PerAppRule>> = _perAppRules.asStateFlow()

    private val _batterySummary = MutableStateFlow(BatteryAnalyticsSummary())
    val batterySummary: StateFlow<BatteryAnalyticsSummary> = _batterySummary.asStateFlow()

    private val _historicalSamples = MutableStateFlow<List<TelemetrySample>>(emptyList())
    val historicalSamples: StateFlow<List<TelemetrySample>> = _historicalSamples.asStateFlow()

    private val _savedReports = MutableStateFlow<List<SavedReportMeta>>(emptyList())
    val savedReports: StateFlow<List<SavedReportMeta>> = _savedReports.asStateFlow()

    private val _dmesgLines = MutableStateFlow<List<DmesgLine>>(emptyList())
    val dmesgLines: StateFlow<List<DmesgLine>> = _dmesgLines.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _wakelockState = MutableStateFlow(WakelockStudioState())
    val wakelockState: StateFlow<WakelockStudioState> = _wakelockState.asStateFlow()

    private val _androidPowerState = MutableStateFlow(AndroidPowerDozeState())
    val androidPowerState: StateFlow<AndroidPowerDozeState> = _androidPowerState.asStateFlow()

    private val _appPowerEntries = MutableStateFlow<List<AppPowerRule>>(emptyList())
    val appPowerEntries: StateFlow<List<AppPowerRule>> = _appPowerEntries.asStateFlow()

    private val _wakelockBusy = MutableStateFlow(false)
    val wakelockBusy: StateFlow<Boolean> = _wakelockBusy.asStateFlow()

    private val wlJson = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    private val _actionToast = MutableStateFlow<ActionToastState?>(null)
    val actionToast: StateFlow<ActionToastState?> = _actionToast.asStateFlow()

    private val actionSeq = AtomicLong(0L)
    private val pendingActions = AtomicInteger(0)
    private var toastDismissJob: Job? = null
    private val refreshJobs = ConcurrentHashMap<String, Job>()

    private data class ActionToken(val id: Long, val startedAtMs: Long)

    private data class ActionOutcome(
        val phase: ActionToastPhase,
        val titleAr: String,
        val titleEn: String,
        val detailAr: String = "",
        val detailEn: String = "",
        val verifiedValue: String = ""
    )

    private var pollingJob: Job? = null
    @Volatile
    private var uiVisible: Boolean = false

    init {
        viewModelScope.launch {
            aiRuntime.liveEvents.collect { ev ->
                scheduleSnapshotRefresh(90L)
                if (AiSubsystem.CPU_PROFILES in ev.affectedSubsystems) scheduleCpuRefresh(90L)
                if (AiSubsystem.GPU_IDLER in ev.affectedSubsystems) scheduleGpuRefresh(90L)
                if (AiSubsystem.MEMORY_ZRAM in ev.affectedSubsystems) scheduleMemoryRefresh(110L)
                if (AiSubsystem.WAKELOCK_POWER in ev.affectedSubsystems) scheduleWakelockRefresh(110L)
                if (AiSubsystem.HAPTICS in ev.affectedSubsystems) scheduleVibrationRefresh(110L)
                if (AiSubsystem.DISPLAY in ev.affectedSubsystems) scheduleDisplayRefresh(110L)
                if (AiSubsystem.THERMAL in ev.affectedSubsystems) refreshThermal()
                if (ev.showToast && uiVisible) {
                    showInstantToast(
                        phase = if (ev.workload == AiWorkloadClass.THERMAL_GUARD && !ev.isRestore) {
                            ActionToastPhase.WARNING
                        } else {
                            ActionToastPhase.SUCCESS
                        },
                        titleAr = ev.titleAr,
                        titleEn = ev.titleEn,
                        detailAr = ev.detailAr,
                        detailEn = ev.detailEn,
                        verifiedValue = ev.badge
                    )
                }
            }
        }
        viewModelScope.launch {
            try {
                val ok = RootShell.probeRoot(forceReconnect = false)
                if (ok) {
                    KernelAiBridge.syncConfig(prefs.aiConfig.value)
                    reconcileSavedVibrationIfNeeded()
                    reconcileSavedWakelockIfNeeded()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
            syncMonitorService()
            refreshProfilesAndRules()
            refreshReports()
            if (uiVisible) {
                startPolling()
            }
        }
    }

    fun onAppStarted() {
        uiVisible = true
        if (pollingJob?.isActive != true) {
            startPolling()
        }
    }

    fun onAppStopped() {
        uiVisible = false
        pollingJob?.cancel()
        pollingJob = null
    }

    fun startPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            while (isActive && uiVisible) {
                try {
                    val interactive = pm?.isInteractive ?: true
                    if (!interactive) {
                        delay(5000L)
                        continue
                    }
                    val interval = settings.value.pollIntervalMs.coerceIn(500L, 5000L)
                    val snap = app.sampleTelemetryShared(minAgeMs = (interval - 250L).coerceAtLeast(350L))
                    _history.update { h ->
                        h.copy(
                            cpuLoads = (h.cpuLoads + snap.cpuTotalLoadPct).takeLast(60),
                            gpuBusy = (h.gpuBusy + snap.gpuBusyPct).takeLast(60),
                            powerWatts = (h.powerWatts + snap.batteryPowerW).takeLast(60),
                            tempsC = (h.tempsC + snap.hottestTempC.coerceAtLeast(snap.batteryTempC)).takeLast(60),
                            netTotalKbps = (h.netTotalKbps + (snap.netRxKbps + snap.netTxKbps)).takeLast(60)
                        )
                    }
                    app.recordTelemetrySampleIfDue(snap, true, 60_000L)
                    // Keep UI live AI brain fresh without hammering obsidian_ai if service just ticked
                    aiRuntime.evaluateRealtime(snap, executeDirectives = false)
                } catch (_: Throwable) {
                }
                delay(settings.value.pollIntervalMs.coerceIn(500L, 5000L))
            }
        }
    }

    fun onAppResumed() = viewModelScope.launch {
        try {
            if (!RootShell.rootGranted.value) {
                // Never force-close an active rootShell started by init {} during cold launch!
                val ok = RootShell.probeRoot(forceReconnect = false)
                if (ok) {
                    app.telemetryReader.invalidateStaticCache()
                    KernelAiBridge.syncConfig(prefs.aiConfig.value)
                    scheduleSnapshotRefresh(0L)
                    reconcileSavedVibrationIfNeeded()
                    reconcileSavedWakelockIfNeeded()
                    refreshAllSubsystems()
                    notify("Root connected (UID=0 · ${RootShell.diagnostics.value.strategy})")
                }
            } else {
                reconcileSavedVibrationIfNeeded()
                reconcileSavedWakelockIfNeeded()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
        }
    }

    fun requestRootAgain() = runAction(
        loadingAr = "جاري فحص وتثبيت جلسة الروت…",
        loadingEn = "Reconnecting root session…",
        detailAr = "UID=0 عبر KazeSU / libsu",
        detailEn = "UID=0 via KazeSU / libsu",
        timeoutMs = 38_000L
    ) {
        val ok = RootShell.probeRoot(forceReconnect = true)
        if (ok) {
            app.telemetryReader.invalidateStaticCache()
            KernelAiBridge.syncConfig(prefs.aiConfig.value)
            scheduleSnapshotRefresh(0L)
            viewModelScope.launch(Dispatchers.IO) {
                reconcileSavedVibrationIfNeeded()
                reconcileSavedWakelockIfNeeded()
            }
            refreshAllSubsystems()
            val d = RootShell.diagnostics.value
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم الاتصال بالروت بنجاح",
                titleEn = "Root session active",
                detailAr = d.strategy,
                detailEn = d.strategy,
                verifiedValue = "UID=${d.uid}"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "تم رفض صلاحية الروت",
                titleEn = "Root access denied",
                detailAr = "فعّل Obsidian Studio داخل KazeSU Manager ثم أعد المحاولة",
                detailEn = "Grant Obsidian Studio in KazeSU Manager, then retry"
            )
        }
    }

    private fun refreshAllSubsystems() {
        refreshCpu()
        refreshGpu()
        refreshMemory()
        refreshDisplay()
        refreshVibration()
        refreshStorageNetwork()
        refreshThermal()
        refreshIntegrity()
        refreshWakelockStudio()
    }

    // --- Coalesced Loaders (1-roundtrip batched under Dispatchers.IO, cancel stale in-flight calls) ---

    private fun scheduleRefresh(key: String, delayMs: Long = 90L, block: suspend () -> Unit): Job {
        refreshJobs.remove(key)?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO) {
            if (delayMs > 0L) delay(delayMs)
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
        refreshJobs[key] = job
        job.invokeOnCompletion { refreshJobs.remove(key, job) }
        return job
    }

    private fun scheduleSnapshotRefresh(delayMs: Long = 90L) = scheduleRefresh("snapshot", delayMs) {
        app.sampleTelemetryShared(minAgeMs = 0L)
    }

    private fun scheduleCpuRefresh(delayMs: Long = 90L) = scheduleRefresh("cpu", delayMs) {
        _cpuState.value = repo.loadCpuFullState()
    }

    private fun scheduleGpuRefresh(delayMs: Long = 90L) = scheduleRefresh("gpu", delayMs) {
        _gpuState.value = repo.loadGpuDevfreqState()
    }

    private fun scheduleMemoryRefresh(delayMs: Long = 90L) = scheduleRefresh("memory", delayMs) {
        _memState.value = repo.loadMemoryZramState()
    }

    private fun scheduleDisplayRefresh(delayMs: Long = 90L) = scheduleRefresh("display", delayMs) {
        _displayState.value = repo.loadDisplayState()
    }

    private fun scheduleVibrationRefresh(delayMs: Long = 90L) = scheduleRefresh("vibration", delayMs) {
        val prev = _vibrationState.value
        val fresh = repo.loadVibrationState()
        _vibrationState.value = fresh.copy(
            measuredF0Hz = prev.measuredF0Hz,
            measuredLraOhm = prev.measuredLraOhm,
            measuredVbatMv = prev.measuredVbatMv
        )
    }

    private fun scheduleWakelockRefresh(delayMs: Long = 90L) = scheduleRefresh("wakelock", delayMs) {
        _wakelockBusy.value = true
        try {
            val fresh = repo.loadWakelockStudioState()
            _wakelockState.value = fresh
            app.updateSnapshotOptimistic { s ->
                s.copy(
                    wakelockBlockerSupported = fresh.backend != WakelockBlockerBackend.NONE,
                    wakelockBlockerEnabled = fresh.blockerEnabled,
                    wakelockBlockedRulesCount = fresh.activeRulesCount,
                    wakelockTotalBlockedEvents = fresh.totalBlockedEvents
                )
            }
        } finally {
            _wakelockBusy.value = false
        }
    }

    /**
     * Ultra-fast (~12ms) verification sync after single wakelock/power writes
     * so rapid user clicks never queue behind a full wakeup-source scan.
     */
    private fun scheduleWakelockQuickSync(delayMs: Long = 50L) = scheduleRefresh("wakelock_quick", delayMs) {
        val current = _wakelockState.value
        val fresh = if (current.loaded) repo.loadWakelockBlockerQuickState(current) else repo.loadWakelockStudioState()
        _wakelockState.value = fresh
        app.updateSnapshotOptimistic { s ->
            s.copy(
                wakelockBlockerSupported = fresh.backend != WakelockBlockerBackend.NONE,
                wakelockBlockerEnabled = fresh.blockerEnabled,
                wakelockBlockedRulesCount = fresh.activeRulesCount,
                wakelockTotalBlockedEvents = fresh.totalBlockedEvents
            )
        }
    }

    private fun scheduleAndroidPowerRefresh(delayMs: Long = 90L) = scheduleRefresh("android_power", delayMs) {
        _wakelockBusy.value = true
        try {
            _androidPowerState.value = repo.loadAndroidPowerAndDozeState()
        } finally {
            _wakelockBusy.value = false
        }
    }

    fun refreshCpu() = scheduleCpuRefresh(0L)
    fun refreshGpu() = scheduleGpuRefresh(0L)
    fun refreshMemory() = scheduleMemoryRefresh(0L)
    fun refreshDisplay() = scheduleDisplayRefresh(0L)
    fun refreshVibration() = scheduleVibrationRefresh(0L)
    fun refreshStorageNetwork() = scheduleRefresh("storage_net", 0L) { _storageNet.value = repo.loadStorageNetworkState() }
    fun refreshThermal() = scheduleRefresh("thermal", 0L) { _thermalState.value = repo.loadThermalFullState() }
    fun refreshIntegrity() = scheduleRefresh("integrity", 0L) { _integrityState.value = repo.loadObsidianIntegrity() }
    fun refreshDmesg() = scheduleRefresh("dmesg", 0L) { _dmesgLines.value = repo.loadDmesg(350) }

    fun refreshBatteryAnalytics(hoursBack: Int = 24) = viewModelScope.launch(Dispatchers.IO) {
        val since = System.currentTimeMillis() - hoursBack * 3_600_000L
        val samples = db.getTelemetrySamplesSince(since)
        val wakes = repo.loadTopWakelocks()
        _historicalSamples.value = samples
        _batterySummary.value = BatteryAnalyticsEngine.computeSummary(
            samples = samples,
            deepSleepPct = snapshot.value.deepSleepPct,
            wakelocks = wakes
        )
    }

    fun refreshProfilesAndRules() = viewModelScope.launch(Dispatchers.IO) {
        _profiles.value = profileEngine.allProfiles()
        _perAppRules.value = db.getPerAppRules()
    }

    fun refreshReports() = viewModelScope.launch(Dispatchers.IO) {
        _savedReports.value = db.getSavedReports()
    }

    fun loadInstalledApps() = viewModelScope.launch(Dispatchers.IO) {
        if (_installedApps.value.isNotEmpty()) return@launch
        val pm = app.packageManager
        val list = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { InstalledAppInfo(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
        _installedApps.value = list
    }

    // --- CPU Mutations (instant 0ms optimistic UI + verified ActionToast + coalesced refresh) ---

    fun setGovernor(policyId: Int, governor: String) = runAction(
        loadingAr = "جاري تفعيل حاكم $governor…",
        loadingEn = "Setting policy$policyId governor…",
        detailAr = "policy$policyId",
        detailEn = governor,
        optimistic = {
            _cpuState.update { st ->
                st.copy(
                    clusters = st.clusters.map { cl ->
                        if (cl.policyId == policyId) cl.copy(governor = governor) else cl
                    }
                )
            }
            app.updateSnapshotOptimistic { s ->
                if (policyId == 0) s.copy(littleGov = governor) else s.copy(bigGov = governor)
            }
        }
    ) {
        val path = "${KernelPaths.policyDir(policyId)}/scaling_governor"
        val ok = repo.setClusterGovernor(policyId, governor)
        scheduleCpuRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تفعيل حاكم policy$policyId",
                titleEn = "policy$policyId governor verified",
                verifiedValue = latestVerifiedReadback(path).ifBlank { governor }
            )
        } else {
            scheduleSnapshotRefresh(0L)
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تغيير حاكم policy$policyId",
                titleEn = "Failed to set governor",
                detailAr = governor,
                detailEn = governor
            )
        }
    }

    fun setClusterFreq(policyId: Int, minKhz: Int? = null, maxKhz: Int? = null) = runAction(
        loadingAr = "جاري ضبط تردد policy$policyId…",
        loadingEn = "Updating policy$policyId frequency…",
        optimistic = {
            _cpuState.update { st ->
                st.copy(
                    clusters = st.clusters.map { cl ->
                        if (cl.policyId == policyId) {
                            cl.copy(
                                minFreqKhz = minKhz ?: cl.minFreqKhz,
                                maxFreqKhz = maxKhz ?: cl.maxFreqKhz
                            )
                        } else cl
                    }
                )
            }
        }
    ) {
        val ok = repo.setClusterFreqBounds(policyId, minKhz, maxKhz)
        scheduleCpuRefresh(if (ok) 90L else 0L)
        val summary = buildString {
            if (minKhz != null) append("Min ${minKhz / 1000} MHz")
            if (maxKhz != null) {
                if (isNotEmpty()) append(" · ")
                append("Max ${maxKhz / 1000} MHz")
            }
        }
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تثبيت تردد policy$policyId",
                titleEn = "Frequency verified (policy$policyId)",
                verifiedValue = summary
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تحديث تردد policy$policyId",
                titleEn = "Failed to update frequency",
                detailAr = summary,
                detailEn = summary
            )
        }
    }

    fun setGovernorParam(policyId: Int, governor: String, param: String, value: String) = runAction(
        loadingAr = "جاري ضبط $param…",
        loadingEn = "Applying $governor/$param…",
        detailAr = "$governor → $value",
        detailEn = "policy$policyId → $value",
        optimistic = {
            if (param != "boost") {
                _cpuState.update { st ->
                    st.copy(
                        clusters = st.clusters.map { cl ->
                            if (cl.policyId == policyId && cl.governor == governor) {
                                val nextParams = LinkedHashMap(cl.governorParams)
                                nextParams[param] = value
                                cl.copy(governorParams = nextParams)
                            } else cl
                        }
                    )
                }
            }
        }
    ) {
        val path = "${KernelPaths.policyGovDir(policyId, governor)}/$param"
        val ok = repo.setGovernorParam(policyId, governor, param, value)
        scheduleCpuRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تطبيق $param",
                titleEn = "$governor/$param applied",
                detailAr = governor,
                detailEn = "policy$policyId",
                verifiedValue = latestVerifiedReadback(path).ifBlank { value }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل ضبط $param",
                titleEn = "Failed: $governor/$param"
            )
        }
    }

    fun setCoreOnline(cpuId: Int, online: Boolean) {
        if (cpuId == 0) {
            showInstantToast(
                ActionToastPhase.WARNING,
                "لا يمكن إيقاف النواة CPU 0",
                "CPU 0 cannot be offlined"
            )
            return
        }
        val path = "${KernelPaths.CPU_ROOT}/cpu$cpuId/online"
        runAction(
            loadingAr = if (online) "جاري تشغيل النواة CPU $cpuId…" else "جاري إيقاف النواة CPU $cpuId…",
            loadingEn = if (online) "Enabling CPU $cpuId…" else "Offlining CPU $cpuId…",
            optimistic = {
                _cpuState.update { st ->
                    val next = LinkedHashMap(st.coreOnline)
                    next[cpuId] = online
                    st.copy(coreOnline = next)
                }
            }
        ) {
            val ok = RootShell.writeNode(path, if (online) "1" else "0", label = "CPU$cpuId online")
            scheduleCpuRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = if (online) "النواة CPU $cpuId تعمل الآن" else "تم إيقاف النواة CPU $cpuId",
                    titleEn = "CPU $cpuId ${if (online) "ON" else "OFF"}",
                    verifiedValue = latestVerifiedReadback(path).ifBlank { if (online) "1" else "0" }
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تبديل النواة CPU $cpuId",
                    titleEn = "Failed to toggle CPU $cpuId"
                )
            }
        }
    }

    fun writeKernelNode(path: String, value: String, label: String = "", onDone: (() -> Unit)? = null) {
        val cleanPath = path.trim()
        val displayName = label.ifBlank { cleanPath.substringAfterLast('/').ifBlank { cleanPath } }
        runAction(
            loadingAr = "جاري تطبيق $displayName…",
            loadingEn = "Applying $displayName…",
            detailAr = value.take(28),
            detailEn = value.take(28)
        ) {
            val ok = RootShell.writeNode(cleanPath, value, label = label)
            val verified = if (ok) latestVerifiedReadback(cleanPath).ifBlank { value } else ""
            if (onDone != null) {
                viewModelScope.launch(Dispatchers.Main.immediate) { onDone.invoke() }
            }
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل $displayName",
                    titleEn = "$displayName verified",
                    verifiedValue = verified
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تعديل $displayName",
                    titleEn = "Write failed: $displayName",
                    detailAr = cleanPath.substringAfterLast('/'),
                    detailEn = cleanPath.substringAfterLast('/')
                )
            }
        }
    }

    fun setLpmDeepSleepEnabled(enabled: Boolean) = runAction(
        loadingAr = if (enabled) "جاري تفعيل السبات العميق LPM…" else "جاري تعطيل السبات العميق LPM…",
        loadingEn = if (enabled) "Enabling LPM Deep Sleep…" else "Disabling LPM Deep Sleep…",
        optimistic = {
            _cpuState.update { it.copy(lpmDeepSleepEnabled = enabled) }
            _wakelockState.update { it.copy(powerControls = it.powerControls.copy(lpmDeepSleepEnabled = enabled)) }
            app.updateSnapshotOptimistic { it.copy(lpmDeepSleepEnabled = enabled) }
        }
    ) {
        val raw = if (enabled) "N" else "Y"
        val ok = RootShell.writeNode(KernelPaths.LPM_SLEEP_DISABLED, raw, label = "LPM sleep_disabled")
        scheduleCpuRefresh(if (ok) 90L else 0L)
        if (!ok) scheduleSnapshotRefresh(0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = if (enabled) "تم تفعيل السبات العميق C3/C4" else "تم تعطيل السبات العميق C3/C4",
                titleEn = "LPM Deep Sleep ${if (enabled) "ENABLED" else "DISABLED"}",
                verifiedValue = "sleep_disabled=${latestVerifiedReadback(KernelPaths.LPM_SLEEP_DISABLED).ifBlank { raw }}"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تعديل LPM Deep Sleep",
                titleEn = "Failed to toggle LPM Deep Sleep"
            )
        }
    }

    fun setAdrenoIdlerActive(enabled: Boolean) = runAction(
        loadingAr = if (enabled) "جاري تفعيل Adreno Idler…" else "جاري إيقاف Adreno Idler…",
        loadingEn = if (enabled) "Enabling Adreno Idler…" else "Disabling Adreno Idler…",
        optimistic = {
            _gpuState.update { it.copy(adrenoIdlerActive = enabled) }
            _wakelockState.update { it.copy(powerControls = it.powerControls.copy(adrenoIdlerActive = enabled)) }
            app.updateSnapshotOptimistic { it.copy(adrenoIdlerActive = enabled) }
        }
    ) {
        val raw = if (enabled) "Y" else "N"
        val ok = RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, raw, label = "Adreno Idler Active")
        scheduleGpuRefresh(if (ok) 90L else 0L)
        if (!ok) scheduleSnapshotRefresh(0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "Adreno Idler: ${if (enabled) "مُفعّل" else "مُعطّل"}",
                titleEn = "Adreno Idler ${if (enabled) "ON" else "OFF"}",
                verifiedValue = latestVerifiedReadback(KernelPaths.ADRENO_IDLER_ACTIVE).ifBlank { raw }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تبديل Adreno Idler",
                titleEn = "Failed to toggle Adreno Idler"
            )
        }
    }

    fun applyAdrenoIdlerPreset(
        label: String,
        active: Boolean,
        downDiff: Int,
        idleWait: Int,
        workload: Long
    ) = runAction(
        loadingAr = "جاري تطبيق وضع Adreno Idler…",
        loadingEn = "Applying Adreno Idler preset…",
        detailAr = label,
        detailEn = label,
        optimistic = {
            _gpuState.update {
                it.copy(
                    adrenoIdlerActive = active,
                    adrenoIdlerDownDiff = downDiff,
                    adrenoIdlerIdleWait = idleWait,
                    adrenoIdlerWorkload = workload
                )
            }
            app.updateSnapshotOptimistic { it.copy(adrenoIdlerActive = active) }
        }
    ) {
        val ok = repo.applyAdrenoIdlerPreset(active, downDiff, idleWait, workload)
        scheduleGpuRefresh(if (ok) 90L else 0L)
        if (!ok) scheduleSnapshotRefresh(0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تفعيل وضع Adreno Idler",
                titleEn = "Adreno Idler applied",
                verifiedValue = label
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تطبيق وضع Adreno Idler",
                titleEn = "Failed to apply Adreno Idler preset"
            )
        }
    }

    // --- Memory & ZRAM ---

    fun applyZramConfig(sizeMb: Int, algorithm: String) = runAction(
        loadingAr = "جاري إعادة تهيئة ZRAM…",
        loadingEn = "Reconfiguring ZRAM…",
        detailAr = "${sizeMb}MB ($algorithm)",
        detailEn = "${sizeMb}MB ($algorithm)",
        timeoutMs = 50_000L
    ) {
        _busy.value = true
        try {
            val ok = repo.reconfigureZram(sizeMb, algorithm)
            scheduleMemoryRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل ZRAM بنجاح",
                    titleEn = "ZRAM reconfigured",
                    verifiedValue = "${sizeMb}MB · $algorithm"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشلت إعادة تهيئة ZRAM",
                    titleEn = "ZRAM reconfiguration failed"
                )
            }
        } finally {
            _busy.value = false
        }
    }

    fun compactZram() = runAction(
        loadingAr = "جاري ضغط ذاكرة ZRAM…",
        loadingEn = "Compacting ZRAM…"
    ) {
        val ok = repo.compactZram()
        scheduleMemoryRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم ضغط ZRAM بنجاح",
                titleEn = "ZRAM compacted"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل ضغط ZRAM",
                titleEn = "ZRAM compact failed"
            )
        }
    }

    fun dropCaches() = runAction(
        loadingAr = "جاري تفريغ الكاش…",
        loadingEn = "Dropping kernel caches…"
    ) {
        val ok = repo.dropCaches(3)
        scheduleMemoryRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تفريغ ذاكرة الكاش",
                titleEn = "Kernel caches dropped",
                verifiedValue = "level 3"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تفريغ الكاش",
                titleEn = "Failed to drop caches"
            )
        }
    }

    // --- Display (Standalone KCAL & Anti-Flicker) ---

    private fun persistDisplayChange(mutate: (DisplayConfig) -> DisplayConfig): DisplayConfig {
        val live = _displayState.value
        return prefs.updateDisplayConfig { cur ->
            val base = if (cur.hasCustomSaved) cur else cur.copy(
                kcalEnabled = live.kcalEnabled,
                kcalRed = live.kcalRed,
                kcalGreen = live.kcalGreen,
                kcalBlue = live.kcalBlue,
                kcalMin = live.kcalMin,
                kcalSat = live.kcalSat,
                kcalVal = live.kcalVal,
                kcalCont = live.kcalCont,
                kcalHue = live.kcalHue,
                antiFlickerDc = live.antiFlickerDc,
                antiFlickerMode = live.antiFlickerMode,
                antiFlickerThreshold = live.antiFlickerThreshold
            )
            mutate(base).copy(
                hasCustomSaved = true,
                savedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun applyKcalPreset(r: Int, g: Int, b: Int, sat: Int, value: Int, cont: Int, hue: Int, minVal: Int = 35) {
        val cr = r.coerceIn(20, 256)
        val cg = g.coerceIn(20, 256)
        val cb = b.coerceIn(20, 256)
        val cs = sat.coerceIn(128, 383)
        val cv = value.coerceIn(128, 383)
        val cc = cont.coerceIn(128, 383)
        val ch = hue.coerceIn(0, 1536)
        val cm = minVal.coerceIn(20, 200)
        runAction(
            loadingAr = "جاري تطبيق معايرة ألوان KCAL…",
            loadingEn = "Applying KCAL calibration…",
            detailAr = "RGB $cr/$cg/$cb",
            detailEn = "RGB $cr/$cg/$cb",
            optimistic = {
                _displayState.update {
                    it.copy(
                        kcalEnabled = true,
                        kcalRed = cr,
                        kcalGreen = cg,
                        kcalBlue = cb,
                        kcalSat = cs,
                        kcalVal = cv,
                        kcalCont = cc,
                        kcalHue = ch,
                        kcalMin = cm
                    )
                }
                persistDisplayChange {
                    it.copy(
                        kcalEnabled = true,
                        kcalRed = cr,
                        kcalGreen = cg,
                        kcalBlue = cb,
                        kcalMin = cm,
                        kcalSat = cs,
                        kcalVal = cv,
                        kcalCont = cc,
                        kcalHue = ch
                    )
                }
            }
        ) {
            val root = KernelPaths.KCAL_ROOT
            val (applied, failed) = RootShell.writeBatch(
                linkedMapOf(
                    "$root/kcal_enable" to "1",
                    "$root/kcal" to "$cr $cg $cb",
                    "$root/kcal_min" to cm.toString(),
                    "$root/kcal_sat" to cs.toString(),
                    "$root/kcal_val" to cv.toString(),
                    "$root/kcal_cont" to cc.toString(),
                    "$root/kcal_hue" to ch.toString()
                )
            )
            scheduleDisplayRefresh(if (applied > 0) 90L else 0L)
            when {
                applied > 0 && failed == 0 -> ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تطبيق وحفظ ألوان KCAL",
                    titleEn = "KCAL calibration verified",
                    detailAr = "$applied قيم",
                    detailEn = "$applied knobs",
                    verifiedValue = "$cr $cg $cb"
                )
                applied > 0 -> ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم تطبيق KCAL جزئياً ($applied/${applied + failed})",
                    titleEn = "KCAL partially applied ($applied/${applied + failed})",
                    verifiedValue = "$cr $cg $cb"
                )
                else -> ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تطبيق معايرة KCAL",
                    titleEn = "KCAL write failed",
                    detailAr = "تم الحفظ محلياً",
                    detailEn = "Saved locally"
                )
            }
        }
    }

    fun setKcalEnabled(enabled: Boolean) = runAction(
        loadingAr = if (enabled) "جاري تفعيل KCAL…" else "جاري تعطيل KCAL…",
        loadingEn = if (enabled) "Enabling KCAL…" else "Disabling KCAL…",
        optimistic = {
            _displayState.update { it.copy(kcalEnabled = enabled) }
            persistDisplayChange { it.copy(kcalEnabled = enabled) }
        }
    ) {
        val path = "${KernelPaths.KCAL_ROOT}/kcal_enable"
        val ok = RootShell.writeNode(path, if (enabled) "1" else "0", "KCAL Enable")
        scheduleDisplayRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "معايرة KCAL: ${if (enabled) "مُفعّلة" else "مُعطّلة"}",
                titleEn = "KCAL ${if (enabled) "ON" else "OFF"}",
                verifiedValue = latestVerifiedReadback(path).ifBlank { if (enabled) "1" else "0" }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تبديل KCAL",
                titleEn = "Failed to toggle KCAL"
            )
        }
    }

    fun setAntiFlickerDc(enabled: Boolean) = runAction(
        loadingAr = if (enabled) "جاري تفعيل DC Dimming…" else "جاري تعطيل DC Dimming…",
        loadingEn = if (enabled) "Enabling DC Dimming…" else "Disabling DC Dimming…",
        optimistic = {
            val dc = if (enabled) 1 else 0
            _displayState.update { it.copy(antiFlickerDc = dc) }
            persistDisplayChange { it.copy(antiFlickerDc = dc) }
        }
    ) {
        val dc = if (enabled) 1 else 0
        val path = "${KernelPaths.ANTI_FLICKER_ROOT}/dc"
        val ok = RootShell.writeNode(path, dc.toString(), "Anti-Flicker DC")
        scheduleDisplayRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "DC Dimming: ${if (enabled) "مُفعّل" else "مُعطّل"}",
                titleEn = "DC Dimming ${if (enabled) "ON" else "OFF"}",
                verifiedValue = latestVerifiedReadback(path).ifBlank { dc.toString() }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تحديث DC Dimming",
                titleEn = "Failed to update DC Dimming"
            )
        }
    }

    fun setAntiFlickerMode(mode: Int) = runAction(
        loadingAr = "جاري ضبط وضع Anti-Flicker…",
        loadingEn = "Setting Anti-Flicker mode…",
        optimistic = {
            _displayState.update { it.copy(antiFlickerMode = mode) }
            persistDisplayChange { it.copy(antiFlickerMode = mode) }
        }
    ) {
        val path = "${KernelPaths.ANTI_FLICKER_ROOT}/mode"
        val ok = RootShell.writeNode(path, mode.toString(), "Anti-Flicker Mode")
        scheduleDisplayRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم ضبط وضع Anti-Flicker",
                titleEn = "Anti-Flicker mode verified",
                verifiedValue = latestVerifiedReadback(path).ifBlank { mode.toString() }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل ضبط وضع Anti-Flicker",
                titleEn = "Failed to set Anti-Flicker Mode"
            )
        }
    }

    fun setAntiFlickerThreshold(threshold: Int) = runAction(
        loadingAr = "جاري ضبط حد Anti-Flicker…",
        loadingEn = "Setting Anti-Flicker threshold…",
        optimistic = {
            _displayState.update { it.copy(antiFlickerThreshold = threshold) }
            persistDisplayChange { it.copy(antiFlickerThreshold = threshold) }
        }
    ) {
        val path = "${KernelPaths.ANTI_FLICKER_ROOT}/threshold"
        val ok = RootShell.writeNode(path, threshold.toString(), "Anti-Flicker Threshold")
        scheduleDisplayRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم ضبط حد Anti-Flicker",
                titleEn = "Anti-Flicker threshold verified",
                verifiedValue = latestVerifiedReadback(path).ifBlank { threshold.toString() }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل ضبط حد Anti-Flicker",
                titleEn = "Failed to set threshold"
            )
        }
    }

    fun setDisplayApplyOnBoot(enabled: Boolean) {
        if (enabled && !prefs.displayConfig.value.hasCustomSaved) {
            persistDisplayChange { it.copy(applyOnBoot = true) }
        } else {
            prefs.updateDisplayConfig { it.copy(applyOnBoot = enabled) }
        }
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تطبيق الشاشة عند الإقلاع: ${if (enabled) "مُفعّل" else "مُعطّل"}",
            titleEn = "Display Apply-on-Boot ${if (enabled) "ON" else "OFF"}"
        )
    }

    fun saveAndApplyDisplayNow() = runAction(
        loadingAr = "جاري حفظ وتطبيق إعدادات الشاشة…",
        loadingEn = "Applying display settings…"
    ) {
        val saved = persistDisplayChange { it }
        val (applied, failed) = repo.applyDisplayConfig(saved)
        scheduleDisplayRefresh(if (applied > 0) 90L else 0L)
        when {
            applied > 0 && failed == 0 -> ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم حفظ وتطبيق إعدادات الشاشة",
                titleEn = "Display settings verified",
                verifiedValue = "$applied knobs"
            )
            applied > 0 -> ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تم التطبيق جزئياً ($applied/${applied + failed})",
                titleEn = "Applied partially ($applied/${applied + failed})"
            )
            else -> ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تم الحفظ محلياً",
                titleEn = "Display settings saved locally",
                detailAr = "لا توجد عقد شاشة قابلة للكتابة",
                detailEn = "No writable display nodes"
            )
        }
    }

    // --- Vibration & AW8624 Linear Haptics (Standalone, Verified & Persistent!) ---

    private suspend fun reconcileSavedVibrationIfNeeded() {
        val saved = prefs.vibrationConfig.value
        val prev = _vibrationState.value
        val live = repo.loadVibrationState()
        _vibrationState.value = live.copy(
            measuredF0Hz = prev.measuredF0Hz,
            measuredLraOhm = prev.measuredLraOhm,
            measuredVbatMv = prev.measuredVbatMv
        )
        if (saved.hasCustomSaved && saved.autoReapplyOnDrift && live.supported) {
            val drifted = (live.hasUlevel && live.ulevel != KernelParsers.clampUlevel(saved.ulevel)) ||
                (live.hasGain && live.gain != KernelParsers.clampGain(saved.gain)) ||
                (live.hasRamVbatComp && live.ramVbatComp != saved.ramVbatComp) ||
                (live.hasContNumBrk && live.contNumBrk != KernelParsers.clampBrakeCycles(saved.contNumBrk))
            if (drifted) {
                repo.applyVibrationConfig(saved, knownPath = live.path, includeSystem = false, recordAudit = true)
                val updated = repo.loadVibrationState()
                _vibrationState.value = updated.copy(
                    measuredF0Hz = prev.measuredF0Hz,
                    measuredLraOhm = prev.measuredLraOhm,
                    measuredVbatMv = prev.measuredVbatMv
                )
            }
        }
    }

    private fun persistVibrationChange(
        presetId: String = "custom",
        mutate: (VibrationConfig) -> VibrationConfig
    ): VibrationConfig {
        val live = _vibrationState.value
        return prefs.updateVibrationConfig { cur ->
            val base = if (cur.hasCustomSaved) cur else cur.copy(
                ulevel = live.ulevel,
                gain = live.gain,
                ramVbatComp = live.ramVbatComp,
                contDrvLvl = live.contDrvLvl,
                contDrvLvlOv = live.contDrvLvlOv,
                contNumBrk = live.contNumBrk,
                motorProtectEnabled = live.motorProtectEnabled,
                waveformIndex = live.waveformIndex,
                activateMode = live.activateMode,
                system = live.system
            )
            mutate(base).copy(
                hasCustomSaved = true,
                savedAtMs = System.currentTimeMillis(),
                activePresetId = presetId
            )
        }
    }

    private suspend fun ensureHapticPath(): String {
        val cached = _vibrationState.value.path
        if (cached.isNotBlank()) return cached
        val resolved = repo.resolveHapticPath()
        if (resolved.isNotBlank()) {
            _vibrationState.update { it.copy(supported = true, path = resolved) }
        }
        return resolved
    }

    fun setVibrationUlevel(rawUlevel: Int) {
        val clamped = KernelParsers.clampUlevel(rawUlevel)
        val pct = KernelParsers.ulevelToPercent(clamped)
        runAction(
            loadingAr = "جاري ضبط قوة الاهتزاز الرئيسية…",
            loadingEn = "Setting master haptic strength…",
            detailAr = "$pct% ($clamped/128)",
            detailEn = "$pct% ($clamped/128)",
            optimistic = {
                _vibrationState.update { it.copy(ulevel = clamped) }
                persistVibrationChange { it.copy(ulevel = clamped) }
            }
        ) {
            val path = ensureHapticPath()
            val ok = if (path.isNotBlank()) {
                RootShell.writeNode("$path/ulevel", clamped.toString(), "AW8624 ulevel ($pct%)")
            } else false
            scheduleVibrationRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تثبيت قوة الاهتزاز",
                    titleEn = "Master strength verified",
                    verifiedValue = "$pct% (${latestVerifiedReadback("$path/ulevel").ifBlank { "$clamped" }})"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً ($pct%)",
                    titleEn = "Saved locally ($pct%)",
                    detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                    detailEn = "Kernel node write failed"
                )
            }
        }
    }

    fun setVibrationGain(rawGain: Int) {
        val clamped = KernelParsers.clampGain(rawGain)
        val pct = KernelParsers.gainToPercent(clamped)
        runAction(
            loadingAr = "جاري ضبط الكسب المستمر Gain…",
            loadingEn = "Setting continuous gain…",
            detailAr = "$pct% ($clamped/255)",
            detailEn = "$pct% ($clamped/255)",
            optimistic = {
                _vibrationState.update { it.copy(gain = clamped) }
                persistVibrationChange { it.copy(gain = clamped) }
            }
        ) {
            val path = ensureHapticPath()
            val ok = if (path.isNotBlank()) {
                val gOk = RootShell.writeNode("$path/gain", clamped.toString(), "AW8624 gain ($pct%)")
                if (gOk && _vibrationState.value.hasUlevel) {
                    RootShell.writeNode("$path/ulevel", prefs.vibrationConfig.value.ulevel.toString(), "AW8624 ulevel sync", recordAudit = false)
                }
                gOk
            } else false
            scheduleVibrationRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تثبيت Gain للاهتزاز",
                    titleEn = "Continuous gain verified",
                    verifiedValue = "$pct% ($clamped/255)"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً ($pct%)",
                    titleEn = "Saved locally ($pct%)",
                    detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                    detailEn = "Kernel node write failed"
                )
            }
        }
    }

    fun setVibrationVbatComp(enabled: Boolean) = runAction(
        loadingAr = "جاري ضبط تعويض VBAT…",
        loadingEn = "Updating VBAT compensation…",
        optimistic = {
            _vibrationState.update { it.copy(ramVbatComp = enabled) }
            persistVibrationChange { it.copy(ramVbatComp = enabled) }
        }
    ) {
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/ram_vbat_comp", if (enabled) "1" else "0", "AW8624 ram_vbat_comp")
        } else false
        scheduleVibrationRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تعويض VBAT: ${if (enabled) "مُفعّل" else "مُعطّل"}",
                titleEn = "VBAT compensation ${if (enabled) "ON" else "OFF"}",
                verifiedValue = if (enabled) "1" else "0"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تم الحفظ محلياً",
                titleEn = "Saved locally",
                detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                detailEn = "Kernel write failed"
            )
        }
    }

    fun setVibrationMotorProtect(enabled: Boolean) = runAction(
        loadingAr = "جاري ضبط حماية المحرك…",
        loadingEn = "Updating motor protection…",
        optimistic = {
            _vibrationState.update { it.copy(motorProtectEnabled = enabled) }
            persistVibrationChange { it.copy(motorProtectEnabled = enabled) }
        }
    ) {
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/prctmode", if (enabled) "1 0" else "0 0", "AW8624 motor protect")
        } else false
        scheduleVibrationRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "حماية المحرك: ${if (enabled) "مُفعّلة" else "مُعطّلة"}",
                titleEn = "Motor protection ${if (enabled) "ON" else "OFF"}",
                verifiedValue = latestVerifiedReadback("$path/prctmode").ifBlank { if (enabled) "1" else "0" }
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تم الحفظ محلياً",
                titleEn = "Saved locally",
                detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                detailEn = "Kernel write failed"
            )
        }
    }

    fun setVibrationBrakeCycles(cycles: Int) {
        val clamped = KernelParsers.clampBrakeCycles(cycles)
        runAction(
            loadingAr = "جاري ضبط دورات الفرملة…",
            loadingEn = "Setting auto-brake cycles…",
            optimistic = {
                _vibrationState.update { it.copy(contNumBrk = clamped) }
                persistVibrationChange { it.copy(contNumBrk = clamped) }
            }
        ) {
            val path = ensureHapticPath()
            val ok = if (path.isNotBlank()) {
                RootShell.writeNode("$path/cont_num_brk", clamped.toString(), "AW8624 brake cycles")
            } else false
            scheduleVibrationRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم ضبط دورات الفرملة",
                    titleEn = "Auto-brake cycles verified",
                    verifiedValue = "$clamped"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                    detailEn = "Kernel write failed"
                )
            }
        }
    }

    fun setVibrationContDrv(drvLvl: Int, drvLvlOv: Int) {
        val lvl = KernelParsers.clampContDrv(drvLvl)
        val ov = KernelParsers.clampContDrv(drvLvlOv)
        runAction(
            loadingAr = "جاري ضبط مستوى القيادة Drive…",
            loadingEn = "Setting cont_drv levels…",
            detailAr = "$lvl / OD $ov",
            detailEn = "$lvl / OD $ov",
            optimistic = {
                _vibrationState.update { it.copy(contDrvLvl = lvl, contDrvLvlOv = ov) }
                persistVibrationChange { it.copy(contDrvLvl = lvl, contDrvLvlOv = ov) }
            }
        ) {
            val path = ensureHapticPath()
            val ok = if (path.isNotBlank()) {
                RootShell.writeNode("$path/cont_drv", "$lvl $ov", "AW8624 cont_drv")
            } else false
            scheduleVibrationRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم ضبط مستوى القيادة",
                    titleEn = "Drive levels verified",
                    verifiedValue = "$lvl / OD $ov"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                    detailEn = "Kernel write failed"
                )
            }
        }
    }

    fun setVibrationWaveformIndex(index: Int) {
        val clamped = index.coerceIn(1, 10)
        runAction(
            loadingAr = "جاري ضبط موجة الاهتزاز #$clamped…",
            loadingEn = "Setting waveform slot #$clamped…",
            optimistic = {
                _vibrationState.update { it.copy(waveformIndex = clamped) }
                persistVibrationChange { it.copy(waveformIndex = clamped) }
            }
        ) {
            val path = ensureHapticPath()
            val ok = if (path.isNotBlank()) {
                RootShell.writeNode("$path/index", clamped.toString(), "AW8624 waveform index")
            } else false
            scheduleVibrationRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل الموجة #$clamped",
                    titleEn = "Waveform slot #$clamped verified",
                    verifiedValue = "#$clamped"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                    detailEn = "Kernel write failed"
                )
            }
        }
    }

    fun setVibrationActivateMode(mode: Int) {
        val clamped = mode.coerceIn(0, 3)
        runAction(
            loadingAr = "جاري ضبط وضع التشغيل…",
            loadingEn = "Setting activate mode…",
            optimistic = {
                _vibrationState.update { it.copy(activateMode = clamped) }
                persistVibrationChange { it.copy(activateMode = clamped) }
            }
        ) {
            val path = ensureHapticPath()
            val ok = if (path.isNotBlank()) {
                RootShell.writeNode("$path/activate_mode", clamped.toString(), "AW8624 activate_mode")
            } else false
            scheduleVibrationRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم ضبط وضع التشغيل",
                    titleEn = "Activate mode verified",
                    verifiedValue = "$clamped"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "تعذّرت الكتابة لعقدة الكيرنل",
                    detailEn = "Kernel write failed"
                )
            }
        }
    }

    fun setSystemVibrationToggle(key: String, enabled: Boolean) {
        val v = if (enabled) 1 else 0
        fun updateSys(s: SystemVibrationState): SystemVibrationState = when (key) {
            "vibrate_on" -> s.copy(vibrateOn = enabled)
            "haptic_feedback_enabled" -> s.copy(hapticFeedbackEnabled = enabled)
            "keyboard_vibration_enabled" -> s.copy(keyboardVibrationEnabled = enabled)
            else -> s
        }
        val shortLabel = key.replace('_', ' ')
        runAction(
            loadingAr = "جاري تحديث إعداد اهتزاز النظام…",
            loadingEn = "Updating $shortLabel…",
            optimistic = {
                _vibrationState.update { it.copy(system = updateSys(it.system)) }
                persistVibrationChange { it.copy(system = updateSys(it.system)) }
            }
        ) {
            val ok = repo.setSystemVibrationSetting(key, v)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم التحديث: ${if (enabled) "مُفعّل" else "مُعطّل"}",
                    titleEn = "$shortLabel ${if (enabled) "ON" else "OFF"}",
                    verifiedValue = key
                )
            } else {
                scheduleVibrationRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تحديث $key",
                    titleEn = "Failed to update $key"
                )
            }
        }
    }

    fun setSystemVibrationIntensity(key: String, level: Int) {
        val clamped = KernelParsers.clampIntensity(level)
        fun updateSys(s: SystemVibrationState): SystemVibrationState = when (key) {
            "ring_vibration_intensity" -> s.copy(ringIntensity = clamped)
            "notification_vibration_intensity" -> s.copy(notificationIntensity = clamped)
            "haptic_feedback_intensity" -> s.copy(hapticIntensity = clamped)
            "alarm_vibration_intensity" -> s.copy(alarmIntensity = clamped)
            "media_vibration_intensity" -> s.copy(mediaIntensity = clamped)
            "keyboard_vibration_intensity" -> s.copy(keyboardIntensity = clamped)
            else -> s
        }
        runAction(
            loadingAr = "جاري ضبط شدة اهتزاز النظام…",
            loadingEn = "Setting system vibration intensity…",
            optimistic = {
                _vibrationState.update { it.copy(system = updateSys(it.system)) }
                persistVibrationChange { it.copy(system = updateSys(it.system)) }
            }
        ) {
            val ok = repo.setSystemVibrationSetting(key, clamped)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم حفظ شدة الاهتزاز",
                    titleEn = "System intensity verified",
                    verifiedValue = "$clamped/3"
                )
            } else {
                scheduleVibrationRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل حفظ شدة الاهتزاز",
                    titleEn = "Failed to save system intensity"
                )
            }
        }
    }

    fun updateVibrationPersistenceFlags(applyOnBoot: Boolean? = null, autoReapplyOnDrift: Boolean? = null) {
        val cur = prefs.vibrationConfig.value
        if (!cur.hasCustomSaved && (applyOnBoot == true || autoReapplyOnDrift == true)) {
            persistVibrationChange(presetId = cur.activePresetId) {
                it.copy(
                    applyOnBoot = applyOnBoot ?: it.applyOnBoot,
                    autoReapplyOnDrift = autoReapplyOnDrift ?: it.autoReapplyOnDrift
                )
            }
        } else {
            prefs.updateVibrationConfig {
                it.copy(
                    applyOnBoot = applyOnBoot ?: it.applyOnBoot,
                    autoReapplyOnDrift = autoReapplyOnDrift ?: it.autoReapplyOnDrift
                )
            }
        }
        when {
            applyOnBoot != null -> showInstantToast(
                ActionToastPhase.SUCCESS,
                titleAr = "تطبيق الاهتزاز عند الإقلاع: ${if (applyOnBoot) "مُفعّل" else "مُعطّل"}",
                titleEn = "Haptics Apply-on-Boot ${if (applyOnBoot) "ON" else "OFF"}"
            )
            autoReapplyOnDrift != null -> showInstantToast(
                ActionToastPhase.SUCCESS,
                titleAr = "حماية انحراف الاهتزاز: ${if (autoReapplyOnDrift) "مُفعّلة" else "مُعطّلة"}",
                titleEn = "Haptics drift guard ${if (autoReapplyOnDrift) "ON" else "OFF"}"
            )
        }
    }

    fun applyVibrationPreset(preset: VibrationPreset) {
        val saved = persistVibrationChange(presetId = preset.id) {
            it.copy(
                ulevel = KernelParsers.clampUlevel(preset.ulevel),
                gain = KernelParsers.clampGain(preset.gain),
                ramVbatComp = preset.ramVbatComp,
                contDrvLvl = KernelParsers.clampContDrv(preset.contDrvLvl),
                contDrvLvlOv = KernelParsers.clampContDrv(preset.contDrvLvlOv),
                contNumBrk = KernelParsers.clampBrakeCycles(preset.contNumBrk),
                motorProtectEnabled = preset.motorProtectEnabled,
                waveformIndex = preset.waveformIndex.coerceIn(1, 10),
                activateMode = preset.activateMode.coerceIn(0, 3),
                system = preset.system
            )
        }
        runAction(
            loadingAr = "جاري تطبيق وضع ${preset.nameAr}…",
            loadingEn = "Applying ${preset.nameEn}…",
            optimistic = {
                _vibrationState.update { st ->
                    st.copy(
                        ulevel = saved.ulevel,
                        gain = saved.gain,
                        ramVbatComp = saved.ramVbatComp,
                        contDrvLvl = saved.contDrvLvl,
                        contDrvLvlOv = saved.contDrvLvlOv,
                        contNumBrk = saved.contNumBrk,
                        motorProtectEnabled = saved.motorProtectEnabled,
                        waveformIndex = saved.waveformIndex,
                        activateMode = saved.activateMode,
                        system = saved.system
                    )
                }
            }
        ) {
            _busy.value = true
            try {
                val res = repo.applyVibrationConfig(saved, knownPath = _vibrationState.value.path, includeSystem = true)
                scheduleVibrationRefresh(if (res.ok) 90L else 0L)
                testAndroidHapticEffect(AndroidHapticTestKind.CLICK, silentToast = true)
                if (res.ok) {
                    ActionOutcome(
                        phase = ActionToastPhase.SUCCESS,
                        titleAr = "تم تفعيل وضع ${preset.nameAr}",
                        titleEn = "${preset.nameEn} verified",
                        verifiedValue = "${res.hwApplied} hw nodes"
                    )
                } else {
                    ActionOutcome(
                        phase = ActionToastPhase.WARNING,
                        titleAr = "تم حفظ ${preset.nameAr} محلياً",
                        titleEn = "${preset.nameEn} saved locally",
                        detailAr = "تحقق من صلاحية الروت لكتابة عقد الكيرنل",
                        detailEn = "Check root grant for kernel writes"
                    )
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun saveAndApplyVibrationNow() = runAction(
        loadingAr = "جاري حفظ وتطبيق إعدادات الاهتزاز…",
        loadingEn = "Applying vibration config…"
    ) {
        _busy.value = true
        try {
            val saved = persistVibrationChange(presetId = prefs.vibrationConfig.value.activePresetId) { it }
            val res = repo.applyVibrationConfig(saved, knownPath = _vibrationState.value.path, includeSystem = true)
            scheduleVibrationRefresh(if (res.ok) 90L else 0L)
            if (res.ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم حفظ وتفعيل إعدادات الاهتزاز",
                    titleEn = "Vibration config verified",
                    verifiedValue = "${res.hwApplied} hw nodes"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Config saved locally",
                    detailAr = "فشلت الكتابة للكيرنل — تحقق من الروت",
                    detailEn = "Kernel write failed — check root"
                )
            }
        } finally {
            _busy.value = false
        }
    }

    fun resetVibrationToStock() {
        applyVibrationPreset(VibrationPreset.BUILT_IN.first())
    }

    fun saveCurrentVibrationAsPreset(name: String) {
        val clean = name.trim().ifBlank { return }
        val cfg = persistVibrationChange(presetId = "custom_${System.currentTimeMillis()}") { it }
        val preset = VibrationPreset(
            id = cfg.activePresetId,
            nameAr = clean,
            nameEn = clean,
            descAr = "مخصص · قوة ${KernelParsers.ulevelToPercent(cfg.ulevel)}% · Gain ${cfg.gain} · فرملة ${cfg.contNumBrk}",
            descEn = "Custom · Strength ${KernelParsers.ulevelToPercent(cfg.ulevel)}% · Gain ${cfg.gain} · Brake ${cfg.contNumBrk}",
            isBuiltIn = false,
            ulevel = cfg.ulevel,
            gain = cfg.gain,
            ramVbatComp = cfg.ramVbatComp,
            contDrvLvl = cfg.contDrvLvl,
            contDrvLvlOv = cfg.contDrvLvlOv,
            contNumBrk = cfg.contNumBrk,
            motorProtectEnabled = cfg.motorProtectEnabled,
            waveformIndex = cfg.waveformIndex,
            activateMode = cfg.activateMode,
            system = cfg.system
        )
        prefs.saveCustomVibrationPreset(preset)
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم حفظ الوضع المخصص",
            titleEn = "Saved custom preset",
            verifiedValue = clean
        )
    }

    fun deleteCustomVibrationPreset(id: String) {
        prefs.deleteCustomVibrationPreset(id)
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم حذف الوضع المخصص",
            titleEn = "Preset deleted"
        )
    }

    fun testHardwareHapticPulse(durationMs: Int) = runAction(
        loadingAr = "جاري إرسال نبضة AW8624…",
        loadingEn = "Triggering AW8624 pulse…",
        detailAr = "${durationMs}ms",
        detailEn = "${durationMs}ms"
    ) {
        val path = ensureHapticPath()
        val ok = repo.triggerHardwareHapticTest(path, durationMs)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم إرسال نبضة AW8624",
                titleEn = "AW8624 pulse sent",
                verifiedValue = "${durationMs}ms"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "عقدة الاهتزاز غير متاحة",
                titleEn = "Hardware haptic node unavailable"
            )
        }
    }

    @Suppress("DEPRECATION")
    fun testAndroidHapticEffect(kind: AndroidHapticTestKind, silentToast: Boolean = false) {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib == null || !vib.hasVibrator()) {
            if (!silentToast) showInstantToast(
                ActionToastPhase.ERROR,
                "خدمة الاهتزاز غير متاحة",
                "Android Vibrator service unavailable"
            )
            return
        }
        val effect = when (kind) {
            AndroidHapticTestKind.TICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            AndroidHapticTestKind.CLICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            AndroidHapticTestKind.DOUBLE_CLICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
            AndroidHapticTestKind.HEAVY_CLICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            AndroidHapticTestKind.ALERT_PATTERN -> VibrationEffect.createWaveform(longArrayOf(0L, 45L, 70L, 45L, 70L, 95L), -1)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                vib.vibrate(effect)
            }
        }
        if (!silentToast) {
            val label = kind.name.lowercase().replace('_', ' ')
            showInstantToast(
                ActionToastPhase.SUCCESS,
                titleAr = "تم اختبار التأثير",
                titleEn = "Haptic effect tested",
                verifiedValue = label
            )
        }
    }

    fun runVibrationDiagnostic(type: VibrationDiagType) = runAction(
        loadingAr = "جاري تشغيل فحص AW8624…",
        loadingEn = "Running AW8624 diagnostic…",
        detailAr = type.name.replace('_', ' '),
        detailEn = type.name.replace('_', ' ')
    ) {
        _busy.value = true
        try {
            val path = ensureHapticPath()
            val res = repo.runVibrationDiagnostic(
                hapticPath = path,
                type = type,
                restoreConfig = prefs.vibrationConfig.value
            )
            _vibrationState.update { st ->
                st.copy(
                    measuredF0Hz = res.measuredF0Hz ?: st.measuredF0Hz,
                    measuredLraOhm = res.measuredLraOhm ?: st.measuredLraOhm,
                    measuredVbatMv = res.measuredVbatMv ?: st.measuredVbatMv
                )
            }
            scheduleVibrationRefresh(90L)
            if (!res.success) {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل فحص AW8624",
                    titleEn = "Diagnostic failed",
                    detailAr = res.rawOutput.ifBlank { "تحقق من الروت" },
                    detailEn = res.rawOutput.ifBlank { "check root" }
                )
            } else {
                val (ar, en, valStr) = when {
                    type == VibrationDiagType.MEASURE_F0 && res.measuredF0Hz != null ->
                        Triple("تم قياس تردد الرنين F0", "Resonant F0 measured", "${String.format(java.util.Locale.US, "%.1f", res.measuredF0Hz)} Hz")
                    type == VibrationDiagType.CALIBRATE_F0 ->
                        Triple("اكتملت معايرة F0", "F0 calibration complete", res.rawOutput.ifBlank { "OK" })
                    type == VibrationDiagType.MEASURE_LRA && res.measuredLraOhm != null ->
                        Triple("تم قياس مقاومة ملف LRA", "LRA coil measured", "${String.format(java.util.Locale.US, "%.2f", res.measuredLraOhm)} Ω")
                    type == VibrationDiagType.MEASURE_VBAT && res.measuredVbatMv != null ->
                        Triple("تم قياس جهد VBAT", "Chip VBAT measured", "${res.measuredVbatMv} mV")
                    else ->
                        Triple("اكتمل الفحص بنجاح", "Diagnostic complete", res.rawOutput.take(24))
                }
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = ar,
                    titleEn = en,
                    verifiedValue = valStr
                )
            }
        } finally {
            _busy.value = false
        }
    }

    // --- Storage / Battery / FastChargePro (0ms optimistic UI + verified ActionToast) ---

    fun runFstrim() = runAction(
        loadingAr = "جاري تشغيل FSTRIM للتخزين…",
        loadingEn = "Running FSTRIM…",
        timeoutMs = 50_000L
    ) {
        _busy.value = true
        try {
            val out = repo.runFstrim()
            val first = out.lines().firstOrNull { it.isNotBlank() }.orEmpty()
            val phase = if (first.isBlank()) ActionToastPhase.SUCCESS else ActionToastClassifier.classifyLegacyMessage(first)
            ActionOutcome(
                phase = phase,
                titleAr = if (phase == ActionToastPhase.ERROR) "فشل تشغيل FSTRIM" else "اكتمل FSTRIM بنجاح",
                titleEn = if (phase == ActionToastPhase.ERROR) "FSTRIM failed" else "FSTRIM complete",
                detailAr = first.take(48),
                detailEn = first.take(48)
            )
        } finally {
            _busy.value = false
        }
    }

    fun toggleChargeBypass(suspend: Boolean) {
        val prev = snapshot.value.chargingSuspended
        runAction(
            loadingAr = if (suspend) "جاري تفعيل Bypass الشحن…" else "جاري استئناف الشحن…",
            loadingEn = if (suspend) "Enabling Charge Bypass…" else "Resuming charging…",
            optimistic = {
                app.updateSnapshotOptimistic { it.copy(chargingSuspended = suspend) }
            }
        ) {
            val ok = repo.setChargeBypass(suspend)
            if (ok) {
                aiRuntime.notifyExternalChargeBypassChanged(suspend)
                scheduleSnapshotRefresh(90L)
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = if (suspend) "تم تفعيل Charge Bypass" else "تم استئناف الشحن",
                    titleEn = if (suspend) "Charge Bypass ON" else "Charging Resumed",
                    detailAr = if (suspend) "USBIN يغذّي الجهاز مباشرة" else "البطارية تستقبل الشحن",
                    detailEn = if (suspend) "USBIN powering device" else "Battery charging active",
                    verifiedValue = if (suspend) "BYPASS" else "CHARGING"
                )
            } else {
                app.updateSnapshotOptimistic { it.copy(chargingSuspended = prev) }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تبديل Charge Bypass",
                    titleEn = "Charge bypass failed",
                    detailAr = "تحقق من صلاحية الروت في KazeSU",
                    detailEn = "Check root grant in KazeSU"
                )
            }
        }
    }

    fun setMaxChargeCurrent(ma: Int) {
        val prevMa = snapshot.value.maxChargeCurrentMa
        val prevFcc = snapshot.value.chargingTruth.customFccMa
        runAction(
            loadingAr = if (ma == 0) "جاري ضبط تيار الشحن: تلقائي…" else "جاري ضبط حد الشحن ${ma}mA…",
            loadingEn = if (ma == 0) "Setting charge current: Auto…" else "Setting charge limit ${ma}mA…",
            optimistic = {
                app.updateSnapshotOptimistic {
                    it.copy(
                        maxChargeCurrentMa = ma,
                        chargingTruth = it.chargingTruth.copy(customFccMa = if (ma >= 1000 || ma == 0) ma else it.chargingTruth.customFccMa)
                    )
                }
            }
        ) {
            val ok = repo.setMaxChargeCurrentMa(ma)
            if (ok) {
                scheduleSnapshotRefresh(90L)
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تثبيت حد تيار الشحن",
                    titleEn = "Charge current verified",
                    verifiedValue = if (ma == 0) "Auto" else "${ma} mA"
                )
            } else {
                app.updateSnapshotOptimistic {
                    it.copy(
                        maxChargeCurrentMa = prevMa,
                        chargingTruth = it.chargingTruth.copy(customFccMa = prevFcc)
                    )
                }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تعديل حد تيار الشحن",
                    titleEn = "Charge current limit failed"
                )
            }
        }
    }

    fun setFastChargeMode(mode: Int) {
        val clamped = mode.coerceIn(0, 2)
        val prevMode = snapshot.value.chargingTruth.mode
        val modeLabelEn = when (clamped) {
            2 -> "Turbo Max"
            1 -> "Fast Charge"
            else -> "Stock"
        }
        val modeLabelAr = when (clamped) {
            2 -> "تيربو أقصى"
            1 -> "شحن سريع"
            else -> "الوضع الأصلي"
        }
        runAction(
            loadingAr = "جاري تفعيل وضع الشحن: $modeLabelAr…",
            loadingEn = "Setting Fast Charge: $modeLabelEn…",
            optimistic = {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(mode = clamped))
                }
            }
        ) {
            val ok = repo.setFastChargeMode(clamped)
            if (ok) {
                prefs.updateFastChargeConfig { it.copy(mode = clamped, hasCustomSaved = true) }
                scheduleSnapshotRefresh(90L)
                val (dAr, dEn) = when (clamped) {
                    2 -> "حماية الحرارة الحرجة نشطة" to "Critical thermal guards active"
                    1 -> "فتح سرعة كل الشواحن" to "All chargers unlocked"
                    else -> "استعادة حدود الشحن القياسية" to "Stock charging curve restored"
                }
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل: $modeLabelAr",
                    titleEn = "$modeLabelEn verified",
                    detailAr = dAr,
                    detailEn = dEn,
                    verifiedValue = "mode=${latestVerifiedReadback(KernelPaths.OBSIDIAN_CHG_MODE).ifBlank { "$clamped" }}"
                )
            } else {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(mode = prevMode))
                }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "واجهة FastChargePro غير موجودة",
                    titleEn = "Fast-Charge kernel node not found",
                    detailAr = "فلّش أحدث كيرنل Obsidian",
                    detailEn = "Flash updated Obsidian kernel"
                )
            }
        }
    }

    fun setTrueChargeEnabled(enabled: Boolean) {
        val prev = snapshot.value.chargingTruth.trueChargeEnabled
        runAction(
            loadingAr = if (enabled) "جاري تفعيل True-Charge 100%…" else "جاري إيقاف True-Charge…",
            loadingEn = if (enabled) "Enabling True-Charge 100%…" else "Disabling True-Charge…",
            optimistic = {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(trueChargeEnabled = enabled))
                }
            }
        ) {
            val ok = repo.setTrueChargeEnabled(enabled)
            if (ok) {
                prefs.updateFastChargeConfig { it.copy(trueChargeEnabled = enabled, hasCustomSaved = true) }
                scheduleSnapshotRefresh(90L)
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = if (enabled) "تم تفعيل True-Charge 100%" else "تم إيقاف True-Charge",
                    titleEn = if (enabled) "True-Charge 100% ON" else "True-Charge OFF",
                    detailAr = if (enabled) "تشبّع CV حقيقي حتى 100%" else "فصل FFC القياسي",
                    detailEn = if (enabled) "Real CV saturation" else "Stock FFC cutoff",
                    verifiedValue = latestVerifiedReadback(KernelPaths.OBSIDIAN_CHG_TRUE_CHARGE).ifBlank { if (enabled) "1" else "0" }
                )
            } else {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(trueChargeEnabled = prev))
                }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تبديل True-Charge",
                    titleEn = "True-Charge toggle failed",
                    detailAr = "تحقق من الكيرنل والروت",
                    detailEn = "Check kernel / root"
                )
            }
        }
    }

    fun setUsbFastCharge(enabled: Boolean) {
        val prev = snapshot.value.chargingTruth.usbFastCharge
        runAction(
            loadingAr = if (enabled) "جاري تفعيل شحن USB السريع…" else "جاري إيقاف شحن USB السريع…",
            loadingEn = if (enabled) "Enabling USB Fast Charge…" else "Disabling USB Fast Charge…",
            optimistic = {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(usbFastCharge = enabled))
                }
            }
        ) {
            val ok = repo.setUsbFastCharge(enabled)
            if (ok) {
                prefs.updateFastChargeConfig { it.copy(usbFastCharge = enabled, hasCustomSaved = true) }
                scheduleSnapshotRefresh(90L)
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = if (enabled) "شحن USB/PC السريع مُفعّل" else "شحن USB/PC السريع مُعطّل",
                    titleEn = if (enabled) "USB/PC Fast Charge ON" else "USB/PC Fast Charge OFF",
                    detailAr = if (enabled) "محمي بـ AICL" else "حد 500mA القياسي",
                    detailEn = if (enabled) "AICL guarded" else "500mA standard limit",
                    verifiedValue = latestVerifiedReadback(KernelPaths.OBSIDIAN_CHG_USB_FAST).ifBlank { if (enabled) "1" else "0" }
                )
            } else {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(usbFastCharge = prev))
                }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تبديل شحن USB السريع",
                    titleEn = "USB Fast Charge toggle failed"
                )
            }
        }
    }

    fun setCustomFccMa(ma: Int) {
        val target = if (ma <= 0) 0 else ma.coerceIn(1000, 6000)
        val prev = snapshot.value.chargingTruth.customFccMa
        runAction(
            loadingAr = "جاري ضبط سقف FCC…",
            loadingEn = "Setting FCC ceiling…",
            detailAr = if (target == 0) "تلقائي" else "$target mA",
            detailEn = if (target == 0) "Auto" else "$target mA",
            optimistic = {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(customFccMa = target))
                }
            }
        ) {
            val ok = repo.setCustomFccMa(target)
            if (ok) {
                prefs.updateFastChargeConfig { it.copy(customFccMa = target, hasCustomSaved = true) }
                scheduleSnapshotRefresh(90L)
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تثبيت سقف FCC",
                    titleEn = "FCC ceiling verified",
                    verifiedValue = if (target == 0) "Auto" else "$target mA"
                )
            } else {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(customFccMa = prev))
                }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تعديل سقف FCC",
                    titleEn = "Custom FCC update failed"
                )
            }
        }
    }

    fun setFastChargeCritTempC(tempC: Int) {
        val clamped = tempC.coerceIn(44, 50)
        val prevCrit = snapshot.value.chargingTruth.critTempC
        val prevSoft = snapshot.value.chargingTruth.softTempC
        runAction(
            loadingAr = "جاري ضبط حد الحرارة الحرجة…",
            loadingEn = "Setting critical temp guard…",
            detailAr = "${clamped}°C",
            detailEn = "${clamped}°C",
            optimistic = {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(critTempC = clamped, softTempC = clamped - 1))
                }
            }
        ) {
            val ok = repo.setFastChargeCritTempC(clamped)
            if (ok) {
                prefs.updateFastChargeConfig { it.copy(critTempC = clamped, hasCustomSaved = true) }
                scheduleSnapshotRefresh(90L)
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تثبيت حارس حرارة الشحن",
                    titleEn = "Critical temp guard verified",
                    verifiedValue = "${clamped - 1}°C / ${clamped}°C"
                )
            } else {
                app.updateSnapshotOptimistic {
                    it.copy(chargingTruth = it.chargingTruth.copy(critTempC = prevCrit, softTempC = prevSoft))
                }
                scheduleSnapshotRefresh(0L)
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تحديث حد الحرارة الحرجة",
                    titleEn = "Critical temp update failed"
                )
            }
        }
    }

    fun setFastChargeApplyOnBoot(enabled: Boolean) {
        prefs.updateFastChargeConfig { it.copy(applyOnBoot = enabled, hasCustomSaved = true) }
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تطبيق الشحن السريع عند الإقلاع: ${if (enabled) "مُفعّل" else "مُعطّل"}",
            titleEn = "Fast Charge Apply-on-Boot ${if (enabled) "ON" else "OFF"}"
        )
    }

    // --- Wakelock & Full Power Control Studio (FastChargePro-Safe, Persistent!) ---

    private suspend fun reconcileSavedWakelockIfNeeded() {
        var saved = prefs.wakelockConfig.value
        if (!saved.hasCustomSaved) return

        // Auto-migrate legacy `batterypro_safe` configs that blocked Wi-Fi RX/WoW/IPA/NETLINK
        // or set aggressive quick_balanced Doze (which caused WhatsApp/Wi-Fi resume delays).
        if (saved.activePresetId == "batterypro_safe" &&
            (saved.blockedWakelocks.any { WakelockCatalog.isWifiDataPathLock(it) } || saved.dozePresetId != "stock")
        ) {
            val safePreset = WakelockPowerPreset.BUILT_IN.firstOrNull { it.id == "batterypro_safe" }
            if (safePreset != null) {
                saved = prefs.updateWakelockConfig { cur ->
                    cur.copy(
                        blockedWakelocks = safePreset.blockedWakelocks,
                        dozePresetId = "stock",
                        customDozeConstants = "",
                        savedAtMs = System.currentTimeMillis()
                    )
                }
                repo.applyFullWakelockPowerConfig(
                    config = saved,
                    includeDoze = true,
                    includeAppRules = false,
                    recordAudit = true
                )
                return
            }
        }

        if (!saved.autoReapplyOnDrift) return
        val synced = repo.isWakelockConfigSyncedWithKernel(saved)
        if (!synced) {
            repo.applyFullWakelockPowerConfig(
                config = saved,
                includeDoze = false,
                includeAppRules = false,
                recordAudit = true
            )
            _wakelockState.value = repo.loadWakelockStudioState()
        }
    }

    private fun persistWakelockChange(
        presetId: String? = "custom",
        mutate: (WakelockPowerConfig) -> WakelockPowerConfig
    ): WakelockPowerConfig {
        val live = _wakelockState.value
        val pc = live.powerControls
        return prefs.updateWakelockConfig { cur ->
            val base = if (cur.hasCustomSaved || !live.loaded) cur else cur.copy(
                blockerEnabled = live.blockerEnabled,
                strictSafety = live.strictSafety,
                blockedWakelocks = live.customRules,
                lpmDeepSleepEnabled = if (pc.lpmSupported) pc.lpmDeepSleepEnabled else cur.lpmDeepSleepEnabled,
                wqPowerEfficient = if (pc.wqPowerEfficientSupported) pc.wqPowerEfficient else cur.wqPowerEfficient,
                memSleepMode = pc.memSleepActive.ifBlank { cur.memSleepMode },
                pmAsyncEnabled = if (pc.pmAsyncSupported) pc.pmAsyncEnabled else cur.pmAsyncEnabled,
                pmFreezeTimeoutMs = pc.pmFreezeTimeoutMs,
                gpuIdleTimerMs = pc.gpuIdleTimerMs,
                adrenoIdlerActive = if (pc.adrenoIdlerSupported) pc.adrenoIdlerActive else cur.adrenoIdlerActive,
                vmStatInterval = pc.vmStatInterval,
                vmDirtyWriteback = pc.vmDirtyWriteback
            )
            mutate(base).copy(
                hasCustomSaved = true,
                savedAtMs = System.currentTimeMillis(),
                activePresetId = presetId ?: base.activePresetId
            )
        }
    }

    fun refreshWakelockStudio() = scheduleWakelockRefresh(0L)

    fun toggleWakelockBlocked(name: String, block: Boolean) {
        val live = _wakelockState.value
        val strict = if (live.loaded) live.strictSafety else prefs.wakelockConfig.value.strictSafety
        if (block && strict && WakelockCatalog.isKernelProtectedCritical(name)) {
            showInstantToast(
                ActionToastPhase.WARNING,
                titleAr = "محمي بواسطة Strict Safety",
                titleEn = "Protected by strict_safety",
                detailAr = "قفل حرج للنظام / FastChargePro",
                detailEn = "Critical system / FastChargePro lock",
                verifiedValue = name
            )
            return
        }
        val clean = KernelParsers.sanitizeWakelockRule(name)
        if (clean == null) {
            showInstantToast(
                ActionToastPhase.ERROR,
                titleAr = "اسم قاعدة Wakelock غير صالح",
                titleEn = "Invalid wakelock rule name"
            )
            return
        }
        val baseRules = if (live.loaded && live.backend != WakelockBlockerBackend.NONE) {
            live.customRules
        } else {
            prefs.wakelockConfig.value.blockedWakelocks
        }
        val nextRules = if (block) {
            (baseRules + clean).distinct()
        } else {
            baseRules.filterNot { it == clean }
        }
        val enableNow = if (block) true else (if (live.loaded) live.blockerEnabled else prefs.wakelockConfig.value.blockerEnabled)

        runAction(
            loadingAr = if (block) "جاري حجب $clean…" else "جاري فك حجب $clean…",
            loadingEn = if (block) "Blocking $clean…" else "Unblocking $clean…",
            optimistic = {
                _wakelockState.update { st ->
                    val count = (st.defaultRules + nextRules).distinct().size
                    st.copy(
                        blockerEnabled = enableNow,
                        customRules = nextRules,
                        activeRulesCount = count,
                        entries = st.entries.map { e ->
                            if (e.name == clean) e.copy(blocked = block && enableNow) else e
                        }
                    )
                }
                app.updateSnapshotOptimistic { s ->
                    s.copy(
                        wakelockBlockerEnabled = enableNow,
                        wakelockBlockedRulesCount = (_wakelockState.value.defaultRules + nextRules).distinct().size
                    )
                }
                persistWakelockChange {
                    it.copy(
                        blockerEnabled = enableNow,
                        blockedWakelocks = nextRules
                    )
                }
            }
        ) {
            val needEnable = if (live.backend == WakelockBlockerBackend.OBSIDIAN_V2 && block && !live.blockerEnabled) true else null
            val ok = repo.writeWakelockBlockerAtomic(nextRules, strictSafety = strict, enableNow = needEnable)
            scheduleWakelockQuickSync(if (ok) 50L else 0L)
            when {
                ok && block -> ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم حجب Wakelock بنجاح",
                    titleEn = "Wakelock blocked",
                    verifiedValue = clean
                )
                ok && !block -> ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم فك حجب Wakelock",
                    titleEn = "Wakelock unblocked",
                    verifiedValue = clean
                )
                else -> ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "فلّش أحدث كيرنل Obsidian للحجب من النواة",
                    detailEn = "Flash updated Obsidian kernel for kernel blocking"
                )
            }
        }
    }

    fun addCustomWakelockRule(rawPattern: String) {
        val clean = KernelParsers.sanitizeWakelockRule(rawPattern)
        if (clean == null) {
            showInstantToast(
                ActionToastPhase.ERROR,
                titleAr = "قاعدة غير صالحة",
                titleEn = "Invalid rule",
                detailAr = "استخدم اسماً دقيقاً أو بادئة* (3 أحرف على الأقل)",
                detailEn = "Use exact name or prefix* (>= 3 chars)"
            )
            return
        }
        val live = _wakelockState.value
        val strict = live.strictSafety
        if (strict && !clean.endsWith("*") && WakelockCatalog.isKernelProtectedCritical(clean)) {
            showInstantToast(
                ActionToastPhase.WARNING,
                titleAr = "مرفوض بواسطة Strict Safety",
                titleEn = "Refused by strict_safety",
                detailAr = "قفل حرج للنظام / FastChargePro",
                detailEn = "Critical system / FastChargePro lock",
                verifiedValue = clean
            )
            return
        }
        val cur = if (live.loaded && live.backend != WakelockBlockerBackend.NONE) {
            live.customRules
        } else {
            prefs.wakelockConfig.value.blockedWakelocks
        }
        if (clean in cur) {
            showInstantToast(
                ActionToastPhase.WARNING,
                titleAr = "القاعدة مفعّلة مسبقاً",
                titleEn = "Rule already active",
                verifiedValue = clean
            )
            return
        }
        val next = cur + clean
        runAction(
            loadingAr = "جاري إضافة قاعدة الحجب…",
            loadingEn = "Adding blocker rule…",
            detailAr = clean,
            detailEn = clean,
            optimistic = {
                _wakelockState.update { st ->
                    st.copy(
                        blockerEnabled = true,
                        customRules = next,
                        activeRulesCount = (st.defaultRules + next).distinct().size
                    )
                }
                persistWakelockChange { it.copy(blockerEnabled = true, blockedWakelocks = next) }
            }
        ) {
            val needEnable = if (live.backend == WakelockBlockerBackend.OBSIDIAN_V2 && !live.blockerEnabled) true else null
            val ok = repo.writeWakelockBlockerAtomic(next, strictSafety = strict, enableNow = needEnable)
            scheduleWakelockQuickSync(if (ok) 50L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تمت إضافة قاعدة الحجب",
                    titleEn = "Blocker rule verified",
                    verifiedValue = clean
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم حفظ القاعدة محلياً",
                    titleEn = "Rule saved locally",
                    detailAr = "مانع الكيرنل غير متاح",
                    detailEn = "Kernel blocker unavailable"
                )
            }
        }
    }

    fun removeWakelockRule(pattern: String) {
        val live = _wakelockState.value
        val cur = if (live.loaded && live.backend != WakelockBlockerBackend.NONE) {
            live.customRules
        } else {
            prefs.wakelockConfig.value.blockedWakelocks
        }
        val next = cur.filterNot { it == pattern }
        runAction(
            loadingAr = "جاري إزالة القاعدة…",
            loadingEn = "Removing rule…",
            detailAr = pattern,
            detailEn = pattern,
            optimistic = {
                _wakelockState.update { st ->
                    st.copy(
                        customRules = next,
                        activeRulesCount = (st.defaultRules + next).distinct().size
                    )
                }
                persistWakelockChange { it.copy(blockedWakelocks = next) }
            }
        ) {
            val ok = repo.writeWakelockBlockerAtomic(next, strictSafety = live.strictSafety)
            scheduleWakelockQuickSync(if (ok) 50L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تمت إزالة القاعدة",
                    titleEn = "Rule removed",
                    verifiedValue = pattern
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "أُزيلت من الإعدادات المحفوظة",
                    titleEn = "Removed from saved config",
                    verifiedValue = pattern
                )
            }
        }
    }

    fun setWakelockBlockerEnabled(enabled: Boolean) {
        val backend = _wakelockState.value.backend
        lateinit var saved: WakelockPowerConfig
        runAction(
            loadingAr = if (enabled) "جاري تفعيل مانع Wakelock…" else "جاري إيقاف مانع Wakelock مؤقتاً…",
            loadingEn = if (enabled) "Enabling Wakelock Blocker…" else "Pausing Wakelock Blocker…",
            optimistic = {
                _wakelockState.update { it.copy(blockerEnabled = enabled) }
                app.updateSnapshotOptimistic { it.copy(wakelockBlockerEnabled = enabled) }
                saved = persistWakelockChange(presetId = null) { it.copy(blockerEnabled = enabled) }
            }
        ) {
            val ok = when (backend) {
                WakelockBlockerBackend.OBSIDIAN_V2 -> repo.setWakelockBlockerEnabled(enabled)
                WakelockBlockerBackend.BOEFFLA_CLASSIC -> repo.writeWakelockBlockerAtomic(
                    if (enabled) saved.blockedWakelocks else emptyList(),
                    strictSafety = saved.strictSafety
                )
                WakelockBlockerBackend.NONE -> false
            }
            scheduleWakelockQuickSync(if (ok) 50L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = if (enabled) "تم تفعيل مانع Wakelock" else "تم إيقاف مانع Wakelock مؤقتاً",
                    titleEn = "Wakelock Blocker ${if (enabled) "ENABLED" else "PAUSED"}",
                    verifiedValue = if (enabled) "ON" else "PAUSED"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "عقدة مانع الكيرنل غير موجودة",
                    detailEn = "Kernel blocker node not found"
                )
            }
        }
    }

    fun setWakelockStrictSafety(enabled: Boolean) = runAction(
        loadingAr = if (enabled) "جاري تفعيل الحماية الصارمة…" else "جاري تعطيل الحماية الصارمة…",
        loadingEn = if (enabled) "Enabling Strict Safety…" else "Disabling Strict Safety…",
        optimistic = {
            _wakelockState.update { it.copy(strictSafety = enabled) }
            persistWakelockChange(presetId = null) { it.copy(strictSafety = enabled) }
        }
    ) {
        val ok = repo.setWakelockStrictSafety(enabled)
        scheduleWakelockQuickSync(if (ok) 50L else 0L)
        if (ok) {
            ActionOutcome(
                phase = if (enabled) ActionToastPhase.SUCCESS else ActionToastPhase.WARNING,
                titleAr = if (enabled) "الحماية الصارمة مُفعّلة" else "الحماية الصارمة مُعطّلة (وضع الخبراء)",
                titleEn = if (enabled) "Strict Safety ON" else "Strict Safety OFF (expert mode)",
                detailAr = if (enabled) "حماية أقفال النظام وFastChargePro" else "تَوخَّ الحذر عند حجب الأقفال الحرجة",
                detailEn = if (enabled) "FastChargePro & core locks protected" else "Use caution with critical locks",
                verifiedValue = if (enabled) "1" else "0"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تم الحفظ محلياً",
                titleEn = "Saved locally",
                detailAr = "يتطلب كيرنل Obsidian Blocker v2.0",
                detailEn = "Requires Obsidian Blocker v2.0 kernel"
            )
        }
    }

    fun setWakelockDebugLogging(enabled: Boolean) = runAction(
        loadingAr = "جاري تبديل سجل dmesg للمانع…",
        loadingEn = "Updating blocker dmesg debug…",
        optimistic = {
            _wakelockState.update { it.copy(debugLogging = enabled) }
        }
    ) {
        val ok = repo.setWakelockDebugLogging(enabled)
        scheduleWakelockQuickSync(if (ok) 50L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "سجل dmesg للمانع: ${if (enabled) "مُفعّل" else "مُعطّل"}",
                titleEn = "Blocker dmesg debug ${if (enabled) "ON" else "OFF"}",
                verifiedValue = if (enabled) "1" else "0"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تبديل السجل غير مدعوم",
                titleEn = "Debug toggle unsupported"
            )
        }
    }

    fun forceRelaxWakelock(target: String) {
        val strict = _wakelockState.value.strictSafety
        if (target != "*blocked*" && strict && WakelockCatalog.isKernelProtectedCritical(target)) {
            showInstantToast(
                ActionToastPhase.WARNING,
                titleAr = "ممنوع بواسطة Strict Safety",
                titleEn = "Blocked by strict_safety",
                detailAr = "لا يمكن تحرير القفل الحرج قسرياً",
                detailEn = "Cannot force-relax critical lock",
                verifiedValue = target
            )
            return
        }
        val isAll = target == "*blocked*"
        runAction(
            loadingAr = if (isAll) "جاري تحرير الأقفال المحجوبة النشطة…" else "جاري تحرير $target قسرياً…",
            loadingEn = if (isAll) "Force-relaxing active blocked locks…" else "Force-relaxing $target…"
        ) {
            val ok = repo.forceRelaxWakeupSource(target)
            scheduleWakelockRefresh(if (ok) 90L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = if (isAll) "تم تحرير الأقفال المحجوبة النشطة" else "تم تحرير القفل بنجاح",
                    titleEn = if (isAll) "Force-relaxed blocked sources" else "Force-relaxed source",
                    verifiedValue = if (isAll) "*blocked*" else target
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل التحرير القسري",
                    titleEn = "Force-relax failed",
                    detailAr = "يتطلب كيرنل Obsidian Blocker v2.0",
                    detailEn = "Requires Obsidian Blocker v2.0 kernel"
                )
            }
        }
    }

    fun resetWakelockBlockedStats() = runAction(
        loadingAr = "جاري تصفير عدادات الحجب…",
        loadingEn = "Resetting blocked hit counters…"
    ) {
        val ok = repo.resetWakelockBlockedStats()
        scheduleWakelockRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تصفير عدادات الحجب",
                titleEn = "Blocked counters reset",
                verifiedValue = "0"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تصفير العدادات",
                titleEn = "Reset stats failed"
            )
        }
    }

    fun unlockUserspaceWakelock(name: String) = runAction(
        loadingAr = "جاري فك قفل Userspace…",
        loadingEn = "Unlocking userspace lock…",
        detailAr = name,
        detailEn = name,
        optimistic = {
            _wakelockState.update { st ->
                st.copy(activeUserspaceLocks = st.activeUserspaceLocks.filterNot { it == name })
            }
        }
    ) {
        val ok = repo.unlockUserspaceWakelock(name)
        scheduleWakelockRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم فك قفل Userspace",
                titleEn = "Userspace lock released",
                verifiedValue = name
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل فك قفل Userspace",
                titleEn = "Failed to unlock $name"
            )
        }
    }

    fun captureWakelockBaseline() = runAction(
        loadingAr = "جاري التقاط نقطة أساس اختبار النوم…",
        loadingEn = "Capturing sleep test baseline…"
    ) {
        _wakelockBusy.value = true
        try {
            val fresh = repo.loadWakelockStudioState()
            _wakelockState.value = fresh
            val elapsedMs = SystemClock.elapsedRealtime().coerceAtLeast(1L)
            val awakeMs = SystemClock.uptimeMillis().coerceIn(0L, elapsedMs)
            val deepSleepMs = (elapsedMs - awakeMs).coerceAtLeast(0L)
            val snap = snapshot.value
            val map = LinkedHashMap<String, WakelockBaselineCounter>(fresh.entries.size)
            for (e in fresh.entries) {
                map[e.name] = WakelockBaselineCounter(
                    activeCount = e.activeCount,
                    eventCount = e.eventCount,
                    wakeupCount = e.wakeupCount,
                    expireCount = e.expireCount,
                    totalTimeMs = e.totalTimeMs,
                    preventSuspendTimeMs = e.preventSuspendTimeMs,
                    blockedCount = e.blockedCount
                )
            }
            val base = WakelockBaselineSnapshot(
                capturedAtMs = System.currentTimeMillis(),
                uptimeMs = elapsedMs,
                deepSleepMs = deepSleepMs,
                batteryPct = snap.batteryPct,
                totalBlockedEvents = fresh.totalBlockedEvents,
                capturedWhileCharging = snap.chargingTruth.usbPresent ||
                    snap.batteryStatus.equals("Charging", ignoreCase = true),
                entries = map
            )
            prefs.setWakelockBaseline(base)
            if (base.capturedWhileCharging) {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم حفظ نقطة الأساس (الشاحن متصل)",
                    titleEn = "Baseline saved (unplug charger)",
                    detailAr = "افصل الشاحن لاختبار سكون دقيق",
                    detailEn = "Unplug charger for accurate standby test",
                    verifiedValue = "${map.size} src · ${snap.batteryPct}%"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم التقاط نقطة أساس النوم",
                    titleEn = "Sleep baseline captured",
                    verifiedValue = "${map.size} src · ${snap.batteryPct}%"
                )
            }
        } finally {
            _wakelockBusy.value = false
        }
    }

    fun clearWakelockBaseline() {
        prefs.setWakelockBaseline(null)
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم مسح نقطة الأساس",
            titleEn = "Baseline cleared",
            detailAr = "عرض الإحصاءات التراكمية منذ الإقلاع",
            detailEn = "Showing cumulative stats since boot"
        )
    }

    fun updateKernelPowerBool(path: String, enabled: Boolean, kernelFormatYN: Boolean, label: String, persist: (WakelockPowerConfig) -> WakelockPowerConfig) {
        val value = if (kernelFormatYN) {
            if (enabled) "Y" else "N"
        } else {
            if (enabled) "1" else "0"
        }
        runAction(
            loadingAr = "جاري تطبيق $label…",
            loadingEn = "Applying $label…",
            optimistic = {
                _wakelockState.update { st ->
                    val pc = st.powerControls
                    val nextPc = when (path) {
                        KernelPaths.LPM_SLEEP_DISABLED -> pc.copy(lpmDeepSleepEnabled = !enabled)
                        KernelPaths.WQ_POWER_EFFICIENT -> pc.copy(wqPowerEfficient = enabled)
                        KernelPaths.SYS_POWER_PM_ASYNC -> pc.copy(pmAsyncEnabled = enabled)
                        KernelPaths.ADRENO_IDLER_ACTIVE -> pc.copy(adrenoIdlerActive = enabled)
                        else -> pc
                    }
                    st.copy(powerControls = nextPc)
                }
                if (path == KernelPaths.LPM_SLEEP_DISABLED) {
                    _cpuState.update { it.copy(lpmDeepSleepEnabled = !enabled) }
                    app.updateSnapshotOptimistic { it.copy(lpmDeepSleepEnabled = !enabled) }
                } else if (path == KernelPaths.ADRENO_IDLER_ACTIVE) {
                    _gpuState.update { it.copy(adrenoIdlerActive = enabled) }
                    app.updateSnapshotOptimistic { it.copy(adrenoIdlerActive = enabled) }
                }
                persistWakelockChange(mutate = persist)
            }
        ) {
            val ok = RootShell.writeNode(path, value, label = label)
            scheduleWakelockQuickSync(if (ok) 50L else 0L)
            if (!ok) {
                if (path == KernelPaths.LPM_SLEEP_DISABLED || path == KernelPaths.ADRENO_IDLER_ACTIVE) {
                    scheduleSnapshotRefresh(0L)
                }
            }
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل $label",
                    titleEn = "$label verified",
                    verifiedValue = latestVerifiedReadback(path).ifBlank { value }
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تعديل $label",
                    titleEn = "Write failed: $label"
                )
            }
        }
    }

    fun updateKernelPowerValue(path: String, value: String, label: String, persist: (WakelockPowerConfig) -> WakelockPowerConfig) =
        runAction(
            loadingAr = "جاري ضبط $label…",
            loadingEn = "Applying $label…",
            detailAr = value.take(28),
            detailEn = value.take(28),
            optimistic = {
                _wakelockState.update { st ->
                    val pc = st.powerControls
                    val nextPc = when (path) {
                        KernelPaths.SYS_POWER_MEM_SLEEP -> pc.copy(memSleepActive = value)
                        KernelPaths.SYS_POWER_FREEZE_TIMEOUT -> value.toIntOrNull()?.let { pc.copy(pmFreezeTimeoutMs = it) } ?: pc
                        "${KernelPaths.KGSL_ROOT}/idle_timer" -> value.toIntOrNull()?.let { pc.copy(gpuIdleTimerMs = it) } ?: pc
                        KernelPaths.VM_STAT_INTERVAL -> value.toIntOrNull()?.let { pc.copy(vmStatInterval = it) } ?: pc
                        KernelPaths.VM_DIRTY_WRITEBACK -> value.toIntOrNull()?.let { pc.copy(vmDirtyWriteback = it) } ?: pc
                        KernelPaths.PRINTK -> pc.copy(printkLevel = value)
                        else -> pc
                    }
                    st.copy(powerControls = nextPc)
                }
                persistWakelockChange(mutate = persist)
            }
        ) {
            val ok = RootShell.writeNode(path, value, label = label)
            scheduleWakelockQuickSync(if (ok) 50L else 0L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تثبيت $label",
                    titleEn = "$label verified",
                    verifiedValue = latestVerifiedReadback(path).ifBlank { value }
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تعديل $label",
                    titleEn = "Write failed: $label"
                )
            }
        }

    fun applyWakelockPreset(preset: WakelockPowerPreset) {
        val safeRules = KernelParsers.parseSemicolonRuleList(
            KernelParsers.formatSemicolonRuleList(preset.blockedWakelocks, strictSafety = preset.strictSafety)
        )
        lateinit var saved: WakelockPowerConfig
        runAction(
            loadingAr = "جاري تطبيق وضع ${preset.nameAr}…",
            loadingEn = "Applying ${preset.nameEn}…",
            detailAr = "${safeRules.size} قاعدة",
            detailEn = "${safeRules.size} rules",
            optimistic = {
                saved = persistWakelockChange(presetId = preset.id) {
                    it.copy(
                        blockerEnabled = preset.blockerEnabled,
                        strictSafety = preset.strictSafety,
                        blockedWakelocks = safeRules,
                        lpmDeepSleepEnabled = preset.lpmDeepSleepEnabled,
                        wqPowerEfficient = preset.wqPowerEfficient,
                        pmAsyncEnabled = preset.pmAsyncEnabled,
                        pmFreezeTimeoutMs = preset.pmFreezeTimeoutMs,
                        gpuIdleTimerMs = preset.gpuIdleTimerMs,
                        adrenoIdlerActive = preset.adrenoIdlerActive,
                        vmStatInterval = preset.vmStatInterval,
                        vmDirtyWriteback = preset.vmDirtyWriteback,
                        dozePresetId = preset.dozePresetId,
                        customDozeConstants = preset.customDozeConstants
                    )
                }
                _wakelockState.update { st ->
                    val allRules = (st.defaultRules + safeRules).distinct()
                    st.copy(
                        blockerEnabled = preset.blockerEnabled,
                        strictSafety = preset.strictSafety,
                        customRules = safeRules,
                        activeRulesCount = allRules.size,
                        powerControls = st.powerControls.copy(
                            lpmDeepSleepEnabled = preset.lpmDeepSleepEnabled,
                            wqPowerEfficient = preset.wqPowerEfficient,
                            pmAsyncEnabled = preset.pmAsyncEnabled,
                            pmFreezeTimeoutMs = preset.pmFreezeTimeoutMs,
                            gpuIdleTimerMs = preset.gpuIdleTimerMs,
                            adrenoIdlerActive = preset.adrenoIdlerActive,
                            vmStatInterval = preset.vmStatInterval,
                            vmDirtyWriteback = preset.vmDirtyWriteback
                        )
                    )
                }
                app.updateSnapshotOptimistic { s ->
                    s.copy(
                        lpmDeepSleepEnabled = preset.lpmDeepSleepEnabled,
                        adrenoIdlerActive = preset.adrenoIdlerActive,
                        wakelockBlockerEnabled = preset.blockerEnabled,
                        wakelockBlockedRulesCount = (_wakelockState.value.defaultRules + safeRules).distinct().size
                    )
                }
            }
        ) {
            _wakelockBusy.value = true
            try {
                val res = repo.applyFullWakelockPowerConfig(
                    config = saved,
                    includeDoze = true,
                    includeAppRules = false,
                    recordAudit = true
                )
                scheduleWakelockQuickSync(if (res.ok) 50L else 0L)
                if (_androidPowerState.value.loaded) {
                    scheduleAndroidPowerRefresh(if (res.ok) 120L else 0L)
                }
                if (!res.ok) scheduleSnapshotRefresh(0L)
                if (res.ok) {
                    ActionOutcome(
                        phase = ActionToastPhase.SUCCESS,
                        titleAr = "تم تفعيل وضع ${preset.nameAr}",
                        titleEn = "${preset.nameEn} verified",
                        verifiedValue = "${safeRules.size} rules · ${res.kernelApplied} knobs"
                    )
                } else {
                    ActionOutcome(
                        phase = ActionToastPhase.WARNING,
                        titleAr = "تم حفظ ${preset.nameAr} محلياً",
                        titleEn = "${preset.nameEn} saved locally",
                        detailAr = "تحقق من الروت أو الكيرنل",
                        detailEn = "Check root / kernel"
                    )
                }
            } finally {
                _wakelockBusy.value = false
            }
        }
    }

    fun saveAndApplyWakelockNow() = runAction(
        loadingAr = "جاري حفظ وتطبيق إعدادات الطاقة وWakelock…",
        loadingEn = "Applying Wakelock & Power config…"
    ) {
        _wakelockBusy.value = true
        try {
            val saved = persistWakelockChange(presetId = null) { it }
            val res = repo.applyFullWakelockPowerConfig(
                config = saved,
                includeDoze = true,
                includeAppRules = saved.appPowerRules.isNotEmpty(),
                recordAudit = true
            )
            scheduleWakelockQuickSync(if (res.ok) 50L else 0L)
            if (res.ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم حفظ وتفعيل إعدادات الطاقة",
                    titleEn = "Wakelock & Power verified",
                    verifiedValue = "${res.kernelApplied} knobs"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Config saved locally",
                    detailAr = "فشلت الكتابة للكيرنل",
                    detailEn = "Kernel write failed"
                )
            }
        } finally {
            _wakelockBusy.value = false
        }
    }

    fun fixWifiAndWhatsappNow() {
        val live = _wakelockState.value
        val curRules = if (live.loaded && live.backend != WakelockBlockerBackend.NONE) {
            live.customRules
        } else {
            prefs.wakelockConfig.value.blockedWakelocks
        }
        val cleaned = curRules.filterNot { WakelockCatalog.isWifiDataPathLock(it) }
        val safeFallback = WakelockPowerPreset.BUILT_IN.firstOrNull { it.id == "batterypro_safe" }?.blockedWakelocks.orEmpty()
        val finalRules = cleaned.ifEmpty { safeFallback }
        val strict = if (live.loaded) live.strictSafety else true
        val keepEnabled = finalRules.isNotEmpty()

        runAction(
            loadingAr = "جاري إصلاح اتصال Wi-Fi والواتساب وفك أقفال الشبكة…",
            loadingEn = "Fixing Wi-Fi & WhatsApp instant internet…",
            optimistic = {
                _wakelockState.update { st ->
                    val allRules = (st.defaultRules + finalRules).distinct()
                    st.copy(
                        blockerEnabled = keepEnabled,
                        customRules = finalRules,
                        activeRulesCount = allRules.size,
                        entries = st.entries.map { e ->
                            e.copy(blocked = keepEnabled && KernelParsers.matchesAnyWakelockRule(e.name, allRules, strict))
                        }
                    )
                }
                persistWakelockChange(presetId = "batterypro_safe") {
                    it.copy(
                        blockerEnabled = keepEnabled,
                        strictSafety = strict,
                        blockedWakelocks = finalRules,
                        dozePresetId = "stock",
                        customDozeConstants = ""
                    )
                }
            }
        ) {
            val (ok, msgFixed) = repo.applyInstantWifiWhatsappFix(
                cleanedRules = finalRules,
                strictSafety = strict,
                keepBlockerEnabled = keepEnabled
            )
            scheduleWakelockQuickSync(50L)
            if (_androidPowerState.value.loaded) scheduleAndroidPowerRefresh(120L)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم إصلاح Wi-Fi والواتساب بنجاح",
                    titleEn = "Wi-Fi & WhatsApp fixed",
                    detailAr = "تم فتح مسار الشبكة وDoze واستثناء $msgFixed تطبيق مراسلة",
                    detailEn = "Unblocked Wi-Fi data path, stock Doze & whitelisted $msgFixed messaging apps",
                    verifiedValue = "${finalRules.size} safe rules"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم الحفظ محلياً",
                    titleEn = "Saved locally",
                    detailAr = "تحقق من صلاحية الروت في KazeSU",
                    detailEn = "Check KazeSU root grant"
                )
            }
        }
    }

    fun updateWakelockPersistenceFlags(applyOnBoot: Boolean? = null, autoReapplyOnDrift: Boolean? = null) {
        val cur = prefs.wakelockConfig.value
        if (!cur.hasCustomSaved && (applyOnBoot == true || autoReapplyOnDrift == true)) {
            persistWakelockChange(presetId = cur.activePresetId) {
                it.copy(
                    applyOnBoot = applyOnBoot ?: it.applyOnBoot,
                    autoReapplyOnDrift = autoReapplyOnDrift ?: it.autoReapplyOnDrift
                )
            }
        } else {
            prefs.updateWakelockConfig {
                it.copy(
                    applyOnBoot = applyOnBoot ?: it.applyOnBoot,
                    autoReapplyOnDrift = autoReapplyOnDrift ?: it.autoReapplyOnDrift
                )
            }
        }
        when {
            applyOnBoot != null -> showInstantToast(
                ActionToastPhase.SUCCESS,
                titleAr = "تطبيق Wakelock عند الإقلاع: ${if (applyOnBoot) "مُفعّل" else "مُعطّل"}",
                titleEn = "Wakelock Apply-on-Boot ${if (applyOnBoot) "ON" else "OFF"}"
            )
            autoReapplyOnDrift != null -> showInstantToast(
                ActionToastPhase.SUCCESS,
                titleAr = "حماية انحراف Wakelock: ${if (autoReapplyOnDrift) "مُفعّلة" else "مُعطّلة"}",
                titleEn = "Wakelock drift guard ${if (autoReapplyOnDrift) "ON" else "OFF"}"
            )
        }
    }

    fun saveCurrentWakelockAsPreset(name: String) {
        val clean = name.trim().ifBlank { return }
        val cfg = persistWakelockChange(presetId = "wl_custom_${System.currentTimeMillis()}") { it }
        val preset = WakelockPowerPreset(
            id = cfg.activePresetId,
            nameAr = clean,
            nameEn = clean,
            descAr = "${cfg.blockedWakelocks.size} قاعدة · Doze: ${cfg.dozePresetId} · LPM: ${if (cfg.lpmDeepSleepEnabled) "ON" else "OFF"}",
            descEn = "${cfg.blockedWakelocks.size} rules · Doze: ${cfg.dozePresetId} · LPM: ${if (cfg.lpmDeepSleepEnabled) "ON" else "OFF"}",
            isBuiltIn = false,
            blockerEnabled = cfg.blockerEnabled,
            strictSafety = cfg.strictSafety,
            blockedWakelocks = cfg.blockedWakelocks,
            lpmDeepSleepEnabled = cfg.lpmDeepSleepEnabled,
            wqPowerEfficient = cfg.wqPowerEfficient,
            pmAsyncEnabled = cfg.pmAsyncEnabled,
            pmFreezeTimeoutMs = cfg.pmFreezeTimeoutMs,
            gpuIdleTimerMs = cfg.gpuIdleTimerMs,
            adrenoIdlerActive = cfg.adrenoIdlerActive,
            vmStatInterval = cfg.vmStatInterval,
            vmDirtyWriteback = cfg.vmDirtyWriteback,
            dozePresetId = cfg.dozePresetId,
            customDozeConstants = cfg.customDozeConstants
        )
        prefs.saveCustomWakelockPreset(preset)
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم حفظ وضع Wakelock",
            titleEn = "Saved Wakelock preset",
            verifiedValue = clean
        )
    }

    fun deleteCustomWakelockPreset(id: String) {
        prefs.deleteCustomWakelockPreset(id)
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم حذف الوضع المخصص",
            titleEn = "Preset deleted"
        )
    }

    fun exportWakelockConfigJson(): String {
        val cfg = prefs.wakelockConfig.value
        val live = _wakelockState.value
        val effective = if (cfg.hasCustomSaved || !live.loaded) cfg else cfg.copy(
            blockerEnabled = live.blockerEnabled,
            strictSafety = live.strictSafety,
            blockedWakelocks = live.customRules
        )
        return wlJson.encodeToString(effective)
    }

    fun importWakelockConfigJson(raw: String) = runAction(
        loadingAr = "جاري استيراد وتطبيق إعدادات Wakelock…",
        loadingEn = "Importing Wakelock JSON…"
    ) {
        try {
            val decoded = wlJson.decodeFromString<WakelockPowerConfig>(raw.trim())
            val sanitized = KernelParsers.parseSemicolonRuleList(
                KernelParsers.formatSemicolonRuleList(decoded.blockedWakelocks, strictSafety = decoded.strictSafety)
            )
            val saved = prefs.updateWakelockConfig {
                decoded.copy(
                    hasCustomSaved = true,
                    savedAtMs = System.currentTimeMillis(),
                    blockedWakelocks = sanitized
                )
            }
            val res = repo.applyFullWakelockPowerConfig(saved, includeDoze = true, includeAppRules = false)
            scheduleWakelockRefresh(90L)
            ActionOutcome(
                phase = if (res.ok) ActionToastPhase.SUCCESS else ActionToastPhase.WARNING,
                titleAr = "تم استيراد إعدادات Wakelock",
                titleEn = "Imported Wakelock config",
                verifiedValue = "${sanitized.size} rules · ${res.kernelApplied} ok"
            )
        } catch (t: Throwable) {
            val msg = t.message?.take(48).orEmpty()
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "ملف JSON غير صالح",
                titleEn = "Invalid Wakelock JSON",
                detailAr = msg,
                detailEn = msg
            )
        }
    }

    // --- Android Doze, Partial Wakelocks, Alarms & Per-App AppOps ---

    fun refreshAndroidPowerAndDoze() = scheduleAndroidPowerRefresh(0L)

    fun runDozeAction(action: String) = runAction(
        loadingAr = "جاري تنفيذ أمر Doze…",
        loadingEn = "Running Doze: $action…",
        detailAr = action,
        detailEn = action,
        optimistic = {
            _androidPowerState.update { st ->
                val d = st.doze
                val nextDoze = when (action) {
                    "enable all" -> d.copy(deepEnabled = true, lightEnabled = true)
                    "disable all" -> d.copy(deepEnabled = false, lightEnabled = false)
                    "force-idle deep" -> d.copy(deepState = "IDLE")
                    "force-idle light" -> d.copy(lightState = "IDLE")
                    "unforce" -> d.copy(deepState = "ACTIVE", lightState = "ACTIVE")
                    else -> d
                }
                st.copy(doze = nextDoze)
            }
        }
    ) {
        val out = repo.runDozeAction(action)
        val first = out.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val low = first.lowercase()
        val phase = when {
            "unable" in low -> ActionToastPhase.WARNING
            first.isBlank() -> ActionToastPhase.SUCCESS
            else -> ActionToastClassifier.classifyLegacyMessage(first)
        }
        scheduleAndroidPowerRefresh(if (phase == ActionToastPhase.SUCCESS) 90L else 0L)
        ActionOutcome(
            phase = phase,
            titleAr = when (phase) {
                ActionToastPhase.ERROR -> "فشل أمر Doze"
                ActionToastPhase.WARNING -> "تنبيه Doze"
                else -> "تم تنفيذ أمر Doze"
            },
            titleEn = if (phase == ActionToastPhase.ERROR) "Doze action failed" else "Doze: $action",
            detailAr = first.take(48),
            detailEn = first.take(48)
        )
    }

    fun applyDozePreset(presetId: String, constants: String) = runAction(
        loadingAr = "جاري تطبيق توقيتات Doze…",
        loadingEn = "Applying Doze preset…",
        detailAr = presetId,
        detailEn = presetId,
        optimistic = {
            _androidPowerState.update { st ->
                st.copy(doze = st.doze.copy(deviceIdleConstants = constants))
            }
            persistWakelockChange(presetId = null) {
                it.copy(dozePresetId = presetId, customDozeConstants = constants)
            }
        }
    ) {
        val ok = repo.setDozeConstants(constants)
        scheduleAndroidPowerRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تفعيل وضع Doze",
                titleEn = "Doze preset verified",
                verifiedValue = presetId
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تحديث ثوابت Doze",
                titleEn = "Failed to update Doze constants"
            )
        }
    }

    fun toggleDozeWhitelist(packageName: String, add: Boolean) = runAction(
        loadingAr = if (add) "جاري استثناء التطبيق من Doze…" else "جاري إزالة الاستثناء من Doze…",
        loadingEn = if (add) "Whitelisting from Doze…" else "Removing from Doze whitelist…",
        detailAr = packageName,
        detailEn = packageName,
        optimistic = {
            _androidPowerState.update { st ->
                val cur = st.doze.whitelistedPackages
                val next = if (add) (cur + packageName).distinct().sorted() else cur.filterNot { it == packageName }
                st.copy(doze = st.doze.copy(whitelistedPackages = next))
            }
        }
    ) {
        val ok = repo.setDozeWhitelist(packageName, add)
        scheduleAndroidPowerRefresh(if (ok) 90L else 0L)
        if (ok) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = if (add) "تم الاستثناء من Doze" else "أُزيل من استثناءات Doze",
                titleEn = if (add) "Whitelisted from Doze" else "Removed from Doze whitelist",
                verifiedValue = packageName.substringAfterLast('.')
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "فشل تعديل قائمة Doze",
                titleEn = "Failed to update Doze whitelist"
            )
        }
    }

    fun loadAppPowerEntries() = scheduleRefresh("app_power", 0L) {
        _wakelockBusy.value = true
        try {
            val pm = app.packageManager
            val ignored = repo.loadBulkAppOpsIgnored()
            val savedRules = prefs.wakelockConfig.value.appPowerRules
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .map { ai ->
                    val pkg = ai.packageName
                    val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val saved = savedRules[pkg]
                    val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
                    AppPowerRule(
                        packageName = pkg,
                        appLabel = label,
                        isSystem = isSys,
                        wakeLockAllowed = pkg !in ignored.wakeLockIgnored,
                        runInBgAllowed = pkg !in ignored.runInBgIgnored,
                        runAnyInBgAllowed = pkg !in ignored.runAnyInBgIgnored,
                        standbyBucket = saved?.standbyBucket ?: "active"
                    )
                }
                .sortedWith(
                    compareByDescending<AppPowerRule> { it.isRestricted }
                        .thenBy { it.isSystem }
                        .thenBy { it.appLabel.lowercase() }
                )
            _appPowerEntries.value = apps
        } finally {
            _wakelockBusy.value = false
        }
    }

    fun updateAppPowerRule(rule: AppPowerRule) {
        val prevEntry = _appPowerEntries.value.firstOrNull { it.packageName == rule.packageName }
        val appName = rule.appLabel.ifBlank { rule.packageName }
        runAction(
            loadingAr = "جاري تحديث سياسة طاقة $appName…",
            loadingEn = "Updating power policy…",
            detailAr = rule.standbyBucket,
            detailEn = appName,
            optimistic = {
                _appPowerEntries.update { list ->
                    list.map { if (it.packageName == rule.packageName) rule else it }
                }
                persistWakelockChange(presetId = null) { cfg ->
                    val nextMap = LinkedHashMap(cfg.appPowerRules)
                    if (rule.isRestricted) nextMap[rule.packageName] = rule
                    else nextMap.remove(rule.packageName)
                    cfg.copy(appPowerRules = nextMap)
                }
            }
        ) {
            val ok = repo.applyAppPowerRule(rule)
            if (ok) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تطبيق سياسة الطاقة",
                    titleEn = "Power policy verified",
                    detailAr = appName,
                    detailEn = appName,
                    verifiedValue = rule.standbyBucket
                )
            } else {
                if (prevEntry != null) {
                    _appPowerEntries.update { list ->
                        list.map { if (it.packageName == rule.packageName) prevEntry else it }
                    }
                }
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تطبيق AppOps",
                    titleEn = "AppOps update failed",
                    detailAr = appName,
                    detailEn = rule.packageName
                )
            }
        }
    }

    fun triggerGamingBoost() = runAction(
        loadingAr = "جاري تفعيل دفعة الألعاب الفورية…",
        loadingEn = "Triggering gaming instant boost…"
    ) {
        val ok0 = repo.setGovernorParam(0, "gaming", "boost", "1")
        val ok6 = repo.setGovernorParam(6, "gaming", "boost", "1")
        if (ok0 || ok6) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم تفعيل دفعة الألعاب الفورية!",
                titleEn = "Gaming instant boost triggered!",
                verifiedValue = "BOOST"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "فعّل حاكم gaming أولاً",
                titleEn = "Switch to 'gaming' governor first"
            )
        }
    }

    // --- Profiles & Automation ---

    fun applyProfile(profile: KernelProfile) = runAction(
        loadingAr = "جاري تطبيق ملف ${profile.nameAr}…",
        loadingEn = "Applying ${profile.nameEn}…"
    ) {
        _busy.value = true
        try {
            val (applied, failed) = profileEngine.applyProfile(profile)
            if (applied > 0) {
                aiRuntime.notifyExternalProfileApplied(profile.id)
            }
            scheduleCpuRefresh(90L)
            scheduleGpuRefresh(90L)
            scheduleMemoryRefresh(120L)
            scheduleSnapshotRefresh(90L)
            when {
                applied > 0 && failed == 0 -> ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل ملف ${profile.nameAr}",
                    titleEn = "${profile.nameEn} verified",
                    verifiedValue = "$applied applied"
                )
                applied > 0 -> ActionOutcome(
                    phase = ActionToastPhase.WARNING,
                    titleAr = "تم تطبيق ${profile.nameAr}",
                    titleEn = "${profile.nameEn} applied",
                    detailAr = "تخطّي $failed عقد غير متاحة",
                    detailEn = "$failed skipped",
                    verifiedValue = "$applied ok"
                )
                else -> ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "فشل تطبيق ملف ${profile.nameAr}",
                    titleEn = "Failed to apply ${profile.nameEn}"
                )
            }
        } finally {
            _busy.value = false
        }
    }

    fun createProfileFromLive(name: String, desc: String) = runAction(
        loadingAr = "جاري حفظ الملف من الحالة الحية…",
        loadingEn = "Saving profile from live state…",
        detailAr = name,
        detailEn = name
    ) {
        _busy.value = true
        try {
            val created = profileEngine.createCustomFromLive(name, name, desc)
            refreshProfilesAndRules()
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم حفظ الملف الشخصي",
                titleEn = "Profile saved",
                verifiedValue = created.nameEn
            )
        } finally {
            _busy.value = false
        }
    }

    fun deleteCustomProfile(id: String) = runAction(
        loadingAr = "جاري حذف الملف الشخصي…",
        loadingEn = "Deleting profile…"
    ) {
        profileEngine.deleteCustomProfile(id)
        refreshProfilesAndRules()
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم حذف الملف الشخصي",
            titleEn = "Profile deleted"
        )
    }

    fun exportProfileJson(profile: KernelProfile): String = profileEngine.exportProfileJson(profile)

    fun importProfileJson(raw: String) = runAction(
        loadingAr = "جاري استيراد ملف JSON…",
        loadingEn = "Importing profile JSON…"
    ) {
        try {
            val p = profileEngine.importProfileJson(raw)
            refreshProfilesAndRules()
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم استيراد الملف بنجاح",
                titleEn = "Profile imported",
                verifiedValue = p.nameEn
            )
        } catch (t: Throwable) {
            val msg = t.message?.take(48).orEmpty()
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "ملف JSON غير صالح",
                titleEn = "Invalid JSON",
                detailAr = msg,
                detailEn = msg
            )
        }
    }

    fun savePerAppRule(rule: PerAppRule) = runAction(
        loadingAr = "جاري حفظ قاعدة ${rule.appLabel}…",
        loadingEn = "Saving rule for ${rule.appLabel}…"
    ) {
        db.savePerAppRule(rule)
        refreshProfilesAndRules()
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم حفظ قاعدة التطبيق",
            titleEn = "Per-app rule saved",
            verifiedValue = rule.appLabel
        )
    }

    fun deletePerAppRule(pkg: String) = runAction(
        loadingAr = "جاري حذف قاعدة التطبيق…",
        loadingEn = "Deleting per-app rule…"
    ) {
        db.deletePerAppRule(pkg)
        refreshProfilesAndRules()
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم حذف قاعدة التطبيق",
            titleEn = "Per-app rule deleted",
            verifiedValue = pkg.substringAfterLast('.')
        )
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        val prev = prefs.settings.value
        prefs.update(transform)
        val next = prefs.settings.value
        if (prev == next) return
        syncMonitorService()
        if (prev.pollIntervalMs != next.pollIntervalMs && uiVisible) {
            startPolling()
        }
        val (ar, en, valStr) = describeSettingsDiff(prev, next)
        showInstantToast(
            phase = ActionToastPhase.SUCCESS,
            titleAr = ar,
            titleEn = en,
            verifiedValue = valStr
        )
    }

    fun updateAiConfig(transform: (AiConfig) -> AiConfig) {
        val prev = prefs.aiConfig.value
        prefs.updateAiConfig(transform)
        val next = prefs.aiConfig.value
        if (prev == next) return
        syncMonitorService()
        val (ar, en, valStr) = describeAiConfigDiff(prev, next)
        runAction(
            loadingAr = "جاري مزامنة $ar…",
            loadingEn = "Syncing $en…"
        ) {
            val synced = KernelAiBridge.syncConfig(next)
            if (synced) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم تفعيل $ar",
                    titleEn = "$en synced",
                    detailAr = "متزامن مع obsidian_ai",
                    detailEn = "Verified with obsidian_ai",
                    verifiedValue = valStr
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تم حفظ $ar",
                    titleEn = "$en saved",
                    detailAr = "نشط في محرك AI بالتطبيق",
                    detailEn = "Active in userspace AI",
                    verifiedValue = valStr
                )
            }
        }
    }

    private fun syncMonitorService() {
        val s = prefs.settings.value
        val ai = prefs.aiConfig.value
        val needService = s.monitorServiceEnabled || s.chargeGuardEnabled || s.perAppEnabled || ai.enabled
        ObsidianMonitorService.syncState(app, needService)
    }

    fun syncAiToKernelNow() = runAction(
        loadingAr = "جاري مزامنة الذكاء والأوزان مع الكيرنل…",
        loadingEn = "Syncing AI & weights to kernel…"
    ) {
        val okCfg = KernelAiBridge.syncConfig(prefs.aiConfig.value)
        val okW = aiRuntime.syncAggregatedWeightsToKernel()
        if (okCfg || okW) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تمت مزامنة AI مع الكيرنل",
                titleEn = "AI synced to kernel",
                verifiedValue = "/sys/kernel/obsidian_ai"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "وحدة obsidian_ai غير متاحة",
                titleEn = "Kernel AI module not detected",
                detailAr = "محرك MLP داخل التطبيق نشط",
                detailEn = "Userspace MLP active"
            )
        }
    }

    fun setKernelAiOverride(classId: Int) = runAction(
        loadingAr = "جاري ضبط تجاوز فئة AI…",
        loadingEn = "Setting kernel AI override…",
        detailAr = "class=$classId",
        detailEn = "class=$classId"
    ) {
        val ok = KernelAiBridge.setOverrideClass(classId)
        if (ok) {
            val label = if (classId < 0) "Auto" else AiWorkloadClass.fromKernelId(classId).kernelName
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم ضبط تجاوز AI بالكرنل",
                titleEn = "Kernel AI override verified",
                verifiedValue = "$classId ($label)"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.ERROR,
                titleAr = "عقدة AI بالكرنل غير متاحة",
                titleEn = "Kernel AI node unavailable"
            )
        }
    }

    fun triggerAiTestPrompt(workload: AiWorkloadClass) {
        aiRuntime.triggerSimulationPrompt(workload)
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم إرسال إشعار تجربة AI",
            titleEn = "AI prompt notification sent",
            verifiedValue = workload.titleEn
        )
    }

    fun hasUsageAccess(): Boolean = aiRuntime.hasUsageAccessPermission()

    fun applyAiWorkloadManually(workload: AiWorkloadClass) = runAction(
        loadingAr = "جاري تفعيل حزمة ${workload.titleAr} المتكاملة…",
        loadingEn = "Applying AI pack: ${workload.titleEn}…"
    ) {
        val summary = aiRuntime.activateWorkloadManually(workload)
        scheduleCpuRefresh(90L)
        scheduleGpuRefresh(90L)
        scheduleMemoryRefresh(110L)
        scheduleWakelockRefresh(110L)
        scheduleVibrationRefresh(110L)
        scheduleDisplayRefresh(110L)
        scheduleSnapshotRefresh(90L)
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم تفعيل حزمة ${workload.titleAr}",
            titleEn = "AI applied: ${workload.titleEn}",
            detailAr = summary.take(54),
            detailEn = summary.take(54),
            verifiedValue = workload.kernelName.uppercase()
        )
    }

    fun restoreAiBaselineNow() = runAction(
        loadingAr = "جاري إيقاف التعزيز واستعادة الإعدادات الأساسية…",
        loadingEn = "Restoring baseline across subsystems…"
    ) {
        val summary = aiRuntime.exitActiveBoostAndRestore()
        scheduleCpuRefresh(90L)
        scheduleGpuRefresh(90L)
        scheduleMemoryRefresh(110L)
        scheduleWakelockRefresh(110L)
        scheduleVibrationRefresh(110L)
        scheduleDisplayRefresh(110L)
        scheduleSnapshotRefresh(90L)
        if (summary != null) {
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تمت استعادة الإعدادات الأساسية",
                titleEn = "Baseline restored",
                detailAr = summary.take(54),
                detailEn = summary.take(54),
                verifiedValue = "RESTORED"
            )
        } else {
            ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "لا يوجد تعزيز AI نشط حالياً",
                titleEn = "No active AI boost session"
            )
        }
    }

    fun setAiAppPolicy(pkg: String, label: String, policy: AiAppPolicy) = runAction(
        loadingAr = "جاري حفظ سياسة AI لتطبيق $label…",
        loadingEn = "Saving AI policy for $label…"
    ) {
        val existing = db.getAiAppMemory(pkg) ?: AiAppMemoryEntry(pkg, label)
        db.saveAiAppMemory(existing.copy(appLabel = label, policy = policy, lastSeenMs = System.currentTimeMillis()))
        aiRuntime.reloadLogs()
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم تحديث سياسة $label",
            titleEn = "$label policy updated",
            verifiedValue = policy.titleEn
        )
    }

    fun deleteAiAppMemory(pkg: String) = runAction(
        loadingAr = "جاري حذف ذاكرة التطبيق…",
        loadingEn = "Removing app AI memory…"
    ) {
        db.deleteAiAppMemory(pkg)
        aiRuntime.reloadLogs()
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم حذف ذاكرة التطبيق",
            titleEn = "App AI memory deleted",
            verifiedValue = pkg.substringAfterLast('.')
        )
    }

    fun resetAiLearning() = runAction(
        loadingAr = "جاري إعادة تعيين تعلّم AI…",
        loadingEn = "Resetting AI learning & biases…"
    ) {
        aiRuntime.resetLearning()
        KernelAiBridge.syncCalibratedWeights(listOf(0, 0, 0, 0, 0, 0))
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم تصفير تعلّم وأوزان AI",
            titleEn = "AI memory & kernel biases reset"
        )
    }

    fun clearAiHistory() {
        aiRuntime.clearHistory()
        showInstantToast(
            ActionToastPhase.SUCCESS,
            titleAr = "تم مسح سجل قرارات AI",
            titleEn = "AI decision history cleared"
        )
    }

    // --- Reports, Raw Sysfs, Rollback ---

    fun generateReport(reportType: String, title: String) = runAction(
        loadingAr = "جاري إنشاء التقرير الشامل…",
        loadingEn = "Generating system report…",
        detailAr = title,
        detailEn = title,
        timeoutMs = 45_000L
    ) {
        _busy.value = true
        try {
            val snap = app.sampleTelemetryShared(minAgeMs = 0L)
            val integrity = repo.loadObsidianIntegrity()
            val cpu = repo.loadCpuFullState()
            app.recordTelemetrySampleIfDue(snap, true, 0L)
            val samples = db.getTelemetrySamplesSince(System.currentTimeMillis() - 24L * 3_600_000L)
            val wakes = repo.loadTopWakelocks()
            val wlState = _wakelockState.value.takeIf { it.loaded } ?: repo.loadWakelockStudioState()
            val dzState = _androidPowerState.value.takeIf { it.loaded }?.doze
            val batSum = BatteryAnalyticsEngine.computeSummary(samples, snap.deepSleepPct, wakes)
            val dmesg = repo.loadDmesg(350).filter { it.level == "E" || it.level == "W" }
            val saved = reportGenerator.generateAndSave(
                reportType = reportType,
                title = title,
                snapshot = snap,
                integrity = integrity,
                batterySummary = batSum,
                cpuClusters = cpu.clusters,
                dmesgIssues = dmesg,
                auditEntries = RootShell.auditLog.value,
                aiLiveState = aiLiveState.value,
                aiConfig = aiConfig.value,
                learnedAppsCount = aiAppMemories.value.size,
                aiDecisions = aiDecisions.value,
                wakelockState = wlState,
                dozeState = dzState
            )
            refreshReports()
            ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم إنشاء وحفظ التقرير",
                titleEn = "Report generated",
                detailAr = saved.title,
                detailEn = saved.title
            )
        } finally {
            _busy.value = false
        }
    }

    fun shareReport(path: String, mime: String) {
        reportGenerator.shareFile(path, mime)
    }

    fun deleteReport(id: Long) = runAction(
        loadingAr = "جاري حذف التقرير…",
        loadingEn = "Deleting report…"
    ) {
        db.deleteReport(id)
        refreshReports()
        ActionOutcome(
            phase = ActionToastPhase.SUCCESS,
            titleAr = "تم حذف التقرير",
            titleEn = "Report deleted"
        )
    }

    fun rollbackAll() = runAction(
        loadingAr = "جاري التراجع عن كل تعديلات الجلسة…",
        loadingEn = "Rolling back session changes…"
    ) {
        val (okCount, failCount) = RootShell.rollbackAllChanges()
        scheduleCpuRefresh(90L)
        scheduleGpuRefresh(90L)
        scheduleMemoryRefresh(120L)
        scheduleWakelockRefresh(120L)
        scheduleSnapshotRefresh(90L)
        when {
            okCount == 0 && failCount == 0 -> ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "لا توجد تعديلات للتراجع عنها",
                titleEn = "No session changes to roll back"
            )
            failCount == 0 -> ActionOutcome(
                phase = ActionToastPhase.SUCCESS,
                titleAr = "تم التراجع عن تعديلات الجلسة",
                titleEn = "Session rollback verified",
                verifiedValue = "$okCount nodes"
            )
            else -> ActionOutcome(
                phase = ActionToastPhase.WARNING,
                titleAr = "تم التراجع جزئياً ($okCount/${okCount + failCount})",
                titleEn = "Partial rollback ($okCount/${okCount + failCount})"
            )
        }
    }

    suspend fun readRawNodeWithToast(path: String): String {
        val clean = path.trim()
        val shortName = clean.substringAfterLast('/').ifBlank { clean }
        if (clean.isBlank()) {
            showInstantToast(
                ActionToastPhase.WARNING,
                titleAr = "أدخل مسار عقدة صحيحاً",
                titleEn = "Enter a valid node path"
            )
            return ""
        }
        val token = beginAction(
            loadingAr = "جاري قراءة $shortName…",
            loadingEn = "Reading $shortName…",
            detailAr = clean,
            detailEn = clean
        )
        var finished = false
        try {
            val value = try {
                withContext(Dispatchers.IO) { RootShell.readFile(clean) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            val outcome = if (value != null) {
                val preview = value.replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(28).ifBlank { "(empty)" }
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "تمت قراءة $shortName",
                    titleEn = "Read $shortName",
                    verifiedValue = preview
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "تعذّرت قراءة $shortName",
                    titleEn = "Unreadable: $shortName",
                    detailAr = "المسار غير موجود أو بلا صلاحية",
                    detailEn = "Missing node or permission denied"
                )
            }
            finished = true
            finishAction(token, outcome)
            return value ?: "(not found)"
        } finally {
            if (!finished) cleanupCancelledAction(token)
        }
    }

    suspend fun runCustomScript(script: String): String {
        val clean = script.trim()
        if (clean.isBlank()) {
            showInstantToast(
                ActionToastPhase.WARNING,
                titleAr = "أدخل أمراً أو سكربتاً للتنفيذ",
                titleEn = "Enter a command or script to run"
            )
            return ""
        }
        val firstLine = clean.lineSequence().firstOrNull().orEmpty().take(36)
        val token = beginAction(
            loadingAr = "جاري تنفيذ السكربت…",
            loadingEn = "Running root script…",
            detailAr = firstLine,
            detailEn = firstLine
        )
        var finished = false
        try {
            val res = withContext(Dispatchers.IO) { RootShell.execScriptIsolated(script, timeoutMs = 35_000L) }
            val outcome = if (res.code == 0) {
                ActionOutcome(
                    phase = ActionToastPhase.SUCCESS,
                    titleAr = "اكتمل تنفيذ السكربت",
                    titleEn = "Script completed",
                    verifiedValue = "exit=0"
                )
            } else {
                ActionOutcome(
                    phase = ActionToastPhase.ERROR,
                    titleAr = "انتهى السكربت بخطأ",
                    titleEn = "Script exited with error",
                    detailAr = res.stderr.lineSequence().firstOrNull().orEmpty().take(44),
                    detailEn = res.stderr.lineSequence().firstOrNull().orEmpty().take(44),
                    verifiedValue = "exit=${res.code}"
                )
            }
            finished = true
            finishAction(token, outcome)
            return buildString {
                if (res.stdout.isNotBlank()) appendLine(res.stdout)
                if (res.stderr.isNotBlank()) appendLine("[stderr] ${res.stderr}")
                append("[exit=${res.code}]")
            }
        } finally {
            if (!finished) cleanupCancelledAction(token)
        }
    }

    // --- Live ActionToast Engine ---

    fun dismissActionToast() {
        if (_actionToast.value?.phase == ActionToastPhase.LOADING && pendingActions.get() > 0) return
        toastDismissJob?.cancel()
        _actionToast.value = null
    }

    private fun decrementPending(): Int {
        while (true) {
            val cur = pendingActions.get()
            val next = (cur - 1).coerceAtLeast(0)
            if (pendingActions.compareAndSet(cur, next)) return next
        }
    }

    private fun cleanupCancelledAction(token: ActionToken) {
        val rem = decrementPending()
        val cur = _actionToast.value ?: return
        if (cur.id == token.id && rem == 0) {
            _actionToast.value = null
        } else if (cur.phase == ActionToastPhase.LOADING) {
            _actionToast.value = cur.copy(pendingCount = rem)
        } else if (rem == 0) {
            scheduleToastDismiss(cur.id, cur.phase)
        }
    }

    private fun scheduleToastDismiss(id: Long, phase: ActionToastPhase) {
        toastDismissJob?.cancel()
        val delayMs = ActionToastClassifier.dismissDelayMs(phase)
        if (delayMs == Long.MAX_VALUE) return
        toastDismissJob = viewModelScope.launch {
            delay(delayMs)
            val cur = _actionToast.value
            if (cur != null && cur.id == id && cur.phase != ActionToastPhase.LOADING) {
                _actionToast.value = null
            }
        }
    }

    private fun beginAction(
        loadingAr: String,
        loadingEn: String,
        detailAr: String = "",
        detailEn: String = ""
    ): ActionToken {
        toastDismissJob?.cancel()
        val id = actionSeq.incrementAndGet()
        val active = pendingActions.incrementAndGet()
        val now = SystemClock.elapsedRealtime()
        _actionToast.value = ActionToastState(
            id = id,
            phase = ActionToastPhase.LOADING,
            titleAr = loadingAr,
            titleEn = loadingEn,
            detailAr = detailAr,
            detailEn = detailEn,
            pendingCount = active
        )
        return ActionToken(id = id, startedAtMs = now)
    }

    private suspend fun finishAction(token: ActionToken, outcome: ActionOutcome) {
        val elapsed = (SystemClock.elapsedRealtime() - token.startedAtMs).coerceAtLeast(1L)
        val minSpinnerMs = 150L
        try {
            if (elapsed < minSpinnerMs && actionSeq.get() == token.id) {
                delay(minSpinnerMs - elapsed)
            }
        } finally {
            val remaining = decrementPending()
            val latestId = actionSeq.get()
            val cleanVal = outcome.verifiedValue.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
            if (latestId == token.id) {
                _actionToast.value = ActionToastState(
                    id = token.id,
                    phase = outcome.phase,
                    titleAr = outcome.titleAr,
                    titleEn = outcome.titleEn,
                    detailAr = outcome.detailAr,
                    detailEn = outcome.detailEn,
                    verifiedValue = cleanVal,
                    elapsedMs = elapsed,
                    pendingCount = remaining
                )
                if (remaining == 0) {
                    scheduleToastDismiss(token.id, outcome.phase)
                }
            } else {
                val cur = _actionToast.value
                if (cur != null) {
                    when {
                        cur.phase == ActionToastPhase.LOADING && remaining == 0 -> {
                            _actionToast.value = ActionToastState(
                                id = cur.id,
                                phase = outcome.phase,
                                titleAr = outcome.titleAr,
                                titleEn = outcome.titleEn,
                                detailAr = outcome.detailAr,
                                detailEn = outcome.detailEn,
                                verifiedValue = cleanVal,
                                elapsedMs = elapsed,
                                pendingCount = 0
                            )
                            scheduleToastDismiss(cur.id, outcome.phase)
                        }
                        cur.phase == ActionToastPhase.LOADING -> {
                            _actionToast.value = cur.copy(pendingCount = remaining)
                        }
                        outcome.phase == ActionToastPhase.ERROR -> {
                            val errId = actionSeq.incrementAndGet()
                            _actionToast.value = ActionToastState(
                                id = errId,
                                phase = outcome.phase,
                                titleAr = outcome.titleAr,
                                titleEn = outcome.titleEn,
                                detailAr = outcome.detailAr,
                                detailEn = outcome.detailEn,
                                verifiedValue = cleanVal,
                                elapsedMs = elapsed,
                                pendingCount = remaining
                            )
                            if (remaining == 0) scheduleToastDismiss(errId, outcome.phase)
                        }
                        remaining == 0 -> {
                            scheduleToastDismiss(cur.id, cur.phase)
                        }
                    }
                } else {
                    val doneId = actionSeq.incrementAndGet()
                    _actionToast.value = ActionToastState(
                        id = doneId,
                        phase = outcome.phase,
                        titleAr = outcome.titleAr,
                        titleEn = outcome.titleEn,
                        detailAr = outcome.detailAr,
                        detailEn = outcome.detailEn,
                        verifiedValue = cleanVal,
                        elapsedMs = elapsed,
                        pendingCount = remaining
                    )
                    if (remaining == 0) scheduleToastDismiss(doneId, outcome.phase)
                }
            }
        }
    }

    private fun showInstantToast(
        phase: ActionToastPhase,
        titleAr: String,
        titleEn: String,
        detailAr: String = "",
        detailEn: String = "",
        verifiedValue: String = ""
    ) {
        val id = actionSeq.incrementAndGet()
        _actionToast.value = ActionToastState(
            id = id,
            phase = phase,
            titleAr = titleAr,
            titleEn = titleEn,
            detailAr = detailAr,
            detailEn = detailEn,
            verifiedValue = verifiedValue.replace('\n', ' ').trim(),
            elapsedMs = null,
            pendingCount = pendingActions.get()
        )
        scheduleToastDismiss(id, phase)
    }

    private fun runAction(
        loadingAr: String,
        loadingEn: String,
        detailAr: String = "",
        detailEn: String = "",
        timeoutMs: Long = 16_000L,
        optimistic: (() -> Unit)? = null,
        block: suspend () -> ActionOutcome
    ): Job {
        optimistic?.invoke()
        val token = beginAction(loadingAr, loadingEn, detailAr, detailEn)
        return viewModelScope.launch {
            var finished = false
            try {
                val outcome = try {
                    withTimeout(timeoutMs) {
                        withContext(Dispatchers.IO) { block() }
                    }
                } catch (_: TimeoutCancellationException) {
                    ActionOutcome(
                        phase = ActionToastPhase.ERROR,
                        titleAr = "انتهت مهلة التنفيذ",
                        titleEn = "Action timed out",
                        detailAr = "تحقق من صلاحية الروت في KazeSU ثم أعد المحاولة",
                        detailEn = "Check KazeSU root grant and retry"
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    val err = t.message?.take(56).orEmpty().ifBlank { t.javaClass.simpleName }
                    ActionOutcome(
                        phase = ActionToastPhase.ERROR,
                        titleAr = "فشلت العملية",
                        titleEn = "Operation failed",
                        detailAr = err,
                        detailEn = err
                    )
                }
                finished = true
                finishAction(token, outcome)
            } finally {
                if (!finished) cleanupCancelledAction(token)
            }
        }
    }

    private fun latestVerifiedReadback(path: String): String {
        val entry = RootShell.auditLog.value.firstOrNull { it.path == path && it.success } ?: return ""
        return entry.newValue.replace('\n', ' ').replace(Regex("\\s+"), " ").trim().take(28)
    }

    private fun describeSettingsDiff(prev: UserSettings, next: UserSettings): Triple<String, String, String> = when {
        prev.language != next.language -> Triple("تم تحديث اللغة", "Language updated", next.language.code.uppercase())
        prev.themeMode != next.themeMode -> Triple("تم تحديث المظهر", "Theme updated", next.themeMode.code.replace('_', ' '))
        prev.pollIntervalMs != next.pollIntervalMs -> Triple("تم تحديث سرعة القياس", "Poll interval updated", "${next.pollIntervalMs}ms")
        prev.applyOnBoot != next.applyOnBoot -> Triple(
            "التطبيق عند الإقلاع: ${if (next.applyOnBoot) "مُفعّل" else "مُعطّل"}",
            "Apply on boot ${if (next.applyOnBoot) "ON" else "OFF"}",
            if (next.applyOnBoot) "ON" else "OFF"
        )
        prev.bootDelaySeconds != next.bootDelaySeconds -> Triple("تم ضبط تأخير الإقلاع", "Boot delay saved", "${next.bootDelaySeconds}s")
        prev.bootLoopGuardTripped != next.bootLoopGuardTripped -> Triple("تمت إعادة تعيين حماية الإقلاع", "Boot-loop guard reset", "OK")
        prev.monitorServiceEnabled != next.monitorServiceEnabled -> Triple(
            "خدمة المراقبة: ${if (next.monitorServiceEnabled) "مُفعّلة" else "مُعطّلة"}",
            "Monitor service ${if (next.monitorServiceEnabled) "ON" else "OFF"}",
            if (next.monitorServiceEnabled) "ON" else "OFF"
        )
        prev.chargeGuardEnabled != next.chargeGuardEnabled -> Triple(
            "حماية الشحن الذكية: ${if (next.chargeGuardEnabled) "مُفعّلة" else "مُعطّلة"}",
            "Charge guard ${if (next.chargeGuardEnabled) "ON" else "OFF"}",
            if (next.chargeGuardEnabled) "${next.chargeStopPct}%" else "OFF"
        )
        prev.chargeStopPct != next.chargeStopPct -> Triple("تم ضبط إيقاف الشحن", "Charge stop limit saved", "${next.chargeStopPct}%")
        prev.chargeResumePct != next.chargeResumePct -> Triple("تم ضبط استئناف الشحن", "Charge resume saved", "${next.chargeResumePct}%")
        prev.chargeMaxTempC != next.chargeMaxTempC -> Triple("تم ضبط حد حرارة الشحن", "Charge max temp saved", "${next.chargeMaxTempC.toInt()}°C")
        prev.perAppEnabled != next.perAppEnabled -> Triple(
            "قواعد التطبيقات: ${if (next.perAppEnabled) "مُفعّلة" else "مُعطّلة"}",
            "Per-app rules ${if (next.perAppEnabled) "ON" else "OFF"}",
            if (next.perAppEnabled) "ON" else "OFF"
        )
        next.sysfsBookmarks.size > prev.sysfsBookmarks.size -> {
            val added = (next.sysfsBookmarks - prev.sysfsBookmarks).firstOrNull()?.substringAfterLast('/').orEmpty()
            Triple("تمت الإضافة للمفضلة", "Node bookmarked", added)
        }
        next.sysfsBookmarks.size < prev.sysfsBookmarks.size -> Triple("تمت الإزالة من المفضلة", "Bookmark removed", "")
        else -> Triple("تم حفظ الإعدادات", "Settings saved", "")
    }

    private fun describeAiConfigDiff(prev: AiConfig, next: AiConfig): Triple<String, String, String> = when {
        prev.enabled != next.enabled -> Triple("محرك Obsidian AI", "Obsidian AI", if (next.enabled) "ON" else "OFF")
        prev.operatingMode != next.operatingMode -> Triple("وضع تشغيل AI", "AI mode", next.operatingMode.titleEn)
        prev.confidenceThresholdPct != next.confidenceThresholdPct -> Triple("عتبة ثقة AI", "AI confidence", "${next.confidenceThresholdPct}%")
        prev.kernelSampleIntervalMs != next.kernelSampleIntervalMs -> Triple("معدل فحص AI", "AI sample interval", "${next.kernelSampleIntervalMs}ms")
        prev.kernelHysteresisMs != next.kernelHysteresisMs -> Triple("زمن ثبات AI", "AI hysteresis", "${next.kernelHysteresisMs}ms")
        prev.entryHoldSeconds != next.entryHoldSeconds -> Triple("تأخير دخول AI", "AI entry hold", "${next.entryHoldSeconds}s")
        prev.exitRestoreSeconds != next.exitRestoreSeconds -> Triple("زمن استعادة AI", "AI exit restore", "${next.exitRestoreSeconds}s")
        prev.notificationCooldownMinutes != next.notificationCooldownMinutes -> Triple("فترة تهدئة الإشعارات", "Prompt cooldown", "${next.notificationCooldownMinutes}m")
        prev.autoRestoreOnExit != next.autoRestoreOnExit -> Triple("الاستعادة التلقائية عند الخروج", "Auto-restore on exit", if (next.autoRestoreOnExit) "ON" else "OFF")
        prev.showQuietToastInAuto != next.showQuietToastInAuto -> Triple("تنبيه هادئ عند التبديل", "Quiet auto-switch notice", if (next.showQuietToastInAuto) "ON" else "OFF")
        prev.syncWeightsToKernel != next.syncWeightsToKernel -> Triple("مزامنة الأوزان مع الكيرنل", "Kernel weight sync", if (next.syncWeightsToKernel) "ON" else "OFF")
        // Gaming Pack
        prev.gamingProfileId != next.gamingProfileId -> Triple("بروفايل الألعاب", "Gaming profile", next.gamingProfileId)
        prev.gamingInstantBoost != next.gamingInstantBoost -> Triple("دفعة ألعاب فورية", "Gaming instant boost", if (next.gamingInstantBoost) "ON" else "OFF")
        prev.gamingGpuNoNap != next.gamingGpuNoNap -> Triple("GPU No-Nap للألعاب", "Gaming GPU No-Nap", if (next.gamingGpuNoNap) "ON" else "OFF")
        prev.gamingAutoBypassCharge != next.gamingAutoBypassCharge -> Triple("Bypass تلقائي للألعاب", "Gaming auto-bypass", if (next.gamingAutoBypassCharge) "ON" else "OFF")
        prev.gamingStepDownFastCharge != next.gamingStepDownFastCharge -> Triple("تهدئة الشحن السريع بالألعاب", "Gaming cool charge", if (next.gamingStepDownFastCharge) "ON" else "OFF")
        prev.gamingHapticsBoost != next.gamingHapticsBoost -> Triple("اهتزاز 4D للألعاب (AW8624)", "Gaming 4D haptics", if (next.gamingHapticsBoost) "ON" else "OFF")
        prev.gamingDropCaches != next.gamingDropCaches -> Triple("تنظيف الكاش عند اللعب", "Gaming drop caches", if (next.gamingDropCaches) "ON" else "OFF")
        prev.gamingThermalSconfig != next.gamingThermalSconfig -> Triple("حرارة Xiaomi للألعاب", "Xiaomi thermal sconfig", if (next.gamingThermalSconfig) "ON" else "OFF")
        // Heavy Compute Pack
        prev.computeProfileId != next.computeProfileId -> Triple("بروفايل البرمجة والمهام", "Compute profile", next.computeProfileId)
        prev.computeZramCompact != next.computeZramCompact -> Triple("ضغط ZRAM للمهام الثقيلة", "Compute ZRAM compact", if (next.computeZramCompact) "ON" else "OFF")
        prev.computeEnsureMglru != next.computeEnsureMglru -> Triple("MGLRU للمهام الثقيلة", "Compute MGLRU", if (next.computeEnsureMglru) "ON" else "OFF")
        prev.computeStepDownFastCharge != next.computeStepDownFastCharge -> Triple("تهدئة الشحن أثناء المعالجة", "Compute cool charge", if (next.computeStepDownFastCharge) "ON" else "OFF")
        // Media Pack
        prev.mediaPackEnabled != next.mediaPackEnabled -> Triple("حزمة الفيديو والوسائط", "Media & video pack", if (next.mediaPackEnabled) "ON" else "OFF")
        prev.mediaProfileId != next.mediaProfileId -> Triple("بروفايل الوسائط", "Media profile", next.mediaProfileId)
        prev.mediaDcDimming != next.mediaDcDimming -> Triple("مانع الوميض DC للوسائط", "Media DC dimming", if (next.mediaDcDimming) "ON" else "OFF")
        // Thermal Guard
        prev.thermalGuardEnabled != next.thermalGuardEnabled -> Triple("الحماية الحرارية التنبؤية", "Thermal guard", if (next.thermalGuardEnabled) "ON" else "OFF")
        prev.thermalTempTriggerC != next.thermalTempTriggerC -> Triple("حد حرارة الحماية", "Thermal trigger", "${next.thermalTempTriggerC.toInt()}°C")
        prev.thermalSlopeTriggerCPerMin != next.thermalSlopeTriggerCPerMin -> Triple("معدل صعود الحرارة", "Thermal slope trigger", "+${"%.1f".format(next.thermalSlopeTriggerCPerMin)}°C/m")
        prev.thermalPauseCharging != next.thermalPauseCharging -> Triple("إيقاف الشحن عند السخونة", "Thermal pause charge", if (next.thermalPauseCharging) "ON" else "OFF")
        prev.thermalStepDownFastCharge != next.thermalStepDownFastCharge -> Triple("تهدئة FastChargePro عند السخونة", "Thermal FastCharge step-down", if (next.thermalStepDownFastCharge) "ON" else "OFF")
        prev.thermalFallbackProfileId != next.thermalFallbackProfileId -> Triple("بروفايل التبريد الحراري", "Thermal fallback profile", next.thermalFallbackProfileId)
        // Low Battery, Night Quiet & WakelockPro
        prev.lowBatteryGuardEnabled != next.lowBatteryGuardEnabled -> Triple("حماية انخفاض البطارية", "Low battery guard", if (next.lowBatteryGuardEnabled) "ON" else "OFF")
        prev.lowBatteryThresholdPct != next.lowBatteryThresholdPct -> Triple("حد البطارية المنخفضة", "Low battery threshold", "${next.lowBatteryThresholdPct}%")
        prev.lowBatteryProfileId != next.lowBatteryProfileId -> Triple("بروفايل توفير البطارية", "Low battery profile", next.lowBatteryProfileId)
        prev.lowBatteryWakelockBoost != next.lowBatteryWakelockBoost -> Triple("دمج WakelockPro عند الانخفاض", "Low battery WakelockPro", if (next.lowBatteryWakelockBoost) "ON" else "OFF")
        prev.nightCoolCharging != next.nightCoolCharging -> Triple("الشحن الليلي البارد", "Night cool charging", if (next.nightCoolCharging) "ON" else "OFF")
        prev.nightWakelockBoost != next.nightWakelockBoost -> Triple("حماية WakelockPro الليلية", "Night WakelockPro saver", if (next.nightWakelockBoost) "ON" else "OFF")
        prev.nightDcDimming != next.nightDcDimming -> Triple("مانع الوميض الليلي DC", "Night DC dimming", if (next.nightDcDimming) "ON" else "OFF")
        // Schedules
        prev.nightQuietWindow != next.nightQuietWindow -> Triple("نافذة الهدوء الليلي", "Night Quiet schedule", if (next.nightQuietWindow.enabled) "${next.nightQuietWindow.startHour}:00-${next.nightQuietWindow.endHour}:00" else "OFF")
        prev.workCodingWindow != next.workCodingWindow -> Triple("ساعات العمل والبرمجة", "Work/Dev schedule", if (next.workCodingWindow.enabled) "${next.workCodingWindow.startHour}:00-${next.workCodingWindow.endHour}:00" else "OFF")
        prev.gamingPrimeWindow != next.gamingPrimeWindow -> Triple("ساعات الألعاب المسائية", "Gaming Prime schedule", if (next.gamingPrimeWindow.enabled) "${next.gamingPrimeWindow.startHour}:00-${next.gamingPrimeWindow.endHour}:00" else "OFF")
        else -> Triple("إعدادات AI", "AI setting", "")
    }

    fun notify(msg: String) {
        _toast.tryEmit(msg)
        showInstantToast(
            phase = ActionToastClassifier.classifyLegacyMessage(msg),
            titleAr = msg,
            titleEn = msg
        )
    }
}

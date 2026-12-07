package com.abdoelbanaa.obsidianstudio.ui

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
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
import com.abdoelbanaa.obsidianstudio.core.model.*
import com.abdoelbanaa.obsidianstudio.core.root.RootDiagnostics
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import com.abdoelbanaa.obsidianstudio.service.ObsidianMonitorService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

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

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    private var pollingJob: Job? = null
    @Volatile
    private var uiVisible: Boolean = false

    init {
        viewModelScope.launch {
            val ok = RootShell.probeRoot(forceReconnect = false)
            if (ok) {
                KernelAiBridge.syncConfig(prefs.aiConfig.value)
                reconcileSavedVibrationIfNeeded()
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
        if (!RootShell.rootGranted.value) {
            val ok = RootShell.probeRoot(forceReconnect = true)
            if (ok) {
                app.telemetryReader.invalidateStaticCache()
                KernelAiBridge.syncConfig(prefs.aiConfig.value)
                app.sampleTelemetryShared(minAgeMs = 0L)
                reconcileSavedVibrationIfNeeded()
                refreshAllSubsystems()
                notify("Root connected (UID=0 · ${RootShell.diagnostics.value.strategy})")
            }
        } else {
            reconcileSavedVibrationIfNeeded()
        }
    }

    fun requestRootAgain() = viewModelScope.launch {
        val ok = RootShell.probeRoot(forceReconnect = true)
        if (ok) {
            app.telemetryReader.invalidateStaticCache()
            KernelAiBridge.syncConfig(prefs.aiConfig.value)
            app.sampleTelemetryShared(minAgeMs = 0L)
            reconcileSavedVibrationIfNeeded()
            refreshAllSubsystems()
            val d = RootShell.diagnostics.value
            notify("Root active (UID=${d.uid} · ${d.strategy})")
        } else {
            notify("Root denied — enable Obsidian Studio in KazeSU Manager, then retry")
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
    }

    // --- Loaders (all 1-roundtrip batched under Dispatchers.IO!) ---

    fun refreshCpu() = viewModelScope.launch { _cpuState.value = repo.loadCpuFullState() }
    fun refreshGpu() = viewModelScope.launch { _gpuState.value = repo.loadGpuDevfreqState() }
    fun refreshMemory() = viewModelScope.launch { _memState.value = repo.loadMemoryZramState() }
    fun refreshDisplay() = viewModelScope.launch { _displayState.value = repo.loadDisplayState() }
    fun refreshVibration() = viewModelScope.launch {
        val prev = _vibrationState.value
        val fresh = repo.loadVibrationState()
        _vibrationState.value = fresh.copy(
            measuredF0Hz = prev.measuredF0Hz,
            measuredLraOhm = prev.measuredLraOhm,
            measuredVbatMv = prev.measuredVbatMv
        )
    }
    fun refreshStorageNetwork() = viewModelScope.launch { _storageNet.value = repo.loadStorageNetworkState() }
    fun refreshThermal() = viewModelScope.launch { _thermalState.value = repo.loadThermalFullState() }
    fun refreshIntegrity() = viewModelScope.launch { _integrityState.value = repo.loadObsidianIntegrity() }
    fun refreshDmesg() = viewModelScope.launch { _dmesgLines.value = repo.loadDmesg(350) }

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

    // --- CPU Mutations (with instant optimistic UI + fast 1-call refresh) ---

    fun setGovernor(policyId: Int, governor: String) = viewModelScope.launch {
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
        val ok = repo.setClusterGovernor(policyId, governor)
        refreshCpu()
        notify(if (ok) "policy$policyId → $governor" else "Failed to set governor $governor")
    }

    fun setClusterFreq(policyId: Int, minKhz: Int? = null, maxKhz: Int? = null) = viewModelScope.launch {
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
        val ok = repo.setClusterFreqBounds(policyId, minKhz, maxKhz)
        refreshCpu()
        notify(if (ok) "Frequency updated (policy$policyId)" else "Failed to update frequency")
    }

    fun setGovernorParam(policyId: Int, governor: String, param: String, value: String) = viewModelScope.launch {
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
        val ok = repo.setGovernorParam(policyId, governor, param, value)
        refreshCpu()
        notify(if (ok) "$governor/$param = $value" else "Failed: $governor/$param")
    }

    fun setCoreOnline(cpuId: Int, online: Boolean) = viewModelScope.launch {
        if (cpuId == 0) {
            notify("CPU 0 cannot be offlined")
            return@launch
        }
        _cpuState.update { st ->
            val next = LinkedHashMap(st.coreOnline)
            next[cpuId] = online
            st.copy(coreOnline = next)
        }
        val ok = RootShell.writeNode("${KernelPaths.CPU_ROOT}/cpu$cpuId/online", if (online) "1" else "0", label = "CPU$cpuId online")
        refreshCpu()
        notify(if (ok) "CPU $cpuId ${if (online) "ON" else "OFF"}" else "Failed to toggle CPU $cpuId")
    }

    fun writeKernelNode(path: String, value: String, label: String = "", onDone: (() -> Unit)? = null) = viewModelScope.launch {
        val ok = RootShell.writeNode(path, value, label = label)
        onDone?.invoke()
        notify(if (ok) "${label.ifBlank { path.substringAfterLast('/') }} = $value" else "Write failed: $path")
    }

    fun setLpmDeepSleepEnabled(enabled: Boolean) = viewModelScope.launch {
        _cpuState.update { it.copy(lpmDeepSleepEnabled = enabled) }
        app.updateSnapshotOptimistic { it.copy(lpmDeepSleepEnabled = enabled) }
        val raw = if (enabled) "N" else "Y"
        val ok = RootShell.writeNode(KernelPaths.LPM_SLEEP_DISABLED, raw, label = "LPM sleep_disabled")
        refreshCpu()
        notify(
            if (ok) "LPM Deep Sleep (C3/C4) ${if (enabled) "ENABLED" else "DISABLED"}"
            else "Failed to toggle LPM Deep Sleep"
        )
    }

    fun setAdrenoIdlerActive(enabled: Boolean) = viewModelScope.launch {
        _gpuState.update { it.copy(adrenoIdlerActive = enabled) }
        app.updateSnapshotOptimistic { it.copy(adrenoIdlerActive = enabled) }
        val ok = RootShell.writeNode(KernelPaths.ADRENO_IDLER_ACTIVE, if (enabled) "Y" else "N", label = "Adreno Idler Active")
        refreshGpu()
        notify(if (ok) "Adreno Idler ${if (enabled) "ON" else "OFF"}" else "Failed to toggle Adreno Idler")
    }

    fun applyAdrenoIdlerPreset(
        label: String,
        active: Boolean,
        downDiff: Int,
        idleWait: Int,
        workload: Long
    ) = viewModelScope.launch {
        _gpuState.update {
            it.copy(
                adrenoIdlerActive = active,
                adrenoIdlerDownDiff = downDiff,
                adrenoIdlerIdleWait = idleWait,
                adrenoIdlerWorkload = workload
            )
        }
        app.updateSnapshotOptimistic { it.copy(adrenoIdlerActive = active) }
        val ok = repo.applyAdrenoIdlerPreset(active, downDiff, idleWait, workload)
        refreshGpu()
        notify(if (ok) "Adreno Idler → $label" else "Failed to apply Adreno Idler preset")
    }

    // --- Memory & ZRAM ---

    fun applyZramConfig(sizeMb: Int, algorithm: String) = viewModelScope.launch {
        _busy.value = true
        val ok = repo.reconfigureZram(sizeMb, algorithm)
        refreshMemory()
        _busy.value = false
        notify(if (ok) "ZRAM reconfigured: ${sizeMb}MB ($algorithm)" else "ZRAM reconfiguration failed")
    }

    fun compactZram() = viewModelScope.launch {
        val ok = repo.compactZram()
        refreshMemory()
        notify(if (ok) "ZRAM compacted" else "ZRAM compact failed")
    }

    fun dropCaches() = viewModelScope.launch {
        val ok = repo.dropCaches(3)
        refreshMemory()
        notify(if (ok) "Page/dentry/inode caches dropped" else "Failed to drop caches")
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

    fun applyKcalPreset(r: Int, g: Int, b: Int, sat: Int, value: Int, cont: Int, hue: Int, minVal: Int = 35) =
        viewModelScope.launch {
            val cr = r.coerceIn(20, 256)
            val cg = g.coerceIn(20, 256)
            val cb = b.coerceIn(20, 256)
            val cs = sat.coerceIn(128, 383)
            val cv = value.coerceIn(128, 383)
            val cc = cont.coerceIn(128, 383)
            val ch = hue.coerceIn(0, 1536)
            val cm = minVal.coerceIn(20, 200)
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
            val root = KernelPaths.KCAL_ROOT
            RootShell.writeBatch(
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
            refreshDisplay()
            notify("KCAL calibration applied & saved")
        }

    fun setKcalEnabled(enabled: Boolean) = viewModelScope.launch {
        _displayState.update { it.copy(kcalEnabled = enabled) }
        persistDisplayChange { it.copy(kcalEnabled = enabled) }
        val ok = RootShell.writeNode("${KernelPaths.KCAL_ROOT}/kcal_enable", if (enabled) "1" else "0", "KCAL Enable")
        refreshDisplay()
        notify(if (ok) "KCAL ${if (enabled) "ON" else "OFF"}" else "Failed to toggle KCAL")
    }

    fun setAntiFlickerDc(enabled: Boolean) = viewModelScope.launch {
        val dc = if (enabled) 1 else 0
        _displayState.update { it.copy(antiFlickerDc = dc) }
        persistDisplayChange { it.copy(antiFlickerDc = dc) }
        val ok = RootShell.writeNode("${KernelPaths.ANTI_FLICKER_ROOT}/dc", dc.toString(), "Anti-Flicker DC")
        refreshDisplay()
        notify(if (ok) "DC Dimming ${if (enabled) "ON" else "OFF"}" else "Failed to update DC Dimming")
    }

    fun setAntiFlickerMode(mode: Int) = viewModelScope.launch {
        _displayState.update { it.copy(antiFlickerMode = mode) }
        persistDisplayChange { it.copy(antiFlickerMode = mode) }
        val ok = RootShell.writeNode("${KernelPaths.ANTI_FLICKER_ROOT}/mode", mode.toString(), "Anti-Flicker Mode")
        refreshDisplay()
        notify(if (ok) "Anti-Flicker Mode = $mode" else "Failed to set Anti-Flicker Mode")
    }

    fun setAntiFlickerThreshold(threshold: Int) = viewModelScope.launch {
        _displayState.update { it.copy(antiFlickerThreshold = threshold) }
        persistDisplayChange { it.copy(antiFlickerThreshold = threshold) }
        val ok = RootShell.writeNode("${KernelPaths.ANTI_FLICKER_ROOT}/threshold", threshold.toString(), "Anti-Flicker Threshold")
        refreshDisplay()
        notify(if (ok) "Anti-Flicker Threshold = $threshold" else "Failed to set Threshold")
    }

    fun setDisplayApplyOnBoot(enabled: Boolean) {
        if (enabled && !prefs.displayConfig.value.hasCustomSaved) {
            persistDisplayChange { it.copy(applyOnBoot = true) }
        } else {
            prefs.updateDisplayConfig { it.copy(applyOnBoot = enabled) }
        }
    }

    fun saveAndApplyDisplayNow() = viewModelScope.launch {
        val saved = persistDisplayChange { it }
        val (applied, _) = repo.applyDisplayConfig(saved)
        refreshDisplay()
        notify(if (applied > 0) "Display settings saved & applied ($applied knobs)" else "Display settings saved")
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

    fun setVibrationUlevel(rawUlevel: Int) = viewModelScope.launch {
        val clamped = KernelParsers.clampUlevel(rawUlevel)
        val pct = KernelParsers.ulevelToPercent(clamped)
        _vibrationState.update { it.copy(ulevel = clamped) }
        persistVibrationChange { it.copy(ulevel = clamped) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/ulevel", clamped.toString(), "AW8624 ulevel ($pct%)")
        } else false
        refreshVibration()
        notify(if (ok) "Master strength saved: $pct% ($clamped/128)" else "Saved ($pct%) — kernel node write failed")
    }

    fun setVibrationGain(rawGain: Int) = viewModelScope.launch {
        val clamped = KernelParsers.clampGain(rawGain)
        val pct = KernelParsers.gainToPercent(clamped)
        _vibrationState.update { it.copy(gain = clamped) }
        persistVibrationChange { it.copy(gain = clamped) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            val gOk = RootShell.writeNode("$path/gain", clamped.toString(), "AW8624 gain ($pct%)")
            // Re-assert ulevel so AW8624_REG_DATDBG stays scaled accurately
            if (gOk && _vibrationState.value.hasUlevel) {
                RootShell.writeNode("$path/ulevel", prefs.vibrationConfig.value.ulevel.toString(), "AW8624 ulevel sync", recordAudit = false)
            }
            gOk
        } else false
        refreshVibration()
        notify(if (ok) "Continuous gain saved: $pct% ($clamped/255)" else "Saved ($pct%) — kernel node write failed")
    }

    fun setVibrationVbatComp(enabled: Boolean) = viewModelScope.launch {
        _vibrationState.update { it.copy(ramVbatComp = enabled) }
        persistVibrationChange { it.copy(ramVbatComp = enabled) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/ram_vbat_comp", if (enabled) "1" else "0", "AW8624 ram_vbat_comp")
        } else false
        refreshVibration()
        notify(if (ok) "VBAT compensation ${if (enabled) "ON" else "OFF"} (saved)" else "Saved — kernel write failed")
    }

    fun setVibrationMotorProtect(enabled: Boolean) = viewModelScope.launch {
        _vibrationState.update { it.copy(motorProtectEnabled = enabled) }
        persistVibrationChange { it.copy(motorProtectEnabled = enabled) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/prctmode", if (enabled) "1 0" else "0 0", "AW8624 motor protect")
        } else false
        refreshVibration()
        notify(if (ok) "Motor protection ${if (enabled) "ON" else "OFF"} (saved)" else "Saved — kernel write failed")
    }

    fun setVibrationBrakeCycles(cycles: Int) = viewModelScope.launch {
        val clamped = KernelParsers.clampBrakeCycles(cycles)
        _vibrationState.update { it.copy(contNumBrk = clamped) }
        persistVibrationChange { it.copy(contNumBrk = clamped) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/cont_num_brk", clamped.toString(), "AW8624 brake cycles")
        } else false
        refreshVibration()
        notify(if (ok) "Auto-brake cycles = $clamped (saved)" else "Saved — kernel write failed")
    }

    fun setVibrationContDrv(drvLvl: Int, drvLvlOv: Int) = viewModelScope.launch {
        val lvl = KernelParsers.clampContDrv(drvLvl)
        val ov = KernelParsers.clampContDrv(drvLvlOv)
        _vibrationState.update { it.copy(contDrvLvl = lvl, contDrvLvlOv = ov) }
        persistVibrationChange { it.copy(contDrvLvl = lvl, contDrvLvlOv = ov) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/cont_drv", "$lvl $ov", "AW8624 cont_drv")
        } else false
        refreshVibration()
        notify(if (ok) "Drive level $lvl / OD $ov (saved)" else "Saved — kernel write failed")
    }

    fun setVibrationWaveformIndex(index: Int) = viewModelScope.launch {
        val clamped = index.coerceIn(1, 10)
        _vibrationState.update { it.copy(waveformIndex = clamped) }
        persistVibrationChange { it.copy(waveformIndex = clamped) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/index", clamped.toString(), "AW8624 waveform index")
        } else false
        refreshVibration()
        notify(if (ok) "Waveform slot #$clamped (saved)" else "Saved — kernel write failed")
    }

    fun setVibrationActivateMode(mode: Int) = viewModelScope.launch {
        val clamped = mode.coerceIn(0, 3)
        _vibrationState.update { it.copy(activateMode = clamped) }
        persistVibrationChange { it.copy(activateMode = clamped) }
        val path = ensureHapticPath()
        val ok = if (path.isNotBlank()) {
            RootShell.writeNode("$path/activate_mode", clamped.toString(), "AW8624 activate_mode")
        } else false
        refreshVibration()
        notify(if (ok) "Activate mode = $clamped (saved)" else "Saved — kernel write failed")
    }

    fun setSystemVibrationToggle(key: String, enabled: Boolean) = viewModelScope.launch {
        val v = if (enabled) 1 else 0
        fun updateSys(s: SystemVibrationState): SystemVibrationState = when (key) {
            "vibrate_on" -> s.copy(vibrateOn = enabled)
            "haptic_feedback_enabled" -> s.copy(hapticFeedbackEnabled = enabled)
            "keyboard_vibration_enabled" -> s.copy(keyboardVibrationEnabled = enabled)
            else -> s
        }
        _vibrationState.update { it.copy(system = updateSys(it.system)) }
        persistVibrationChange { it.copy(system = updateSys(it.system)) }
        val ok = repo.setSystemVibrationSetting(key, v)
        notify(if (ok) "$key = ${if (enabled) "ON" else "OFF"} (saved)" else "Failed to update $key")
    }

    fun setSystemVibrationIntensity(key: String, level: Int) = viewModelScope.launch {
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
        _vibrationState.update { it.copy(system = updateSys(it.system)) }
        persistVibrationChange { it.copy(system = updateSys(it.system)) }
        val ok = repo.setSystemVibrationSetting(key, clamped)
        notify(if (ok) "Saved intensity = $clamped/3" else "Failed to save system intensity")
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
    }

    fun applyVibrationPreset(preset: VibrationPreset) = viewModelScope.launch {
        _busy.value = true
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
        val res = repo.applyVibrationConfig(saved, knownPath = _vibrationState.value.path, includeSystem = true)
        refreshVibration()
        _busy.value = false
        testAndroidHapticEffect(AndroidHapticTestKind.CLICK, silentToast = true)
        notify(
            if (res.ok) "${preset.nameEn} applied & saved (${res.hwApplied} hw nodes)"
            else "${preset.nameEn} saved (check root grant for kernel writes)"
        )
    }

    fun saveAndApplyVibrationNow() = viewModelScope.launch {
        _busy.value = true
        val saved = persistVibrationChange(presetId = prefs.vibrationConfig.value.activePresetId) { it }
        val res = repo.applyVibrationConfig(saved, knownPath = _vibrationState.value.path, includeSystem = true)
        refreshVibration()
        _busy.value = false
        notify(
            if (res.ok) "Vibration config saved & verified (${res.hwApplied} hw nodes)"
            else "Config saved locally (kernel write failed — check root)"
        )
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
        notify("Saved custom preset: $clean")
    }

    fun deleteCustomVibrationPreset(id: String) {
        prefs.deleteCustomVibrationPreset(id)
        notify("Preset deleted")
    }

    fun testHardwareHapticPulse(durationMs: Int) = viewModelScope.launch {
        val path = ensureHapticPath()
        val ok = repo.triggerHardwareHapticTest(path, durationMs)
        notify(if (ok) "AW8624 pulse (${durationMs}ms)" else "Hardware haptic node unavailable")
    }

    @Suppress("DEPRECATION")
    fun testAndroidHapticEffect(kind: AndroidHapticTestKind, silentToast: Boolean = false) {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib == null || !vib.hasVibrator()) {
            if (!silentToast) notify("Android Vibrator service unavailable")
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
        if (!silentToast) notify("Tested: ${kind.name.lowercase().replace('_', ' ')}")
    }

    fun runVibrationDiagnostic(type: VibrationDiagType) = viewModelScope.launch {
        _busy.value = true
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
        refreshVibration()
        _busy.value = false
        val msg = when {
            !res.success -> "Diagnostic failed (${res.rawOutput.ifBlank { "check root" }})"
            type == VibrationDiagType.MEASURE_F0 && res.measuredF0Hz != null -> "Resonant F0: ${String.format(java.util.Locale.US, "%.1f", res.measuredF0Hz)} Hz"
            type == VibrationDiagType.CALIBRATE_F0 -> "F0 calibration complete (trim: ${res.rawOutput.ifBlank { "OK" }})"
            type == VibrationDiagType.MEASURE_LRA && res.measuredLraOhm != null -> "LRA Coil: ${String.format(java.util.Locale.US, "%.2f", res.measuredLraOhm)} Ω"
            type == VibrationDiagType.MEASURE_VBAT && res.measuredVbatMv != null -> "Chip VBAT: ${res.measuredVbatMv} mV"
            else -> res.rawOutput.ifBlank { "Diagnostic complete" }
        }
        notify(msg)
    }

    // --- Storage / Battery ---

    fun runFstrim() = viewModelScope.launch {
        _busy.value = true
        val out = repo.runFstrim()
        _busy.value = false
        notify(out.lines().firstOrNull().orEmpty().ifBlank { "FSTRIM complete" })
    }

    fun toggleChargeBypass(suspend: Boolean) = viewModelScope.launch {
        val ok = repo.setChargeBypass(suspend)
        if (ok) {
            app.updateSnapshotOptimistic { it.copy(chargingSuspended = suspend) }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify(if (suspend) "Charge Bypass ON (USBIN powering device)" else "Charging Resumed")
        } else {
            notify("Charge bypass failed (check root grant in KazeSU)")
        }
    }

    fun setMaxChargeCurrent(ma: Int) = viewModelScope.launch {
        val ok = repo.setMaxChargeCurrentMa(ma)
        if (ok) {
            app.updateSnapshotOptimistic {
                it.copy(
                    maxChargeCurrentMa = ma,
                    chargingTruth = it.chargingTruth.copy(customFccMa = if (ma >= 1000 || ma == 0) ma else it.chargingTruth.customFccMa)
                )
            }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify(if (ma == 0) "Max charge current: Auto" else "Max charge current: ${ma}mA")
        } else {
            notify("Charge current limit failed or unsupported")
        }
    }

    fun setFastChargeMode(mode: Int) = viewModelScope.launch {
        val clamped = mode.coerceIn(0, 2)
        val ok = repo.setFastChargeMode(clamped)
        if (ok) {
            prefs.updateFastChargeConfig { it.copy(mode = clamped, hasCustomSaved = true) }
            app.updateSnapshotOptimistic {
                it.copy(chargingTruth = it.chargingTruth.copy(mode = clamped))
            }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            val msg = when (clamped) {
                2 -> "Max Turbo Fast Charge ON (Critical guards active)"
                1 -> "Fast Charge ON (All chargers unlocked)"
                else -> "Stock Charging Mode restored"
            }
            notify(msg)
        } else {
            notify("Obsidian Fast-Charge kernel interface not found (flash updated kernel)")
        }
    }

    fun setTrueChargeEnabled(enabled: Boolean) = viewModelScope.launch {
        val ok = repo.setTrueChargeEnabled(enabled)
        if (ok) {
            prefs.updateFastChargeConfig { it.copy(trueChargeEnabled = enabled, hasCustomSaved = true) }
            app.updateSnapshotOptimistic {
                it.copy(chargingTruth = it.chargingTruth.copy(trueChargeEnabled = enabled))
            }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify(if (enabled) "True-Charge 100% ON (Real CV saturation)" else "True-Charge OFF (Stock FFC cutoff)")
        } else {
            notify("True-Charge toggle failed (check kernel / root)")
        }
    }

    fun setUsbFastCharge(enabled: Boolean) = viewModelScope.launch {
        val ok = repo.setUsbFastCharge(enabled)
        if (ok) {
            prefs.updateFastChargeConfig { it.copy(usbFastCharge = enabled, hasCustomSaved = true) }
            app.updateSnapshotOptimistic {
                it.copy(chargingTruth = it.chargingTruth.copy(usbFastCharge = enabled))
            }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify(if (enabled) "USB/PC Fast Charge ON (AICL guarded)" else "USB/PC Fast Charge OFF (500mA)")
        } else {
            notify("USB Fast Charge toggle failed (check kernel / root)")
        }
    }

    fun setCustomFccMa(ma: Int) = viewModelScope.launch {
        val target = if (ma <= 0) 0 else ma.coerceIn(1000, 6000)
        val ok = repo.setCustomFccMa(target)
        if (ok) {
            prefs.updateFastChargeConfig { it.copy(customFccMa = target, hasCustomSaved = true) }
            app.updateSnapshotOptimistic {
                it.copy(chargingTruth = it.chargingTruth.copy(customFccMa = target))
            }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify(if (target == 0) "FCC Ceiling: Auto (Board Max)" else "FCC Ceiling: ${target} mA")
        } else {
            notify("Custom FCC update failed")
        }
    }

    fun setFastChargeCritTempC(tempC: Int) = viewModelScope.launch {
        val clamped = tempC.coerceIn(44, 50)
        val ok = repo.setFastChargeCritTempC(clamped)
        if (ok) {
            prefs.updateFastChargeConfig { it.copy(critTempC = clamped, hasCustomSaved = true) }
            app.updateSnapshotOptimistic {
                it.copy(chargingTruth = it.chargingTruth.copy(critTempC = clamped, softTempC = clamped - 1))
            }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify("Critical Temp Guard: ${clamped - 1}°C soft / ${clamped}°C stop")
        } else {
            notify("Critical temp update failed")
        }
    }

    fun setFastChargeApplyOnBoot(enabled: Boolean) {
        prefs.updateFastChargeConfig { it.copy(applyOnBoot = enabled, hasCustomSaved = true) }
        notify(if (enabled) "Fast Charge Apply-on-Boot ON" else "Fast Charge Apply-on-Boot OFF")
    }

    fun triggerGamingBoost() = viewModelScope.launch {
        val ok0 = repo.setGovernorParam(0, "gaming", "boost", "1")
        val ok6 = repo.setGovernorParam(6, "gaming", "boost", "1")
        notify(if (ok0 || ok6) "Gaming instant boost triggered!" else "Switch to 'gaming' governor first")
    }

    // --- Profiles & Automation ---

    fun applyProfile(profile: KernelProfile) = viewModelScope.launch {
        _busy.value = true
        val (applied, failed) = profileEngine.applyProfile(profile)
        refreshCpu()
        refreshGpu()
        refreshMemory()
        app.sampleTelemetryShared(minAgeMs = 0L)
        _busy.value = false
        notify("${profile.nameEn}: $applied applied" + if (failed > 0) " ($failed skipped)" else "")
    }

    fun createProfileFromLive(name: String, desc: String) = viewModelScope.launch {
        _busy.value = true
        val created = profileEngine.createCustomFromLive(name, name, desc)
        refreshProfilesAndRules()
        _busy.value = false
        notify("Saved profile: ${created.nameEn}")
    }

    fun deleteCustomProfile(id: String) = viewModelScope.launch(Dispatchers.IO) {
        profileEngine.deleteCustomProfile(id)
        refreshProfilesAndRules()
        notify("Profile deleted")
    }

    fun exportProfileJson(profile: KernelProfile): String = profileEngine.exportProfileJson(profile)

    fun importProfileJson(raw: String) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val p = profileEngine.importProfileJson(raw)
            refreshProfilesAndRules()
            notify("Imported: ${p.nameEn}")
        } catch (t: Throwable) {
            notify("Invalid JSON: ${t.message}")
        }
    }

    fun savePerAppRule(rule: PerAppRule) = viewModelScope.launch(Dispatchers.IO) {
        db.savePerAppRule(rule)
        refreshProfilesAndRules()
        notify("Rule saved for ${rule.appLabel}")
    }

    fun deletePerAppRule(pkg: String) = viewModelScope.launch(Dispatchers.IO) {
        db.deletePerAppRule(pkg)
        refreshProfilesAndRules()
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        prefs.update(transform)
        syncMonitorService()
    }

    fun updateAiConfig(transform: (AiConfig) -> AiConfig) {
        prefs.updateAiConfig(transform)
        syncMonitorService()
        viewModelScope.launch {
            KernelAiBridge.syncConfig(prefs.aiConfig.value)
        }
    }

    private fun syncMonitorService() {
        val s = prefs.settings.value
        val ai = prefs.aiConfig.value
        val needService = s.monitorServiceEnabled || s.chargeGuardEnabled || s.perAppEnabled || ai.enabled
        ObsidianMonitorService.syncState(app, needService)
    }

    fun syncAiToKernelNow() = viewModelScope.launch {
        val okCfg = KernelAiBridge.syncConfig(prefs.aiConfig.value)
        val okW = aiRuntime.syncAggregatedWeightsToKernel()
        notify(if (okCfg || okW) "Synced AI config & weights to /sys/kernel/obsidian_ai/" else "Kernel AI module not detected (userspace MLP active)")
    }

    fun setKernelAiOverride(classId: Int) = viewModelScope.launch {
        val ok = KernelAiBridge.setOverrideClass(classId)
        notify(if (ok) "Kernel AI override = $classId" else "Kernel AI node unavailable")
    }

    fun triggerAiTestPrompt(workload: AiWorkloadClass) {
        aiRuntime.triggerSimulationPrompt(workload)
        notify("Sent interactive AI prompt notification (${workload.titleEn})")
    }

    fun applyAiWorkloadManually(workload: AiWorkloadClass) = viewModelScope.launch {
        val summary = aiRuntime.applyWorkloadPack(workload)
        refreshCpu()
        refreshGpu()
        app.sampleTelemetryShared(minAgeMs = 0L)
        notify("Obsidian AI applied: $summary")
    }

    fun setAiAppPolicy(pkg: String, label: String, policy: AiAppPolicy) = viewModelScope.launch(Dispatchers.IO) {
        val existing = db.getAiAppMemory(pkg) ?: AiAppMemoryEntry(pkg, label)
        db.saveAiAppMemory(existing.copy(appLabel = label, policy = policy, lastSeenMs = System.currentTimeMillis()))
        aiRuntime.reloadLogs()
        notify("$label → ${policy.titleEn}")
    }

    fun deleteAiAppMemory(pkg: String) = viewModelScope.launch(Dispatchers.IO) {
        db.deleteAiAppMemory(pkg)
        aiRuntime.reloadLogs()
    }

    fun resetAiLearning() = viewModelScope.launch {
        aiRuntime.resetLearning()
        KernelAiBridge.syncCalibratedWeights(listOf(0, 0, 0, 0, 0, 0))
        notify("AI learned app memory & kernel biases reset")
    }

    fun clearAiHistory() {
        aiRuntime.clearHistory()
        notify("AI discovery history cleared")
    }

    // --- Reports, Raw Sysfs, Rollback ---

    fun generateReport(reportType: String, title: String) = viewModelScope.launch(Dispatchers.IO) {
        _busy.value = true
        try {
            val snap = app.sampleTelemetryShared(minAgeMs = 0L)
            val integrity = repo.loadObsidianIntegrity()
            val cpu = repo.loadCpuFullState()
            app.recordTelemetrySampleIfDue(snap, true, 0L)
            val samples = db.getTelemetrySamplesSince(System.currentTimeMillis() - 24L * 3_600_000L)
            val wakes = repo.loadTopWakelocks()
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
                aiDecisions = aiDecisions.value
            )
            refreshReports()
            notify("Report generated: ${saved.title}")
        } finally {
            _busy.value = false
        }
    }

    fun shareReport(path: String, mime: String) {
        reportGenerator.shareFile(path, mime)
    }

    fun deleteReport(id: Long) = viewModelScope.launch(Dispatchers.IO) {
        db.deleteReport(id)
        refreshReports()
    }

    fun rollbackAll() = viewModelScope.launch {
        val (okCount, _) = RootShell.rollbackAllChanges()
        refreshCpu()
        refreshGpu()
        notify("Rolled back $okCount kernel nodes to session baseline")
    }

    suspend fun runCustomScript(script: String): String = withContext(Dispatchers.IO) {
        val res = RootShell.execBest(script)
        buildString {
            if (res.stdout.isNotBlank()) appendLine(res.stdout)
            if (res.stderr.isNotBlank()) appendLine("[stderr] ${res.stderr}")
            append("[exit=${res.code}]")
        }
    }

    fun notify(msg: String) {
        _toast.tryEmit(msg)
    }
}

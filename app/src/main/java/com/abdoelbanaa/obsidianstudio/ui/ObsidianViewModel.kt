package com.abdoelbanaa.obsidianstudio.ui

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.core.ai.*
import com.abdoelbanaa.obsidianstudio.core.analytics.BatteryAnalyticsEngine
import com.abdoelbanaa.obsidianstudio.core.data.UserSettings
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

    private val _displayHaptics = MutableStateFlow(DisplayHapticsState())
    val displayHaptics: StateFlow<DisplayHapticsState> = _displayHaptics.asStateFlow()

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

    init {
        viewModelScope.launch {
            val ok = RootShell.probeRoot(forceReconnect = false)
            if (ok) {
                KernelAiBridge.syncConfig(prefs.aiConfig.value)
            }
            syncMonitorService()
            refreshProfilesAndRules()
            refreshReports()
            startPolling()
        }
    }

    fun startPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            while (isActive) {
                try {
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
                    app.recordTelemetrySampleIfDue(snap, pm?.isInteractive ?: true, 60_000L)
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
                refreshAllSubsystems()
                notify("Root connected (UID=0 · ${RootShell.diagnostics.value.strategy})")
            }
        }
    }

    fun requestRootAgain() = viewModelScope.launch {
        val ok = RootShell.probeRoot(forceReconnect = true)
        if (ok) {
            app.telemetryReader.invalidateStaticCache()
            KernelAiBridge.syncConfig(prefs.aiConfig.value)
            app.sampleTelemetryShared(minAgeMs = 0L)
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
        refreshDisplayHaptics()
        refreshStorageNetwork()
        refreshThermal()
        refreshIntegrity()
    }

    // --- Loaders (all 1-roundtrip batched under Dispatchers.IO!) ---

    fun refreshCpu() = viewModelScope.launch { _cpuState.value = repo.loadCpuFullState() }
    fun refreshGpu() = viewModelScope.launch { _gpuState.value = repo.loadGpuDevfreqState() }
    fun refreshMemory() = viewModelScope.launch { _memState.value = repo.loadMemoryZramState() }
    fun refreshDisplayHaptics() = viewModelScope.launch { _displayHaptics.value = repo.loadDisplayHapticsState() }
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

    // --- Display / KCAL / Haptics ---

    fun applyKcalPreset(r: Int, g: Int, b: Int, sat: Int, value: Int, cont: Int, hue: Int, minVal: Int = 35) =
        viewModelScope.launch {
            _displayHaptics.update {
                it.copy(
                    kcalEnabled = true,
                    kcalRed = r,
                    kcalGreen = g,
                    kcalBlue = b,
                    kcalSat = sat,
                    kcalVal = value,
                    kcalCont = cont,
                    kcalHue = hue,
                    kcalMin = minVal
                )
            }
            val root = KernelPaths.KCAL_ROOT
            RootShell.writeBatch(
                linkedMapOf(
                    "$root/kcal_enable" to "1",
                    "$root/kcal" to "$r $g $b",
                    "$root/kcal_min" to minVal.toString(),
                    "$root/kcal_sat" to sat.toString(),
                    "$root/kcal_val" to value.toString(),
                    "$root/kcal_cont" to cont.toString(),
                    "$root/kcal_hue" to hue.toString()
                )
            )
            refreshDisplayHaptics()
            notify("KCAL calibration applied")
        }

    fun testHaptic(durationMs: Int) = viewModelScope.launch {
        val p = _displayHaptics.value.hapticPath
        val ok = repo.triggerHapticTest(p, durationMs)
        notify(if (ok) "Haptic pulse (${durationMs}ms)" else "Haptic node unavailable")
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
            app.updateSnapshotOptimistic { it.copy(maxChargeCurrentMa = ma) }
            launch(Dispatchers.IO) { app.sampleTelemetryShared(minAgeMs = 0L) }
            notify("Max charge current: ${ma}mA")
        } else {
            notify("Charge current limit failed or unsupported")
        }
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

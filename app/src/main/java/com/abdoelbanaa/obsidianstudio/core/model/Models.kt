package com.abdoelbanaa.obsidianstudio.core.model

import kotlinx.serialization.Serializable

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    ARABIC("ar"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: SYSTEM
    }
}

enum class AppThemeMode(val code: String) {
    OBSIDIAN_DARK("obsidian_dark"),
    AMOLED_BLACK("amoled_black"),
    DYNAMIC_SYSTEM("dynamic_system"),
    LIGHT("light");

    companion object {
        fun fromCode(code: String?): AppThemeMode =
            entries.firstOrNull { it.code == code } ?: OBSIDIAN_DARK
    }
}

@Serializable
data class CoreTelemetry(
    val cpuId: Int,
    val clusterId: Int,
    val online: Boolean,
    val curFreqKhz: Int,
    val maxFreqKhz: Int,
    val loadPercent: Float
)

@Serializable
data class PsiMetric(
    val someAvg10: Float = 0f,
    val someAvg60: Float = 0f,
    val fullAvg10: Float = 0f,
    val fullAvg60: Float = 0f
)

@Serializable
data class ThermalZoneInfo(
    val id: Int,
    val path: String,
    val type: String,
    val tempC: Float,
    val policy: String = "",
    val availablePolicies: List<String> = emptyList()
)

@Serializable
data class HardwareSnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val rootGranted: Boolean = false,
    val kernelVersion: String = "",
    val isObsidianKernel: Boolean = false,
    val cores: List<CoreTelemetry> = emptyList(),
    val littleGov: String = "schedutil",
    val bigGov: String = "schedutil",
    val littleCurKhz: Int = 0,
    val littleMaxKhz: Int = 1804800,
    val bigCurKhz: Int = 0,
    val bigMaxKhz: Int = 2323200,
    val cpuTotalLoadPct: Float = 0f,
    val gpuFreqMhz: Int = 0,
    val gpuMaxFreqMhz: Int = 825,
    val gpuBusyPct: Float = 0f,
    val gpuTempC: Float = 0f,
    val gpuGov: String = "msm-adreno-tz",
    val ramTotalMb: Int = 0,
    val ramUsedMb: Int = 0,
    val ramAvailableMb: Int = 0,
    val ramCachedMb: Int = 0,
    val zramDiskMb: Int = 0,
    val zramOrigMb: Float = 0f,
    val zramComprMb: Float = 0f,
    val zramMemUsedMb: Float = 0f,
    val zramRatio: Float = 0f,
    val zramAlgo: String = "lz4",
    val mglruEnabled: Boolean = false,
    val psiCpu: PsiMetric = PsiMetric(),
    val psiMem: PsiMetric = PsiMetric(),
    val psiIo: PsiMetric = PsiMetric(),
    val batteryPct: Int = 0,
    val batteryStatus: String = "Unknown",
    val batteryHealth: String = "Good",
    val batteryTempC: Float = 0f,
    val batteryVoltageMv: Int = 0,
    val batteryCurrentMa: Int = 0,
    val batteryPowerW: Float = 0f,
    val chargerType: String = "None",
    val batteryCycles: Int = 0,
    val batteryChargeFullMah: Int = 0,
    val batteryDesignMah: Int = 5020,
    val batteryHealthPct: Float = 0f,
    val chargingSuspended: Boolean = false,
    val maxChargeCurrentMa: Int = 0,
    val hottestTempC: Float = 0f,
    val hottestZoneName: String = "",
    val topThermals: List<ThermalZoneInfo> = emptyList(),
    val netRxKbps: Float = 0f,
    val netTxKbps: Float = 0f,
    val uptimeMs: Long = 0L,
    val deepSleepMs: Long = 0L,
    val deepSleepPct: Float = 0f,
    val ksuActive: Boolean = false,
    val susfsActive: Boolean = false,
    val nomountActive: Boolean = false,
    val adrenoIdlerSupported: Boolean = false,
    val adrenoIdlerActive: Boolean = false,
    val lpmDeepSleepSupported: Boolean = false,
    val lpmDeepSleepEnabled: Boolean = false,
    val chargingTruth: ChargingTruthTelemetry = ChargingTruthTelemetry()
)

@Serializable
data class FastChargeConfig(
    val mode: Int = 0,                      // 0=Stock, 1=Fast Charge, 2=Max Turbo
    val trueChargeEnabled: Boolean = true,  // Two-stage anti-phantom CV saturation (ON by default)
    val usbFastCharge: Boolean = false,     // PC USB SDP boost (500mA -> 1000/1500mA w/ AICL)
    val customFccMa: Int = 0,               // 0=Auto board max, else 1000..board_max_fcc_ma
    val critTempC: Int = 49,                // Emergency stop temp (44..50C; soft = crit - 1C -> 48/49C)
    val applyOnBoot: Boolean = false,
    val hasCustomSaved: Boolean = false
)

@Serializable
data class ChargingTruthTelemetry(
    val supported: Boolean = false,
    val mode: Int = 0,
    val trueChargeEnabled: Boolean = true,
    val usbFastCharge: Boolean = false,
    val customFccMa: Int = 0,
    val softTempC: Int = 48,
    val critTempC: Int = 49,
    val usbPresent: Boolean = false,
    val guardState: String = "OK",          // OK | SOFT_THERM | CRIT_STOP | COLD_STOP | BYPASS
    val stage: String = "IDLE",             // IDLE | STAGE1_BULK | STAGE2_TRUE_CV
    val boardMaxFccMa: Int = 0,
    val effFccMa: Int = 0,
    val fccVoter: String = "NONE",
    val effIclMa: Int = 0,
    val iclVoter: String = "NONE",
    val effFvMv: Int = 0,
    val fvVoter: String = "NONE",
    val cpEnabled: Boolean = false,
    val cpVoter: String = "NONE",
    val vbusMv: Int = 0,
    val ibusMa: Int = 0,
    val inputPowerW: Float = 0f,
    val vbatMv: Int = 0,
    val ibatMa: Int = 0,
    val rawSoc: Int = -1,
    val msoc: Int = -1,
    val ccSoc: Int = -1,
    val itermMa: Int = 220,
    val realType: String = "NONE",
    val pdVerified: Boolean = false,
    val ffcActive: Boolean = false
)

@Serializable
data class FreqResidency(
    val freqKhz: Int,
    val timeMs: Long,
    val percent: Float
)

@Serializable
data class CpuClusterState(
    val policyId: Int,
    val labelEn: String,
    val labelAr: String,
    val coreIds: List<Int>,
    val curFreqKhz: Int,
    val minFreqKhz: Int,
    val maxFreqKhz: Int,
    val hwMinKhz: Int,
    val hwMaxKhz: Int,
    val availableFreqsKhz: List<Int>,
    val governor: String,
    val availableGovernors: List<String>,
    val governorParams: Map<String, String>,
    val timeInState: List<FreqResidency>
)

@Serializable
data class StuneGroupState(
    val name: String,
    val path: String,
    val boost: Int,
    val preferIdle: Boolean
)

@Serializable
data class UclampGroupState(
    val name: String,
    val path: String,
    val minPct: String,
    val maxPct: String
)

@Serializable
data class CpuIdleStateInfo(
    val index: Int,
    val name: String,
    val desc: String,
    val usageCount: Long,
    val timeUs: Long
)

@Serializable
data class CpuFullState(
    val clusters: List<CpuClusterState> = emptyList(),
    val coreOnline: Map<Int, Boolean> = emptyMap(),
    val cpuidleGov: String = "",
    val availableCpuidleGovs: List<String> = emptyList(),
    val lpmSleepSupported: Boolean = false,
    val lpmDeepSleepEnabled: Boolean = false,
    val schedEnergyAware: Boolean = false,
    val cpuidleStates: List<CpuIdleStateInfo> = emptyList(),
    val inputBoostSupported: Boolean = false,
    val inputBoostMs: Int = 0,
    val inputBoostFreq: String = "",
    val schedBoostOnInput: Int = 0,
    val msmPerfSupported: Boolean = false,
    val msmPerfMinFreq: String = "",
    val msmPerfMaxFreq: String = "",
    val stuneGroups: List<StuneGroupState> = emptyList(),
    val uclampGroups: List<UclampGroupState> = emptyList(),
    val schedSysctls: Map<String, String> = emptyMap()
)

@Serializable
data class DevfreqBusState(
    val name: String,
    val path: String,
    val curFreq: Long,
    val minFreq: Long,
    val maxFreq: Long,
    val governor: String,
    val availableGovernors: List<String>,
    val availableFreqs: List<Long>
)

@Serializable
data class GpuDevfreqState(
    val supported: Boolean = false,
    val model: String = "Adreno 618",
    val curClockMhz: Int = 0,
    val minClockMhz: Int = 0,
    val maxClockMhz: Int = 0,
    val availableFreqsMhz: List<Int> = emptyList(),
    val busyPct: Float = 0f,
    val tempC: Float = 0f,
    val minPwrlevel: Int = 0,
    val maxPwrlevel: Int = 0,
    val thermalPwrlevel: Int = 0,
    val numPwrlevels: Int = 0,
    val governor: String = "",
    val availableGovernors: List<String> = emptyList(),
    val idleTimer: Int = 48,
    val pwrscale: Boolean = true,
    val throttling: Boolean = true,
    val busSplit: Boolean = true,
    val forceClkOn: Boolean = false,
    val forceBusOn: Boolean = false,
    val forceRailOn: Boolean = false,
    val forceNoNap: Boolean = false,
    val resetCount: Int = 0,
    val adrenoIdlerSupported: Boolean = false,
    val adrenoIdlerActive: Boolean = false,
    val adrenoIdlerDownDiff: Int = 20,
    val adrenoIdlerIdleWait: Int = 20,
    val adrenoIdlerWorkload: Long = 4000L,
    val devfreqBuses: List<DevfreqBusState> = emptyList()
)

@Serializable
data class MemoryZramState(
    val totalRamMb: Int = 0,
    val availableRamMb: Int = 0,
    val cachedRamMb: Int = 0,
    val swapTotalMb: Int = 0,
    val swapFreeMb: Int = 0,
    val zramSupported: Boolean = false,
    val zramDiskSizeMb: Int = 0,
    val zramAlgo: String = "lz4",
    val availableZramAlgos: List<String> = emptyList(),
    val zramOrigMb: Float = 0f,
    val zramComprMb: Float = 0f,
    val zramMemUsedMb: Float = 0f,
    val zramMaxUsedMb: Float = 0f,
    val zramSamePages: Long = 0L,
    val zramRatio: Float = 0f,
    val mglruSupported: Boolean = false,
    val mglruMask: Int = 0,
    val mglruMinTtlMs: Int = 0,
    val psiCpu: PsiMetric = PsiMetric(),
    val psiMem: PsiMetric = PsiMetric(),
    val psiIo: PsiMetric = PsiMetric(),
    val vmParams: Map<String, String> = emptyMap()
)

@Serializable
data class DisplayState(
    val kcalSupported: Boolean = false,
    val kcalEnabled: Boolean = true,
    val kcalRed: Int = 256,
    val kcalGreen: Int = 256,
    val kcalBlue: Int = 256,
    val kcalMin: Int = 35,
    val kcalSat: Int = 255,
    val kcalVal: Int = 255,
    val kcalCont: Int = 255,
    val kcalHue: Int = 0,
    val antiFlickerSupported: Boolean = false,
    val antiFlickerMode: Int = 0,
    val antiFlickerDc: Int = 0,
    val antiFlickerThreshold: Int = 0,
    val antiFlickerStatus: String = "",
    val panelInfo: String = "",
    val brightness: Int = 0,
    val maxBrightness: Int = 4095
)

@Serializable
data class DisplayConfig(
    val hasCustomSaved: Boolean = false,
    val savedAtMs: Long = 0L,
    val applyOnBoot: Boolean = false,
    val kcalEnabled: Boolean = true,
    val kcalRed: Int = 256,
    val kcalGreen: Int = 256,
    val kcalBlue: Int = 256,
    val kcalMin: Int = 35,
    val kcalSat: Int = 255,
    val kcalVal: Int = 255,
    val kcalCont: Int = 255,
    val kcalHue: Int = 0,
    val antiFlickerDc: Int = 0,
    val antiFlickerMode: Int = 0,
    val antiFlickerThreshold: Int = 0
)

@Serializable
data class SystemVibrationState(
    val vibrateOn: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val keyboardVibrationEnabled: Boolean = true,
    val ringIntensity: Int = 2,
    val notificationIntensity: Int = 2,
    val hapticIntensity: Int = 2,
    val alarmIntensity: Int = 2,
    val mediaIntensity: Int = 2,
    val keyboardIntensity: Int = 2
)

@Serializable
data class VibrationState(
    val supported: Boolean = false,
    val path: String = "",
    val isAw8624: Boolean = false,
    val hasUlevel: Boolean = false,
    val ulevel: Int = 128,
    val hasGain: Boolean = false,
    val gain: Int = 128,
    val hasRamVbatComp: Boolean = false,
    val ramVbatComp: Boolean = false,
    val hasContDrv: Boolean = false,
    val contDrvLvl: Int = 100,
    val contDrvLvlOv: Int = 105,
    val hasContNumBrk: Boolean = false,
    val contNumBrk: Int = 3,
    val hasPrctMode: Boolean = false,
    val motorProtectEnabled: Boolean = false,
    val hasIndex: Boolean = false,
    val waveformIndex: Int = 1,
    val hasActivateMode: Boolean = false,
    val activateMode: Int = 0,
    val contTdHex: String = "",
    val contZcThrHex: String = "",
    val contF0Hz: Float? = null,
    val f0SaveHex: String = "",
    val oscSaveHex: String = "",
    val recoverAttempts: Int = 0,
    val measuredF0Hz: Float? = null,
    val measuredLraOhm: Float? = null,
    val measuredVbatMv: Int? = null,
    val system: SystemVibrationState = SystemVibrationState()
)

@Serializable
data class VibrationConfig(
    val hasCustomSaved: Boolean = false,
    val savedAtMs: Long = 0L,
    val applyOnBoot: Boolean = true,
    val autoReapplyOnDrift: Boolean = true,
    val activePresetId: String = "stock_balanced",
    val ulevel: Int = 128,
    val gain: Int = 128,
    val ramVbatComp: Boolean = true,
    val contDrvLvl: Int = 100,
    val contDrvLvlOv: Int = 105,
    val contNumBrk: Int = 3,
    val motorProtectEnabled: Boolean = false,
    val waveformIndex: Int = 1,
    val activateMode: Int = 0,
    val system: SystemVibrationState = SystemVibrationState()
)

@Serializable
data class VibrationPreset(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val descAr: String,
    val descEn: String,
    val isBuiltIn: Boolean = false,
    val ulevel: Int = 128,
    val gain: Int = 128,
    val ramVbatComp: Boolean = true,
    val contDrvLvl: Int = 100,
    val contDrvLvlOv: Int = 105,
    val contNumBrk: Int = 3,
    val motorProtectEnabled: Boolean = false,
    val waveformIndex: Int = 1,
    val activateMode: Int = 0,
    val system: SystemVibrationState = SystemVibrationState()
) {
    companion object {
        val BUILT_IN: List<VibrationPreset> = listOf(
            VibrationPreset(
                id = "stock_balanced",
                nameAr = "افتراضي متوازن",
                nameEn = "Stock Balanced",
                descAr = "إعدادات مصنع miatoll المتوازنة لقوة نقر طبيعية وثابتة",
                descEn = "Clean miatoll AW8624 defaults with balanced crispness and voltage comp",
                isBuiltIn = true,
                ulevel = 128,
                gain = 128,
                ramVbatComp = true,
                contDrvLvl = 100,
                contDrvLvlOv = 105,
                contNumBrk = 3,
                motorProtectEnabled = false,
                system = SystemVibrationState(true, true, true, 2, 2, 2, 2, 2, 2)
            ),
            VibrationPreset(
                id = "crisp_snappy",
                nameAr = "حاد وسريع",
                nameEn = "Crisp & Snappy",
                descAr = "فرملة قوية لتوقف فوري ونقرات لوحة مفاتيح حادة ودقيقة",
                descEn = "Tight auto-braking (6 cycles) for ultra-crisp, zero-ringing taps",
                isBuiltIn = true,
                ulevel = 115,
                gain = 148,
                ramVbatComp = true,
                contDrvLvl = 110,
                contDrvLvlOv = 115,
                contNumBrk = 6,
                motorProtectEnabled = false,
                system = SystemVibrationState(true, true, true, 2, 2, 3, 2, 2, 2)
            ),
            VibrationPreset(
                id = "strong_mechanical",
                nameAr = "ميكانيكي قوي",
                nameEn = "Strong Mechanical",
                descAr = "عزم عالٍ ووضوح قوي في المكالمات والإشعارات والكتابة",
                descEn = "High torque continuous gain with punchy mechanical response",
                isBuiltIn = true,
                ulevel = 128,
                gain = 200,
                ramVbatComp = true,
                contDrvLvl = 120,
                contDrvLvlOv = 125,
                contNumBrk = 5,
                motorProtectEnabled = false,
                system = SystemVibrationState(true, true, true, 3, 3, 3, 3, 3, 3)
            ),
            VibrationPreset(
                id = "gentle_soft",
                nameAr = "ناعم وهادئ",
                nameEn = "Gentle & Soft",
                descAr = "اهتزاز هادئ ومريح للعمل والدراسة بدون ضوضاء",
                descEn = "Subtle low-noise haptics ideal for quiet environments",
                isBuiltIn = true,
                ulevel = 70,
                gain = 84,
                ramVbatComp = true,
                contDrvLvl = 75,
                contDrvLvlOv = 80,
                contNumBrk = 2,
                motorProtectEnabled = true,
                system = SystemVibrationState(true, true, true, 1, 1, 1, 2, 1, 1)
            ),
            VibrationPreset(
                id = "gaming_punch",
                nameAr = "قوة ألعاب قصوى",
                nameEn = "Gaming Punch",
                descAr = "أقصى استجابة وأقوى فرملة لتأثيرات الألعاب والتنبيهات",
                descEn = "Maximum drive & peak braking for intense 4D gaming haptics",
                isBuiltIn = true,
                ulevel = 128,
                gain = 224,
                ramVbatComp = true,
                contDrvLvl = 125,
                contDrvLvlOv = 127,
                contNumBrk = 7,
                motorProtectEnabled = false,
                system = SystemVibrationState(true, true, true, 3, 3, 3, 3, 3, 2)
            ),
            VibrationPreset(
                id = "ultra_light",
                nameAr = "خفيف جداً",
                nameEn = "Ultra-Light",
                descAr = "لمسة خفيفة للغاية وموفرة لطاقة البطارية",
                descEn = "Feather-light minimal tactile feedback for maximum battery savings",
                isBuiltIn = true,
                ulevel = 38,
                gain = 64,
                ramVbatComp = true,
                contDrvLvl = 60,
                contDrvLvlOv = 65,
                contNumBrk = 1,
                motorProtectEnabled = true,
                system = SystemVibrationState(true, true, false, 1, 1, 1, 2, 0, 0)
            )
        )
    }
}

enum class VibrationDiagType {
    MEASURE_F0,
    CALIBRATE_F0,
    MEASURE_LRA,
    MEASURE_VBAT,
    RESET_RECOVERY
}

enum class AndroidHapticTestKind {
    TICK,
    CLICK,
    DOUBLE_CLICK,
    HEAVY_CLICK,
    ALERT_PATTERN
}

@Serializable
data class BlockDeviceState(
    val name: String,
    val path: String,
    val scheduler: String,
    val availableSchedulers: List<String>,
    val readAheadKb: Int,
    val nrRequests: Int,
    val ioStats: Boolean,
    val addRandom: Boolean,
    val rqAffinity: Int,
    val nomerges: Int
)

@Serializable
data class F2fsNodeState(
    val name: String,
    val path: String,
    val gcUrgent: Int,
    val discardGranularity: Int,
    val cpInterval: Int
)

@Serializable
data class StorageNetworkState(
    val blockDevices: List<BlockDeviceState> = emptyList(),
    val f2fsNodes: List<F2fsNodeState> = emptyList(),
    val tcpCongestion: String = "cubic",
    val availableTcpCongestions: List<String> = emptyList(),
    val defaultQdisc: String = "",
    val netSysctls: Map<String, String> = emptyMap(),
    val bpfJitEnabled: String = "",
    val wireGuardInterfaces: List<String> = emptyList(),
    val rxTotalMb: Float = 0f,
    val txTotalMb: Float = 0f
)

@Serializable
data class ThermalFullState(
    val zones: List<ThermalZoneInfo> = emptyList(),
    val xiaomiSconfigSupported: Boolean = false,
    val xiaomiSconfig: Int = 0
)

@Serializable
data class ObsidianIntegrityState(
    val kernelBanner: String = "",
    val utsRelease: String = "",
    val isObsidianKernel: Boolean = false,
    val rootGranted: Boolean = false,
    val suVersion: String = "",
    val ksuDetected: Boolean = false,
    val susfsVersion: String = "",
    val susfsFeatures: List<String> = emptyList(),
    val nomountDetected: Boolean = false,
    val selinuxEnforcing: Boolean = true,
    val entropyAvail: Int = 0,
    val printkLevel: String = "",
    val availableGovernors: List<String> = emptyList(),
    val deviceModel: String = "",
    val socHardware: String = "",
    val easActive: Boolean = false,
    val lpmDeepSleepActive: Boolean = false,
    val adrenoIdlerActive: Boolean = false,
    val lseAtomicsActive: Boolean = false,
    val crc32CeActive: Boolean = false,
    val rqStatsDisabled: Boolean = false,
    val defaultIoScheduler: String = ""
)

@Serializable
data class KernelProfile(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val descriptionEn: String,
    val descriptionAr: String,
    val category: String, // gaming, dev, smooth, battery, stock, custom
    val isBuiltIn: Boolean = false,
    val knobs: Map<String, String> = emptyMap(),
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class PerAppRule(
    val packageName: String,
    val appLabel: String,
    val profileId: String,
    val enabled: Boolean = true
)

@Serializable
data class TelemetrySample(
    val id: Long = 0L,
    val timestampMs: Long,
    val batteryPct: Int,
    val currentMa: Int,
    val voltageMv: Int,
    val tempC: Float,
    val cpuLoadPct: Float,
    val gpuBusyPct: Float,
    val hottestTempC: Float,
    val screenOn: Boolean,
    val charging: Boolean
)

@Serializable
data class WakelockEntry(
    val name: String,
    val activeCount: Long,
    val totalTimeMs: Long
)

@Serializable
data class BatteryAnalyticsSummary(
    val sotMinutes: Int = 0,
    val screenOffMinutes: Int = 0,
    val deepSleepPct: Float = 0f,
    val activeDrainPctPerHr: Float = 0f,
    val idleDrainPctPerHr: Float = 0f,
    val avgActiveCurrentMa: Int = 0,
    val avgIdleCurrentMa: Int = 0,
    val peakTempC: Float = 0f,
    val avgTempC: Float = 0f,
    val sampleCount: Int = 0,
    val wakelocks: List<WakelockEntry> = emptyList()
)

@Serializable
data class ChangeAuditEntry(
    val timestampMs: Long,
    val path: String,
    val oldValue: String,
    val newValue: String,
    val success: Boolean,
    val label: String = ""
)

@Serializable
data class SavedReportMeta(
    val id: Long = 0L,
    val title: String,
    val reportType: String,
    val createdAtMs: Long,
    val markdownPath: String,
    val jsonPath: String,
    val htmlPath: String,
    val summaryText: String
)

@Serializable
data class DmesgLine(
    val index: Int,
    val level: String, // E, W, I, D
    val timestamp: String,
    val message: String
)

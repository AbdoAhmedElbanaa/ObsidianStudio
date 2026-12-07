package com.abdoelbanaa.obsidianstudio.core.ai

import kotlinx.serialization.Serializable

enum class AiWorkloadClass(
    val kernelId: Int,
    val kernelName: String,
    val titleEn: String,
    val titleAr: String,
    val defaultProfileId: String
) {
    IDLE_BATTERY(0, "idle_battery", "Battery Saver", "توفير البطارية", "ultra_battery"),
    DAILY_SMOOTH(1, "daily_smooth", "Daily Smooth", "يومي وسلس", "daily_smooth"),
    MEDIA(2, "media", "Media & Video", "فيديو وبث", "daily_smooth"),
    HEAVY_COMPUTE(3, "heavy_compute", "Heavy Compute / Dev", "برمجة ومهام ثقيلة", "devkit_compile"),
    GAMING(4, "gaming", "Gaming Mode", "وضع الألعاب", "gaming_pro"),
    THERMAL_GUARD(5, "thermal_guard", "Thermal Guard", "حماية حرارية", "ultra_battery");

    companion object {
        fun fromKernelId(id: Int): AiWorkloadClass = entries.firstOrNull { it.kernelId == id } ?: DAILY_SMOOTH
    }
}

enum class AiOperatingMode(val code: String, val kernelModeId: Int, val titleEn: String, val titleAr: String) {
    HYBRID("hybrid", 3, "Smart Hybrid", "هجين ذكي"),
    ADVISORY("advisory", 1, "Prompt Notification", "اقتراح بإشعار"),
    AUTONOMOUS("autonomous", 2, "Full Auto (Silent)", "تلقائي بدون تنبيه"),
    SHADOW("shadow", 0, "Monitor Only", "مراقبة فقط");

    companion object {
        fun fromCode(code: String?): AiOperatingMode = entries.firstOrNull { it.code == code } ?: HYBRID
    }
}

enum class AiAppPolicy(val code: String, val titleEn: String, val titleAr: String) {
    PROMPT("prompt", "Ask via AI", "سؤال عبر AI"),
    AUTO("auto", "Always Auto-Boost", "تلقائي دائماً"),
    IGNORE("ignore", "Ignore / Mute", "تجاهل / كتم");

    companion object {
        fun fromCode(code: String?): AiAppPolicy = entries.firstOrNull { it.code == code } ?: PROMPT
    }
}

enum class AiSubsystem(val key: String, val titleAr: String, val titleEn: String) {
    CPU_PROFILES("cpu", "المعالج والبروفايل", "CPU & Profile"),
    GPU_IDLER("gpu", "GPU وAdreno Idler", "GPU & Idler"),
    MEMORY_ZRAM("memory", "الذاكرة وZRAM", "Memory & ZRAM"),
    FAST_CHARGE("fast_charge", "الشحن السريع وBypass", "FastCharge & Bypass"),
    WAKELOCK_POWER("wakelock", "Wakelock والطاقة", "Wakelock & Power"),
    HAPTICS("haptics", "الاهتزاز AW8624", "AW8624 Haptics"),
    DISPLAY("display", "الشاشة وDC Dimming", "Display & DC"),
    THERMAL("thermal", "الحماية الحرارية", "Thermal Guard");

    companion object {
        fun fromKey(key: String): AiSubsystem? = entries.firstOrNull { it.key == key }
    }
}

@Serializable
data class AiScheduleWindow(
    val enabled: Boolean = false,
    val startHour: Int = 23,
    val endHour: Int = 7
) {
    fun isActiveAt(hour24: Int): Boolean {
        if (!enabled) return false
        val h = hour24.coerceIn(0, 23)
        return if (startHour <= endHour) {
            h in startHour until endHour
        } else {
            h >= startHour || h < endHour
        }
    }
}

@Serializable
data class AiConfig(
    val enabled: Boolean = true,
    val operatingMode: AiOperatingMode = AiOperatingMode.HYBRID,
    val confidenceThresholdPct: Int = 70,
    val kernelSampleIntervalMs: Int = 1000,
    val kernelHysteresisMs: Int = 2500,
    val entryHoldSeconds: Int = 4,
    val exitRestoreSeconds: Int = 25,
    val notificationCooldownMinutes: Int = 15,
    val autoRestoreOnExit: Boolean = true,
    val showQuietToastInAuto: Boolean = false,
    val syncWeightsToKernel: Boolean = true,
    // Gaming Enhancement Pack
    val gamingProfileId: String = "gaming_pro",
    val gamingInstantBoost: Boolean = true,
    val gamingGpuNoNap: Boolean = true,
    val gamingAutoBypassCharge: Boolean = true,
    val gamingStepDownFastCharge: Boolean = true,
    val gamingHapticsBoost: Boolean = false,
    val gamingDropCaches: Boolean = false,
    val gamingThermalSconfig: Boolean = true,
    // Heavy Compute / Coding Enhancement Pack
    val computeProfileId: String = "devkit_compile",
    val computeZramCompact: Boolean = true,
    val computeEnsureMglru: Boolean = false,
    val computeStepDownFastCharge: Boolean = true,
    // Media & Video Pack
    val mediaPackEnabled: Boolean = true,
    val mediaProfileId: String = "daily_smooth",
    val mediaDcDimming: Boolean = false,
    // Predictive Thermal Guard & FastChargePro Sync
    val thermalGuardEnabled: Boolean = true,
    val thermalTempTriggerC: Float = 46f,
    val thermalSlopeTriggerCPerMin: Float = 2.2f,
    val thermalPauseCharging: Boolean = true,
    val thermalStepDownFastCharge: Boolean = true,
    val thermalFallbackProfileId: String = "ultra_battery",
    // Low Battery, Night Quiet & WakelockPro Sync
    val lowBatteryGuardEnabled: Boolean = true,
    val lowBatteryThresholdPct: Int = 18,
    val lowBatteryProfileId: String = "ultra_battery",
    val lowBatteryWakelockBoost: Boolean = true,
    val nightCoolCharging: Boolean = true,
    val nightWakelockBoost: Boolean = true,
    val nightDcDimming: Boolean = false,
    // Smart Time Schedules
    val nightQuietWindow: AiScheduleWindow = AiScheduleWindow(enabled = true, startHour = 23, endHour = 7),
    val workCodingWindow: AiScheduleWindow = AiScheduleWindow(enabled = false, startHour = 9, endHour = 17),
    val gamingPrimeWindow: AiScheduleWindow = AiScheduleWindow(enabled = false, startHour = 19, endHour = 23)
)

@Serializable
data class AiFeatureVector(
    val littleLoadPct: Float = 0f,
    val bigLoadPct: Float = 0f,
    val littleFreqPct: Float = 0f,
    val bigFreqPct: Float = 0f,
    val gpuBusyPct: Float = 0f,
    val gpuFreqMhz: Int = 0,
    val psiCpuPct: Float = 0f,
    val psiMemPct: Float = 0f,
    val psiIoPct: Float = 0f,
    val socTempC: Float = 32f,
    val batTempC: Float = 30f,
    val tempSlopeCPerMin: Float = 0f,
    val touchRatePerSec: Float = 0f,
    val batteryPct: Int = 80,
    val isCharging: Boolean = false,
    val isGameCategory: Boolean = false,
    val isLandscape: Boolean = false,
    val foregroundPackage: String = "",
    val foregroundLabel: String = "",
    val fromKernelModule: Boolean = false,
    // AI v2.0 cross-subsystem context (defaulted for 100% backward compatibility)
    val isDevComputeApp: Boolean = false,
    val isMediaApp: Boolean = false,
    val fastChargeMode: Int = 0,
    val fastChargeGuardActive: Boolean = false,
    val wakelockBlockerActive: Boolean = false
)

@Serializable
data class KernelAiTelemetry(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val mode: Int = 3,
    val sampleIntervalMs: Int = 1000,
    val hysteresisMs: Int = 2500,
    val overrideClass: Int = -1,
    val classId: Int = 1,
    val className: String = "daily_smooth",
    val confidencePct: Int = 0,
    val inferenceUs: Int = 0,
    val totalInferences: Long = 0L,
    val totalTransitions: Long = 0L,
    val avgInferenceUs: Long = 0L,
    val seq: Long = 0L,
    val littleLoad: Int = 0,
    val bigLoad: Int = 0,
    val littleFreqPct: Int = 0,
    val bigFreqPct: Int = 0,
    val rtRatio: Int = 0,
    val gpuBusy: Int = 0,
    val gpuMhz: Int = 0,
    val psiCpu: Int = 0,
    val psiMem: Int = 0,
    val psiIo: Int = 0,
    val tempSocC: Float = 0f,
    val tempBatC: Float = 0f,
    val tempCpuC: Float = 0f,
    val tempGpuC: Float = 0f,
    val tempSlopeCPerMin: Float = 0f,
    val touchRate: Int = 0,
    val screenOn: Boolean = true,
    val weights: List<Int> = listOf(0, 0, 0, 0, 0, 0)
)

@Serializable
data class AiActiveSession(
    val targetClass: AiWorkloadClass,
    val startedAtMs: Long,
    val baselineProfileId: String,
    val triggeredBy: String = "AUTO", // AUTO, MANUAL, USER_ACCEPTED, KERNEL_OVERRIDE
    val controlledSubsystems: List<String> = emptyList(), // AiSubsystem.key values
    val appliedSummary: String = ""
)

@Serializable
data class AiInferenceResult(
    val timestampMs: Long = System.currentTimeMillis(),
    val winner: AiWorkloadClass = AiWorkloadClass.DAILY_SMOOTH,
    val confidencePct: Int = 75,
    val probabilities: Map<String, Float> = emptyMap(),
    val inferenceMicros: Long = 0L,
    val features: AiFeatureVector = AiFeatureVector(),
    val kernelLink: KernelAiTelemetry = KernelAiTelemetry(),
    val activeScheduleTag: String = "",
    val currentlyBoostedClass: AiWorkloadClass? = null,
    val activeSession: AiActiveSession? = null,
    val nightCoolChargingActive: Boolean = false,
    val decisionReason: String = ""
)

@Serializable
data class AiAppMemoryEntry(
    val packageName: String,
    val appLabel: String,
    val policy: AiAppPolicy = AiAppPolicy.PROMPT,
    val gamingBias: Float = 0f,
    val computeBias: Float = 0f,
    val acceptCount: Int = 0,
    val dismissCount: Int = 0,
    val lastSeenMs: Long = System.currentTimeMillis(),
    val mediaBias: Float = 0f
)

@Serializable
data class AiDecisionEvent(
    val id: Long = 0L,
    val timestampMs: Long,
    val detectedClass: AiWorkloadClass,
    val confidencePct: Int,
    val packageName: String,
    val appLabel: String,
    val actionTaken: String, // PROMPTED, AUTO_APPLIED, MANUAL_APPLIED, USER_ACCEPTED, USER_ALWAYS_AUTO, USER_DISMISSED, RESTORED, THERMAL_INTERVENED
    val details: String,
    val inferenceMicros: Long
)

data class AiLiveFeedbackEvent(
    val timestampMs: Long = System.currentTimeMillis(),
    val workload: AiWorkloadClass,
    val isRestore: Boolean = false,
    val titleAr: String,
    val titleEn: String,
    val detailAr: String = "",
    val detailEn: String = "",
    val badge: String = "",
    val affectedSubsystems: Set<AiSubsystem> = emptySet(),
    val showToast: Boolean = false
)

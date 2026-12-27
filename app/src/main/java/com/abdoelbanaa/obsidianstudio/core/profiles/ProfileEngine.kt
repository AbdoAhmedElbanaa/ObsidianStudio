package com.abdoelbanaa.obsidianstudio.core.profiles

import com.abdoelbanaa.obsidianstudio.core.data.AppPreferences
import com.abdoelbanaa.obsidianstudio.core.data.ObsidianDatabase
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelRepository
import com.abdoelbanaa.obsidianstudio.core.model.KernelProfile
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ProfileEngine(
    private val db: ObsidianDatabase,
    private val prefs: AppPreferences,
    private val kernelRepo: KernelRepository
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    val builtInProfiles: List<KernelProfile> = listOf(
        KernelProfile(
            id = "gaming_pro",
            nameEn = "Gaming Pro (Tuned)",
            nameAr = "ألعاب احترافي (مُحسّن وآمن)",
            descriptionEn = "Benchmark-tuned 'gaming' governor (250µs ramp, 83.8% stability), GPU 267–750 MHz with no-nap & safe throttling=1, raised quiet-therm skin trips (46/47/49°C), Deadline I/O, and TCP BBR.",
            descriptionAr = "حاكم gaming مضبوط بالقياس (استجابة 250µs، ثبات 83.8%)، GPU 267–750 MHz بدون سبات مع أمان throttling=1، رفع حدود quiet-therm الآمنة (46/47/49°C)، Deadline، وTCP BBR.",
            category = "gaming",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "gaming",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "gaming",
                "${KernelPaths.policyDir(0)}/scaling_min_freq" to "576000",
                "${KernelPaths.policyDir(0)}/scaling_max_freq" to "1804800",
                "${KernelPaths.policyDir(6)}/scaling_min_freq" to "652800",
                "${KernelPaths.policyDir(6)}/scaling_max_freq" to "2323200",
                "${KernelPaths.policyGovDir(0, "gaming")}/up_rate_limit_us" to "250",
                "${KernelPaths.policyGovDir(0, "gaming")}/down_rate_limit_us" to "20000",
                "${KernelPaths.policyGovDir(0, "gaming")}/hispeed_load" to "65",
                "${KernelPaths.policyGovDir(0, "gaming")}/util_margin" to "135",
                "${KernelPaths.policyGovDir(0, "gaming")}/frame_hold_us" to "40000",
                "${KernelPaths.policyGovDir(6, "gaming")}/up_rate_limit_us" to "250",
                "${KernelPaths.policyGovDir(6, "gaming")}/down_rate_limit_us" to "25000",
                "${KernelPaths.policyGovDir(6, "gaming")}/hispeed_load" to "60",
                "${KernelPaths.policyGovDir(6, "gaming")}/util_margin" to "140",
                "${KernelPaths.policyGovDir(6, "gaming")}/frame_hold_us" to "50000",
                KernelPaths.ADRENO_IDLER_ACTIVE to "N",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/max_pwrlevel" to "0",
                "${KernelPaths.KGSL_ROOT}/min_pwrlevel" to "5",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "80",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "1",
                // Safe quiet-therm-step skin thresholds (atoll/joyeuse) to prevent premature 41/42°C clamping
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_1_temp" to "46000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_temp" to "47000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_4_temp" to "49000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_hyst" to "2000",
                KernelPaths.SDA_SCHEDULER to "deadline",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "60"
            )
        ),
        KernelProfile(
            id = "devkit_compile",
            nameEn = "Dev & Compile",
            nameAr = "برمجة وبناء (DevKit)",
            descriptionEn = "Uses Obsidian 'devkit' governor (coolest sustained 52°C, 91.1% Avg/Max), GPU 267–750 MHz, Deadline I/O, Adreno Idler, LPM & deep sleep, and stall-free VM writeback.",
            descriptionAr = "يستخدم حاكم devkit (أبرد أداء مستمر 52°C بكفاءة 91.1%) مع GPU 267–750 MHz وDeadline I/O وAdreno Idler والسكون العميق LPM وdeep.",
            category = "dev",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "devkit",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "devkit",
                "${KernelPaths.policyDir(0)}/scaling_min_freq" to "576000",
                "${KernelPaths.policyDir(0)}/scaling_max_freq" to "1804800",
                "${KernelPaths.policyDir(6)}/scaling_min_freq" to "652800",
                "${KernelPaths.policyDir(6)}/scaling_max_freq" to "2323200",
                "${KernelPaths.policyGovDir(0, "devkit")}/ema_alpha" to "35",
                "${KernelPaths.policyGovDir(0, "devkit")}/sustained_load" to "55",
                "${KernelPaths.policyGovDir(0, "devkit")}/turbo_load" to "88",
                "${KernelPaths.policyGovDir(6, "devkit")}/ema_alpha" to "30",
                "${KernelPaths.policyGovDir(6, "devkit")}/sustained_load" to "50",
                "${KernelPaths.policyGovDir(6, "devkit")}/turbo_load" to "85",
                "${KernelPaths.policyGovDir(6, "devkit")}/turbo_hold_us" to "80000",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.SYS_POWER_MEM_SLEEP to "deep",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "20",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "20",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "4000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/max_pwrlevel" to "0",
                "${KernelPaths.KGSL_ROOT}/min_pwrlevel" to "5",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "48",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_1_temp" to "41000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_temp" to "42000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_4_temp" to "44000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_hyst" to "4000",
                KernelPaths.SDA_SCHEDULER to "deadline",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "100",
                "${KernelPaths.VM_ROOT}/vfs_cache_pressure" to "60",
                KernelPaths.VM_STAT_INTERVAL to "30",
                KernelPaths.VM_DIRTY_WRITEBACK to "1500"
            )
        ),
        KernelProfile(
            id = "daily_smooth",
            nameEn = "Daily Smooth",
            nameAr = "سلاسة يومية (PixUtil + Horizon)",
            descriptionEn = "Pairs 'schedhorizon' (balanced 2000µs plateau) on LITTLE cores with 'pixutil' on BIG cores, GPU 267–750 MHz, Adreno Idler, LPM + deep sleep, and Deadline I/O.",
            descriptionAr = "يدمج schedhorizon (تدرج متوازن 2000µs) للأنوية الصغيرة مع pixutil للكبير وGPU 267–750 MHz وAdreno Idler والسكون العميق LPM وdeep ومجدول Deadline.",
            category = "smooth",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedhorizon",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "pixutil",
                "${KernelPaths.policyDir(0)}/scaling_min_freq" to "576000",
                "${KernelPaths.policyDir(0)}/scaling_max_freq" to "1804800",
                "${KernelPaths.policyDir(6)}/scaling_min_freq" to "652800",
                "${KernelPaths.policyDir(6)}/scaling_max_freq" to "2323200",
                "${KernelPaths.policyGovDir(0, "schedhorizon")}/up_delay" to "2000",
                "${KernelPaths.policyGovDir(6, "pixutil")}/rt_freq_boost" to "1",
                "${KernelPaths.policyGovDir(6, "pixutil")}/hispeed_load" to "78",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.SYS_POWER_MEM_SLEEP to "deep",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "20",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "20",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "4000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/max_pwrlevel" to "0",
                "${KernelPaths.KGSL_ROOT}/min_pwrlevel" to "5",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "48",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_1_temp" to "41000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_temp" to "42000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_4_temp" to "44000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_hyst" to "4000",
                KernelPaths.SDA_SCHEDULER to "deadline",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "80",
                KernelPaths.VM_STAT_INTERVAL to "30",
                KernelPaths.VM_DIRTY_WRITEBACK to "1500"
            )
        ),
        KernelProfile(
            id = "ultra_battery",
            nameEn = "Ultra Battery",
            nameAr = "توفير بطارية فائق (SchedSave + Deep)",
            descriptionEn = "Activates 'schedsave' (coolest idle 40–41°C) with 300 MHz LITTLE floor, GPU 267–750 MHz, aggressive Adreno Idler, 32ms GPU idle, LPM + deep sleep, and 20s writeback.",
            descriptionAr = "يفعّل schedsave (أبرد خمول 40–41°C) مع حد أدنى 300 MHz وGPU 267–750 MHz وAdreno Idler وسكون GPU سريع (32ms) وLPM وdeep وتجميع كتابة (20s).",
            category = "battery",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedsave",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "schedsave",
                "${KernelPaths.policyDir(0)}/scaling_min_freq" to "300000",
                "${KernelPaths.policyDir(0)}/scaling_max_freq" to "1804800",
                "${KernelPaths.policyDir(6)}/scaling_min_freq" to "652800",
                "${KernelPaths.policyDir(6)}/scaling_max_freq" to "2323200",
                "${KernelPaths.policyGovDir(0, "schedsave")}/overload_threshold" to "88",
                "${KernelPaths.policyGovDir(0, "schedsave")}/util_margin" to "105",
                "${KernelPaths.policyGovDir(6, "schedsave")}/overload_threshold" to "90",
                "${KernelPaths.policyGovDir(6, "schedsave")}/util_margin" to "105",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.SYS_POWER_MEM_SLEEP to "deep",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "25",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "12",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "5000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/max_pwrlevel" to "0",
                "${KernelPaths.KGSL_ROOT}/min_pwrlevel" to "5",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "32",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_1_temp" to "41000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_temp" to "42000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_4_temp" to "44000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_hyst" to "4000",
                KernelPaths.SDA_SCHEDULER to "deadline",
                "${KernelPaths.VM_ROOT}/swappiness" to "60",
                KernelPaths.VM_STAT_INTERVAL to "30",
                KernelPaths.VM_DIRTY_WRITEBACK to "2000"
            )
        ),
        KernelProfile(
            id = "stock_obsidian",
            nameEn = "Obsidian BatteryPro (Default)",
            nameAr = "افتراضي BatteryPro (EAS + Schedutil)",
            descriptionEn = "Clean balanced defaults: EAS + schedutil (500/4000 & 1000/2000µs), GPU 267–750 MHz (no idle pin), LPM + deep sleep, Adreno Idler, safe stock thermals, Deadline I/O & 30s/15s VM.",
            descriptionAr = "إعدادات متوازنة نظيفة: schedutil مع GPU 267–750 MHz (بدون قفل خمول)، السكون العميق LPM وdeep، Adreno Idler، حدود حرارة أصلية، Deadline، وتجميع VM.",
            category = "stock",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedutil",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "schedutil",
                "${KernelPaths.policyDir(0)}/scaling_min_freq" to "576000",
                "${KernelPaths.policyDir(0)}/scaling_max_freq" to "1804800",
                "${KernelPaths.policyDir(6)}/scaling_min_freq" to "652800",
                "${KernelPaths.policyDir(6)}/scaling_max_freq" to "2323200",
                "${KernelPaths.policyGovDir(0, "schedutil")}/up_rate_limit_us" to "500",
                "${KernelPaths.policyGovDir(0, "schedutil")}/down_rate_limit_us" to "4000",
                "${KernelPaths.policyGovDir(6, "schedutil")}/up_rate_limit_us" to "1000",
                "${KernelPaths.policyGovDir(6, "schedutil")}/down_rate_limit_us" to "2000",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.SYS_POWER_MEM_SLEEP to "deep",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "20",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "20",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "4000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/max_pwrlevel" to "0",
                "${KernelPaths.KGSL_ROOT}/min_pwrlevel" to "5",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "48",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_1_temp" to "41000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_temp" to "42000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_4_temp" to "44000",
                "${KernelPaths.THERMAL_ROOT}/thermal_zone66/trip_point_2_hyst" to "4000",
                KernelPaths.SDA_SCHEDULER to "deadline",
                KernelPaths.VM_STAT_INTERVAL to "30",
                KernelPaths.VM_DIRTY_WRITEBACK to "1500",
                KernelPaths.TCP_CONG to "cubic"
            )
        )
    )

    fun allProfiles(): List<KernelProfile> = builtInProfiles + db.getCustomProfiles()

    fun findById(id: String): KernelProfile? = allProfiles().firstOrNull { it.id == id }

    suspend fun applyProfile(profile: KernelProfile): Pair<Int, Int> {
        // Apply scaling_governor nodes first so governor parameter directories exist immediately
        val govKnobs = profile.knobs.filterKeys { it.endsWith("/scaling_governor") }
        val otherKnobs = profile.knobs.filterKeys { !it.endsWith("/scaling_governor") }
        val (a1, f1) = RootShell.writeBatch(govKnobs, recordAudit = true)
        val (a2, f2) = RootShell.writeBatch(otherKnobs, recordAudit = true)
        prefs.update { it.copy(activeProfileId = profile.id) }
        return (a1 + a2) to (f1 + f2)
    }

    suspend fun createCustomFromLive(nameEn: String, nameAr: String, desc: String): KernelProfile {
        val knobs = kernelRepo.captureLiveKnobsSnapshot()
        val profile = KernelProfile(
            id = "custom_${System.currentTimeMillis()}",
            nameEn = nameEn.ifBlank { "Custom Profile" },
            nameAr = nameAr.ifBlank { nameEn.ifBlank { "بروفايل مخصص" } },
            descriptionEn = desc.ifBlank { "Captured from live Obsidian kernel settings (${knobs.size} knobs)." },
            descriptionAr = desc.ifBlank { "تم حفظه من إعدادات الكيرنل الحالية (${knobs.size} معامل)." },
            category = "custom",
            isBuiltIn = false,
            knobs = knobs,
            createdAtMs = System.currentTimeMillis()
        )
        db.saveCustomProfile(profile)
        return profile
    }

    fun exportProfileJson(profile: KernelProfile): String = json.encodeToString(profile)

    fun importProfileJson(raw: String): KernelProfile {
        val parsed = json.decodeFromString<KernelProfile>(raw)
        val imported = parsed.copy(
            id = if (parsed.isBuiltIn || parsed.id.isBlank()) "imported_${System.currentTimeMillis()}" else parsed.id,
            isBuiltIn = false,
            createdAtMs = System.currentTimeMillis()
        )
        db.saveCustomProfile(imported)
        return imported
    }

    fun deleteCustomProfile(id: String) = db.deleteCustomProfile(id)

    fun nextCycleProfile(currentId: String): KernelProfile {
        val list = builtInProfiles
        val idx = list.indexOfFirst { it.id == currentId }
        return list[(idx + 1) % list.size]
    }
}

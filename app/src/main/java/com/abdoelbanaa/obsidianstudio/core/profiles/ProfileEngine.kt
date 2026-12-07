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
            nameEn = "Gaming Pro",
            nameAr = "ألعاب احترافي (Gaming Pro)",
            descriptionEn = "Engages Obsidian 'gaming' governor on both clusters, disables Adreno Idler for zero GPU ramp lag, locks GPU no-nap, Deadline I/O, and TCP BBR.",
            descriptionAr = "يفعّل حاكم gaming على العنقودين مع تعطيل Adreno Idler لاستجابة GPU فورية، منع سبات الرسوميات، مجدول Deadline، وTCP BBR.",
            category = "gaming",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "gaming",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "gaming",
                "${KernelPaths.policyGovDir(0, "gaming")}/up_rate_limit_us" to "500",
                "${KernelPaths.policyGovDir(0, "gaming")}/down_rate_limit_us" to "15000",
                "${KernelPaths.policyGovDir(0, "gaming")}/hispeed_load" to "70",
                "${KernelPaths.policyGovDir(0, "gaming")}/util_margin" to "135",
                "${KernelPaths.policyGovDir(0, "gaming")}/frame_hold_us" to "40000",
                "${KernelPaths.policyGovDir(6, "gaming")}/up_rate_limit_us" to "500",
                "${KernelPaths.policyGovDir(6, "gaming")}/down_rate_limit_us" to "20000",
                "${KernelPaths.policyGovDir(6, "gaming")}/hispeed_load" to "65",
                "${KernelPaths.policyGovDir(6, "gaming")}/util_margin" to "140",
                "${KernelPaths.policyGovDir(6, "gaming")}/frame_hold_us" to "50000",
                KernelPaths.ADRENO_IDLER_ACTIVE to "N",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "80",
                "${KernelPaths.KGSL_ROOT}/throttling" to "0",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "1",
                KernelPaths.SDA_SCHEDULER to "deadline",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "60"
            )
        ),
        KernelProfile(
            id = "devkit_compile",
            nameEn = "Dev & Compile",
            nameAr = "برمجة وبناء (DevKit)",
            descriptionEn = "Uses Obsidian 'devkit' governor with EMA smoothing, Deadline I/O, Adreno Idler, LPM deep sleep, and stall-free VM writeback for sustained Termux/Linux builds.",
            descriptionAr = "يستخدم حاكم devkit بتنعيم EMA مع Deadline I/O وAdreno Idler والسكون العميق LPM لتحقيق أعلى سرعة بناء مستمرة بدون خنق أو تجمّد.",
            category = "dev",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "devkit",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "devkit",
                "${KernelPaths.policyGovDir(0, "devkit")}/ema_alpha" to "35",
                "${KernelPaths.policyGovDir(0, "devkit")}/sustained_load" to "55",
                "${KernelPaths.policyGovDir(0, "devkit")}/turbo_load" to "88",
                "${KernelPaths.policyGovDir(6, "devkit")}/ema_alpha" to "30",
                "${KernelPaths.policyGovDir(6, "devkit")}/sustained_load" to "50",
                "${KernelPaths.policyGovDir(6, "devkit")}/turbo_load" to "85",
                "${KernelPaths.policyGovDir(6, "devkit")}/turbo_hold_us" to "80000",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "20",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "20",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "4000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "48",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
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
            descriptionEn = "Pairs 'schedhorizon' on LITTLE cores with 'pixutil' on BIG cores, Adreno Idler, LPM C3/C4 deep sleep, and Deadline I/O for buttery scrolling and great battery.",
            descriptionAr = "يدمج schedhorizon للأنوية الصغيرة مع pixutil للكبير مع Adreno Idler والسكون العميق LPM ومجدول Deadline لسلاسة فائقة وبطارية ممتازة.",
            category = "smooth",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedhorizon",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "pixutil",
                "${KernelPaths.policyGovDir(0, "schedhorizon")}/up_delay" to "40",
                "${KernelPaths.policyGovDir(6, "pixutil")}/rt_freq_boost" to "1",
                "${KernelPaths.policyGovDir(6, "pixutil")}/hispeed_load" to "78",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "20",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "20",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "4000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "48",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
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
            nameAr = "توفير بطارية فائق (SchedSave + Idler)",
            descriptionEn = "Activates 'schedsave' soft ceiling with overload escape, aggressive Adreno Idler (5000µs/12), fast 32ms GPU idle, LPM deep sleep, and batched 20s writeback.",
            descriptionAr = "يفعّل schedsave بسقف مرن مع Adreno Idler موفّر وسكون GPU سريع (32ms) والسكون العميق LPM وتجميع كتابة الذاكرة (20s) لأقصى عمر بطارية.",
            category = "battery",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedsave",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "schedsave",
                "${KernelPaths.policyGovDir(0, "schedsave")}/overload_threshold" to "88",
                "${KernelPaths.policyGovDir(0, "schedsave")}/util_margin" to "105",
                "${KernelPaths.policyGovDir(6, "schedsave")}/overload_threshold" to "90",
                "${KernelPaths.policyGovDir(6, "schedsave")}/util_margin" to "105",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "25",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "12",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "5000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "32",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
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
            descriptionEn = "Native Obsidian BatteryPro V2 defaults: EAS + asymmetric screen-aware schedutil (500/4000 & 1000/2000µs), LPM C3/C4 deep sleep, Adreno Idler, 48ms GPU idle, Deadline I/O & 30s/15s VM.",
            descriptionAr = "إعدادات Obsidian BatteryPro V2 الأصلية: جدولة EAS مع schedutil الذكي (500/4000 و1000/2000µs)، السكون العميق LPM، محرك Adreno Idler، مجدول Deadline، وتجميع VM.",
            category = "stock",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedutil",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "schedutil",
                "${KernelPaths.policyGovDir(0, "schedutil")}/up_rate_limit_us" to "500",
                "${KernelPaths.policyGovDir(0, "schedutil")}/down_rate_limit_us" to "4000",
                "${KernelPaths.policyGovDir(6, "schedutil")}/up_rate_limit_us" to "1000",
                "${KernelPaths.policyGovDir(6, "schedutil")}/down_rate_limit_us" to "2000",
                KernelPaths.LPM_SLEEP_DISABLED to "N",
                KernelPaths.ADRENO_IDLER_ACTIVE to "Y",
                KernelPaths.ADRENO_IDLER_DOWNDIFF to "20",
                KernelPaths.ADRENO_IDLER_IDLEWAIT to "20",
                KernelPaths.ADRENO_IDLER_WORKLOAD to "4000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/idle_timer" to "48",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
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

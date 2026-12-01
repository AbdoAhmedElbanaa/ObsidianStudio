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
            descriptionEn = "Engages Obsidian 'gaming' governor on both clusters, frame-hold stability, Adreno GPU boost, TCP BBR, and snappy input boost.",
            descriptionAr = "يفعّل حاكم gaming على العنقودين مع تثبيت الإطارات، تعزيز Adreno 618، خوارزمية TCP BBR، واستجابة لمس فائقة.",
            category = "gaming",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "gaming",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "gaming",
                "${KernelPaths.policyGovDir(0, "gaming")}/up_rate_limit_us" to "500",
                "${KernelPaths.policyGovDir(0, "gaming")}/down_rate_limit_us" to "15000",
                "${KernelPaths.policyGovDir(0, "gaming")}/hispeed_load" to "70",
                "${KernelPaths.policyGovDir(0, "gaming")}/util_margin" to "1344",
                "${KernelPaths.policyGovDir(0, "gaming")}/frame_hold_us" to "40000",
                "${KernelPaths.policyGovDir(6, "gaming")}/up_rate_limit_us" to "500",
                "${KernelPaths.policyGovDir(6, "gaming")}/down_rate_limit_us" to "20000",
                "${KernelPaths.policyGovDir(6, "gaming")}/hispeed_load" to "65",
                "${KernelPaths.policyGovDir(6, "gaming")}/util_margin" to "1408",
                "${KernelPaths.policyGovDir(6, "gaming")}/frame_hold_us" to "50000",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/throttling" to "0",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "1",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "60",
                KernelPaths.CPUIDLE_GOV to "menu"
            )
        ),
        KernelProfile(
            id = "devkit_compile",
            nameEn = "Dev & Compile",
            nameAr = "برمجة وبناء (DevKit)",
            descriptionEn = "Uses Obsidian 'devkit' governor with EMA smoothing for sustained Termux/Linux builds without thermal collapse.",
            descriptionAr = "يستخدم حاكم devkit بتنعيم EMA للحمل لتحقيق أعلى سرعة بناء وبرمجة مستمرة بدون هبوط حراري مفاجئ.",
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
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "100",
                "${KernelPaths.VM_ROOT}/vfs_cache_pressure" to "60",
                KernelPaths.MGLRU_ENABLED to "7"
            )
        ),
        KernelProfile(
            id = "daily_smooth",
            nameEn = "Daily Smooth",
            nameAr = "سلاسة يومية (PixUtil + Horizon)",
            descriptionEn = "Pairs 'schedhorizon' on LITTLE cores with 'pixutil' on BIG cores for buttery 60/90fps scrolling and great battery.",
            descriptionAr = "يدمج schedhorizon للأنوية الصغيرة مع pixutil للأنوية الكبيرة لسلاسة فائقة في التصفح والواجهة مع بطارية ممتازة.",
            category = "smooth",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedhorizon",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "pixutil",
                "${KernelPaths.policyGovDir(0, "schedhorizon")}/up_delay" to "40",
                "${KernelPaths.policyGovDir(6, "pixutil")}/rt_freq_boost" to "1",
                "${KernelPaths.policyGovDir(6, "pixutil")}/hispeed_load" to "78",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                KernelPaths.TCP_CONG to "bbr",
                "${KernelPaths.VM_ROOT}/swappiness" to "80",
                KernelPaths.MGLRU_ENABLED to "7",
                KernelPaths.CPUIDLE_GOV to "teo"
            )
        ),
        KernelProfile(
            id = "ultra_battery",
            nameEn = "Ultra Battery",
            nameAr = "توفير بطارية فائق (SchedSave)",
            descriptionEn = "Activates Obsidian 'schedsave' with soft ceiling + overload escape, TEO cpuidle, and cool GPU power saving.",
            descriptionAr = "يفعّل حاكم schedsave بسقف مرن ومخرج أمان ضد التهنيج مع cpuidle TEO وتوفير طاقة المعالج الرسومي.",
            category = "battery",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedsave",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "schedsave",
                "${KernelPaths.policyGovDir(0, "schedsave")}/overload_threshold" to "88",
                "${KernelPaths.policyGovDir(0, "schedsave")}/util_margin" to "1088",
                "${KernelPaths.policyGovDir(6, "schedsave")}/overload_threshold" to "90",
                "${KernelPaths.policyGovDir(6, "schedsave")}/util_margin" to "1088",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                KernelPaths.CPUIDLE_GOV to "teo",
                "${KernelPaths.VM_ROOT}/swappiness" to "60"
            )
        ),
        KernelProfile(
            id = "stock_obsidian",
            nameEn = "Stock Obsidian",
            nameAr = "افتراضي Obsidian (Schedutil)",
            descriptionEn = "Clean Obsidian kernel defaults: schedutil on both clusters, balanced thermal & GPU throttling, MGLRU active.",
            descriptionAr = "الإعدادات الافتراضية النظيفة لكيرنل Obsidian باستخدام schedutil المتوازن وتفعيل MGLRU.",
            category = "stock",
            isBuiltIn = true,
            knobs = linkedMapOf(
                "${KernelPaths.policyDir(0)}/scaling_governor" to "schedutil",
                "${KernelPaths.policyDir(6)}/scaling_governor" to "schedutil",
                "${KernelPaths.KGSL_ROOT}/devfreq/governor" to "msm-adreno-tz",
                "${KernelPaths.KGSL_ROOT}/throttling" to "1",
                "${KernelPaths.KGSL_ROOT}/force_no_nap" to "0",
                KernelPaths.TCP_CONG to "cubic",
                KernelPaths.MGLRU_ENABLED to "7",
                KernelPaths.CPUIDLE_GOV to "menu"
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

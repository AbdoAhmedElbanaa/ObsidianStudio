package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.ObsidianIcons
import com.abdoelbanaa.obsidianstudio.ui.theme.LocalIsArabic
import com.abdoelbanaa.obsidianstudio.ui.theme.ObsidianPalette
import com.abdoelbanaa.obsidianstudio.ui.theme.t

enum class TuningSection {
    HUB,
    CPU_GOVERNORS,
    GPU_DEVFREQ,
    MEMORY_ZRAM,
    DISPLAY,
    VIBRATION,
    WAKELOCK_POWER,
    STORAGE_NETWORK,
    THERMAL,
    INTEGRITY_RAW
}

private data class TuningHubCard(
    val section: TuningSection,
    val titleAr: String,
    val titleEn: String,
    val descAr: String,
    val descEn: String,
    val keywords: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun TuningHubScreen(
    vm: ObsidianViewModel,
    activeSection: TuningSection,
    onSelectSection: (TuningSection) -> Unit,
    onOpenWakelock: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {}
) {
    when (activeSection) {
        TuningSection.HUB -> TuningHubOverview(vm) { sec ->
            if (sec == TuningSection.WAKELOCK_POWER) onOpenWakelock()
            else onSelectSection(sec)
        }
        TuningSection.WAKELOCK_POWER -> WakelockPowerScreen(vm, onOpenAiSettings = onOpenAiSettings)
        TuningSection.CPU_GOVERNORS -> CpuTuningScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
        TuningSection.GPU_DEVFREQ -> GpuDevfreqScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
        TuningSection.MEMORY_ZRAM -> MemoryZramScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
        TuningSection.DISPLAY -> DisplayScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
        TuningSection.VIBRATION -> VibrationScreen(vm, onBack = { onSelectSection(TuningSection.HUB) }, onOpenAiSettings = onOpenAiSettings)
        TuningSection.STORAGE_NETWORK -> StorageNetworkScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
        TuningSection.THERMAL -> ThermalScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
        TuningSection.INTEGRITY_RAW -> IntegrityAndRawExplorerScreen(vm, onBack = { onSelectSection(TuningSection.HUB) })
    }
}

@Composable
private fun TuningHubOverview(
    vm: ObsidianViewModel,
    onSelectSection: (TuningSection) -> Unit
) {
    val snap by vm.snapshot.collectAsState()
    val vibCfg by vm.vibrationConfig.collectAsState()
    val isAr = LocalIsArabic.current
    var query by remember { mutableStateOf("") }

    val vibPct = KernelParsers.ulevelToPercent(vibCfg.ulevel)

    val cards = remember(snap.littleGov, snap.bigGov, snap.gpuGov, snap.adrenoIdlerActive, snap.lpmDeepSleepEnabled, snap.wakelockBlockerEnabled, snap.wakelockBlockedRulesCount, snap.wakelockTotalBlockedEvents, snap.zramAlgo, snap.hottestTempC, vibCfg.hasCustomSaved, vibPct, vibCfg.applyOnBoot) {
        listOf(
            TuningHubCard(
                section = TuningSection.CPU_GOVERNORS,
                titleAr = "المعالج والـ 14 Governor والمجدول",
                titleEn = "CPU, 14 Governors & Scheduler",
                descAr = "LITTLE: ${snap.littleGov} · BIG: ${snap.bigGov} · EAS وLPM C3/C4 وكل Parameters وSchedTune وUCLAMP",
                descEn = "LITTLE: ${snap.littleGov} · BIG: ${snap.bigGov} · EAS, LPM C3/C4 deep sleep, governor params, SchedTune & UCLAMP",
                keywords = "cpu governor gaming devkit schedhorizon pixutil schedsave elementalx alucard schedutil interactive ondemand boost idle lpm eas c3 c4 uclamp stune freq معالج تردد سكون",
                icon = ObsidianIcons.Cpu,
                accent = ObsidianPalette.Amethyst
            ),
            TuningHubCard(
                section = TuningSection.GPU_DEVFREQ,
                titleAr = "المعالج الرسومي Adreno 618 وAdreno Idler",
                titleEn = "GPU Adreno 618, Idler & Devfreq",
                descAr = "${snap.gpuFreqMhz} MHz · ${snap.gpuGov}${if (snap.adrenoIdlerActive) " · Adreno Idler ON" else ""} · مستويات الطاقة ونواقل DDR/LLCC",
                descEn = "${snap.gpuFreqMhz} MHz · ${snap.gpuGov}${if (snap.adrenoIdlerActive) " · Adreno Idler ON" else ""} · Adreno Idler, power levels & DDR/LLCC buses",
                keywords = "gpu adreno idler kgsl devfreq pwrlevel throttling bus ddr llcc رسومي جرافيك بطارية",
                icon = ObsidianIcons.Gpu,
                accent = ObsidianPalette.Coral
            ),
            TuningHubCard(
                section = TuningSection.MEMORY_ZRAM,
                titleAr = "الذاكرة وZRAM وMGLRU وPSI",
                titleEn = "Memory, ZRAM, MGLRU & VM",
                descAr = "ZRAM ${snap.zramDiskMb}MB (${snap.zramAlgo}) · MGLRU · swappiness · vfs_cache · drop caches",
                descEn = "ZRAM ${snap.zramDiskMb}MB (${snap.zramAlgo}) · MGLRU bitmask · PSI stalls · Full VM sysctls",
                keywords = "ram memory zram lz4 lz4kd lz4hc mglru lru_gen vm swappiness dirty psi ذاكرة رام",
                icon = ObsidianIcons.Memory,
                accent = ObsidianPalette.Cyan
            ),
            TuningHubCard(
                section = TuningSection.DISPLAY,
                titleAr = "الشاشة والألوان (KCAL ومانع الوميض)",
                titleEn = "Display (KCAL Color & Anti-Flicker)",
                descAr = "معايرة ألوان RGB والتشبع والتباين والسطوع مع معاينة حية + مانع الوميض DC Dimming ومعلومات اللوحة",
                descEn = "Live RGB/Saturation/Contrast/Hue KCAL calibration, Anti-Flicker DC dimming & panel backlight telemetry",
                keywords = "display screen kcal color rgb saturation contrast hue anti flicker dc dimming backlight شاشة الوان سطوع وميض",
                icon = ObsidianIcons.Display,
                accent = ObsidianPalette.Emerald
            ),
            TuningHubCard(
                section = TuningSection.VIBRATION,
                titleAr = "الاهتزاز والمحرك الخطي (AW8624 Studio)",
                titleEn = "Vibration & AW8624 Haptics Studio",
                descAr = if (vibCfg.hasCustomSaved) {
                    "محفوظ (${vibPct}%${if (vibCfg.applyOnBoot) " · تلقائي عند الإقلاع" else ""}) · قوة AW8624، شدة كل فئة، البروفايلات، ومختبر الاهتزاز"
                } else {
                    "تحكم مستقل وحفظ دائم لقوة AW8624 والفرملة وشدة الرنين والإشعارات واللمس والبروفايلات ومختبر الاهتزاز"
                },
                descEn = if (vibCfg.hasCustomSaved) {
                    "Saved (${vibPct}%${if (vibCfg.applyOnBoot) " · Boot Restore ON" else ""}) · AW8624 gain/brake, per-category intensities, presets & tester"
                } else {
                    "Dedicated persistent AW8624 motor tuning, per-category Android intensities, custom presets & haptic tester"
                },
                keywords = "vibration haptic vibrator aw8624 motor gain ulevel brake intensity ring notification keyboard click اهتزاز فيبريشن هزاز نقر",
                icon = ObsidianIcons.Haptics,
                accent = ObsidianPalette.Amethyst
            ),
            TuningHubCard(
                section = TuningSection.WAKELOCK_POWER,
                titleAr = "استوديو Wakelock والتحكم الشامل بالطاقة",
                titleEn = "Wakelock Blocker & Full Power Studio",
                descAr = if (snap.wakelockBlockerEnabled && snap.wakelockBlockedRulesCount > 0) {
                    "نشط (${snap.wakelockBlockedRulesCount} قاعدة · ${snap.wakelockTotalBlockedEvents} حجب) · اختبار سكون ليلي Δ · LPM · Doze · AppOps"
                } else {
                    "حجب Wakelocks الكيرنل بأمان، اختبار السكون Δ، سبب آخر استيقاظ، LPM وWorkqueue وDoze وصلاحيات التطبيقات"
                },
                descEn = if (snap.wakelockBlockerEnabled && snap.wakelockBlockedRulesCount > 0) {
                    "Active (${snap.wakelockBlockedRulesCount} rules · ${snap.wakelockTotalBlockedEvents} blocked) · Overnight Δ · LPM · Doze · AppOps"
                } else {
                    "Safe kernel wakelock blocker, overnight Δ sleep test, wakeup reasons, LPM/suspend, Doze & per-app AppOps"
                },
                keywords = "wakelock weaklock wakeup boeffla blocker sleep deep doze deviceidle appops power lpm suspend workqueue alarm سكون طاقة بطارية حجب موقظات",
                icon = ObsidianIcons.Wakelock,
                accent = ObsidianPalette.Cyan
            ),
            TuningHubCard(
                section = TuningSection.STORAGE_NETWORK,
                titleAr = "التخزين والـ I/O وF2FS والشبكة TCP",
                titleEn = "Storage I/O, F2FS & TCP Network",
                descAr = "مجدول الإدخال/الإخراج Deadline/CFQ/Noop وRead-Ahead وFSTRIM + خوارزمية TCP BBR/Westwood/Cubic وBPF وWireGuard",
                descEn = "Block schedulers (Deadline/CFQ/Noop), read_ahead_kb, F2FS GC, FSTRIM + TCP BBR/Cubic/Westwood, qdisc, BPF & WireGuard",
                keywords = "storage io scheduler deadline cfq noop f2fs fstrim network tcp bbr cubic westwood wireguard bpf تخزين شبكة نت",
                icon = ObsidianIcons.Storage,
                accent = ObsidianPalette.Amber
            ),
            TuningHubCard(
                section = TuningSection.THERMAL,
                titleAr = "الحرارة ومصفوفة المستشعرات",
                titleEn = "Thermal Matrix & Sensor Control",
                descAr = "أعلى حرارة الآن: ${"%.1f".format(snap.hottestTempC)}°C · عرض كل thermal_zones وتعديل حاكم الحرارة وXiaomi sconfig",
                descEn = "Peak now: ${"%.1f".format(snap.hottestTempC)}°C · All thermal_zones, zone governors & Xiaomi sconfig profiles",
                keywords = "thermal temp sensor sconfig throttling step_wise حرارة مستشعر",
                icon = ObsidianIcons.Thermal,
                accent = ObsidianPalette.Coral
            ),
            TuningHubCard(
                section = TuningSection.INTEGRITY_RAW,
                titleAr = "أمان Obsidian وKazeSU/SuSFS ومتصفح sysfs الخام",
                titleEn = "Obsidian Integrity, KazeSU/SuSFS & Raw Sysfs",
                descAr = "فحص حالة KazeSU وSuSFS وNoMount وSELinux + متصفح وتعديل أي مسار /sys أو /proc/sys ومشغّل السكربتات",
                descEn = "KazeSU, SuSFS, NoMount, SELinux inspector + Raw /sys & /proc/sys explorer, bookmarks & shell runner",
                keywords = "ksu kazesu susfs nomount selinux sysfs sysctl raw script terminal shell روت امان سكربت",
                icon = ObsidianIcons.Shield,
                accent = ObsidianPalette.Amethyst
            )
        )
    }

    val filtered = remember(query, cards) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) cards
        else cards.filter {
            it.titleAr.lowercase().contains(q) ||
                it.titleEn.lowercase().contains(q) ||
                it.keywords.contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = t("مركز التحكم الكامل بالكيرنل", "Kernel Control Hub"),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    placeholder = {
                        Text(t("ابحث في كل الأقسام (gaming, zram, kcal, bbr...)", "Search all subsystems (gaming, zram, kcal, bbr...)"))
                    }
                )
            }
        }

        items(filtered) { card ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { onSelectSection(card.section) },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, card.accent.copy(alpha = 0.28f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(card.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(card.icon, contentDescription = null, tint = card.accent, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) card.titleAr else card.titleEn,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isAr) card.descAr else card.descEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

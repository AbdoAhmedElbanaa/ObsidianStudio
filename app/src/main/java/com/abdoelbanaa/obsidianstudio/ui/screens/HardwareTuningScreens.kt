package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

// ============================================================================
// 1. GPU (ADRENO 618 KGSL) & DEVFREQ BUSES
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpuDevfreqScreen(vm: ObsidianViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshGpu() }
    val gpu by vm.gpuState.collectAsState()
    val snap by vm.snapshot.collectAsState()
    val hist by vm.history.collectAsState()
    val displayGpuTempC = if (gpu.tempC > 1f) gpu.tempC else snap.gpuTempC

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("المعالج الرسومي Adreno وDevfreq", "Adreno GPU & Devfreq Buses"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshGpu() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ObsidianCard {
                    SectionHeader(
                        title = gpu.model.ifBlank { "Adreno 618 (KGSL)" },
                        subtitle = "${gpu.curClockMhz} MHz · ${t("استهلاك", "Busy")} ${gpu.busyPct.toInt()}% · ${fmtTemp(displayGpuTempC)} · ${t("إعادة تعيين", "Resets")}: ${gpu.resetCount}",
                        icon = ObsidianIcons.Gpu,
                        accent = ObsidianPalette.Coral
                    )
                    Spacer(Modifier.height(10.dp))
                    LiveLineChart(values = hist.gpuBusy, lineColor = ObsidianPalette.Coral, minY = 0f, maxY = 100f, height = 88.dp, unitSuffix = "%")

                    Spacer(Modifier.height(10.dp))
                    ChipSelectorRow(
                        title = t("حاكم المعالج الرسومي (GPU Governor)", "GPU Devfreq Governor"),
                        options = gpu.availableGovernors,
                        selected = gpu.governor,
                        onSelect = { gov ->
                            vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/devfreq/governor", gov, "GPU Governor") { vm.refreshGpu() }
                        }
                    )
                    ChipSelectorRow(
                        title = "${t("أدنى تردد GPU", "Min GPU Clock")}: ${gpu.minClockMhz} MHz",
                        options = gpu.availableFreqsMhz.map { it.toString() },
                        selected = gpu.minClockMhz.toString(),
                        labelTransform = { "$it MHz" },
                        onSelect = { mhz ->
                            vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/min_clock_mhz", mhz, "GPU Min MHz") { vm.refreshGpu() }
                        }
                    )
                    ChipSelectorRow(
                        title = "${t("أقصى تردد GPU", "Max GPU Clock")}: ${gpu.maxClockMhz} MHz",
                        options = gpu.availableFreqsMhz.map { it.toString() },
                        selected = gpu.maxClockMhz.toString(),
                        labelTransform = { "$it MHz" },
                        onSelect = { mhz ->
                            vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/max_clock_mhz", mhz, "GPU Max MHz") { vm.refreshGpu() }
                        }
                    )
                }
            }

            if (gpu.adrenoIdlerSupported) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("محرك توفير GPU (Adreno Idler)", "Adreno Idler (GPU Power Saver)"),
                            subtitle = t(
                                "يخفض Adreno 618 سريعاً إلى 267MHz في التصفح والفيديو ويعيد كامل الأداء فوراً في الألعاب",
                                "Steps Adreno 618 down to 267 MHz on light UI/video and yields immediately to TZ in games"
                            ),
                            icon = ObsidianIcons.Leaf,
                            accent = ObsidianPalette.Emerald,
                            trailing = {
                                StatusPill(
                                    text = if (gpu.adrenoIdlerActive) t("نشط", "ON") else t("متوقف", "OFF"),
                                    color = if (gpu.adrenoIdlerActive) ObsidianPalette.Emerald else ObsidianPalette.Amber
                                )
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = { vm.applyAdrenoIdlerPreset("BatteryPro Balanced", true, 20, 20, 4000L) },
                                label = { Text(t("متوازن BatteryPro", "BatteryPro")) }
                            )
                            AssistChip(
                                onClick = { vm.applyAdrenoIdlerPreset("Ultra Battery", true, 25, 12, 5000L) },
                                label = { Text(t("توفير أقصى", "Ultra Battery")) }
                            )
                            AssistChip(
                                onClick = { vm.applyAdrenoIdlerPreset("Gaming (Off)", false, 20, 20, 4000L) },
                                label = { Text(t("تعطيل للألعاب", "Gaming Off")) }
                            )
                        }
                        ToggleSettingRow(
                            title = t("تفعيل Adreno Idler", "Enable Adreno Idler"),
                            subtitle = "adreno_idler/parameters/adreno_idler_active",
                            checked = gpu.adrenoIdlerActive,
                            onCheckedChange = { vm.setAdrenoIdlerActive(it) }
                        )
                        if (gpu.adrenoIdlerActive) {
                            SliderSettingRow(
                                title = t("عتبة الخمول (idleworkload)", "Idle Workload Ceiling (µs)"),
                                subtitle = t("أقصى زمن انشغال GPU يُعد حملاً خفيفاً (الافتراضي 4000)", "Max GPU busy µs treated as light load (default 4000)"),
                                value = gpu.adrenoIdlerWorkload.toFloat().coerceIn(500f, 10000f),
                                valueRange = 500f..10000f,
                                valueLabel = "${gpu.adrenoIdlerWorkload} µs",
                                onValueChangeFinished = { v ->
                                    vm.writeKernelNode(
                                        KernelPaths.ADRENO_IDLER_WORKLOAD,
                                        v.roundToInt().toString(),
                                        "adreno_idler_idleworkload"
                                    ) { vm.refreshGpu() }
                                }
                            )
                            SliderSettingRow(
                                title = t("عينات الانتظار قبل الخفض (idlewait)", "Idle Wait Samples"),
                                subtitle = t("عدد فترات الفحص الخفيفة قبل الخفض لـ 267MHz (الافتراضي 20)", "Consecutive light samples before downclocking (default 20)"),
                                value = gpu.adrenoIdlerIdleWait.toFloat().coerceIn(1f, 60f),
                                valueRange = 1f..60f,
                                valueLabel = "${gpu.adrenoIdlerIdleWait}",
                                onValueChangeFinished = { v ->
                                    vm.writeKernelNode(
                                        KernelPaths.ADRENO_IDLER_IDLEWAIT,
                                        v.roundToInt().toString(),
                                        "adreno_idler_idlewait"
                                    ) { vm.refreshGpu() }
                                }
                            )
                            SliderSettingRow(
                                title = t("فارق الهبوط النسبي (downdifferential)", "Down Differential (%)"),
                                subtitle = t("نسبة الحمل التي تسمح بالهبوط الأسرع (الافتراضي 20%)", "Load % threshold for faster step-down (default 20%)"),
                                value = gpu.adrenoIdlerDownDiff.toFloat().coerceIn(0f, 50f),
                                valueRange = 0f..50f,
                                valueLabel = "${gpu.adrenoIdlerDownDiff}%",
                                onValueChangeFinished = { v ->
                                    vm.writeKernelNode(
                                        KernelPaths.ADRENO_IDLER_DOWNDIFF,
                                        v.roundToInt().toString(),
                                        "adreno_idler_downdifferential"
                                    ) { vm.refreshGpu() }
                                }
                            )
                        }
                    }
                }
            }

            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("إعدادات KGSL المتقدمة للألعاب والطاقة", "Advanced KGSL Power & Gaming Locks"),
                        subtitle = "PwrLevels: min=${gpu.minPwrlevel} / max=${gpu.maxPwrlevel} / thermal=${gpu.thermalPwrlevel}",
                        icon = ObsidianIcons.Rocket,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))
                    SliderSettingRow(
                        title = t("مؤقت سكون GPU (idle_timer)", "GPU Idle Timer (ms)"),
                        value = gpu.idleTimer.toFloat(),
                        valueRange = 10f..2000f,
                        valueLabel = "${gpu.idleTimer} ms",
                        onValueChangeFinished = {
                            vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/idle_timer", it.roundToInt().toString(), "GPU idle_timer") { vm.refreshGpu() }
                        }
                    )
                    ToggleSettingRow(t("الخنق الحراري للرسوميات (throttling)", "GPU Thermal Throttling"), "kgsl-3d0/throttling", gpu.throttling, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/throttling", if (it) "1" else "0", "GPU throttling") { vm.refreshGpu() }
                    })
                    ToggleSettingRow(t("تدرج الطاقة التلقائي (pwrscale)", "Dynamic Power Scaling"), "kgsl-3d0/pwrscale", gpu.pwrscale, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/pwrscale", if (it) "1" else "0", "GPU pwrscale") { vm.refreshGpu() }
                    })
                    ToggleSettingRow(t("فصل الناقل (bus_split)", "Bus Split"), "kgsl-3d0/bus_split", gpu.busSplit, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/bus_split", if (it) "1" else "0", "GPU bus_split") { vm.refreshGpu() }
                    })
                    ToggleSettingRow(t("منع السبات القصير (force_no_nap)", "Force No Nap (Lower Gaming Latency)"), "kgsl-3d0/force_no_nap", gpu.forceNoNap, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/force_no_nap", if (it) "1" else "0", "GPU force_no_nap") { vm.refreshGpu() }
                    })
                    ToggleSettingRow("force_clk_on", t("إبقاء ساعة GPU نشطة دائماً", "Keep GPU clock always enabled"), gpu.forceClkOn, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/force_clk_on", if (it) "1" else "0", "GPU force_clk_on") { vm.refreshGpu() }
                    })
                    ToggleSettingRow("force_bus_on", t("إبقاء ناقل GPU نشطاً", "Keep GPU bus always enabled"), gpu.forceBusOn, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/force_bus_on", if (it) "1" else "0", "GPU force_bus_on") { vm.refreshGpu() }
                    })
                    ToggleSettingRow("force_rail_on", t("إبقاء خط الطاقة نشطاً", "Keep GPU rail always enabled"), gpu.forceRailOn, {
                        vm.writeKernelNode("${KernelPaths.KGSL_ROOT}/force_rail_on", if (it) "1" else "0", "GPU force_rail_on") { vm.refreshGpu() }
                    })
                }
            }

            if (gpu.devfreqBuses.isNotEmpty()) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("نواقل الذاكرة والـ Devfreq (DDR / LLCC / Memlat)", "Devfreq Bus Monitors (DDR / LLCC / Memlat)"),
                            subtitle = "${gpu.devfreqBuses.size} ${t("ناقل نشط", "active buses")}",
                            icon = ObsidianIcons.Tune,
                            accent = ObsidianPalette.Cyan
                        )
                        Spacer(Modifier.height(8.dp))
                        for (bus in gpu.devfreqBuses) {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Text(bus.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "cur=${bus.curFreq} · min=${bus.minFreq} · max=${bus.maxFreq} · gov=${bus.governor}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (bus.availableGovernors.isNotEmpty()) {
                                    ChipSelectorRow(
                                        title = t("حاكم الناقل", "Bus Governor"),
                                        options = bus.availableGovernors,
                                        selected = bus.governor,
                                        onSelect = { g ->
                                            vm.writeKernelNode("${bus.path}/governor", g, "${bus.name} gov") { vm.refreshGpu() }
                                        }
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// 2. MEMORY, ZRAM (lz4/lz4kd/lz4hc), MGLRU, PSI & VM
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryZramScreen(vm: ObsidianViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshMemory() }
    val mem by vm.memState.collectAsState()
    val busy by vm.busy.collectAsState()

    var selectedZramMb by remember(mem.zramDiskSizeMb) { mutableIntStateOf(mem.zramDiskSizeMb.coerceAtLeast(1024)) }
    var selectedZramAlgo by remember(mem.zramAlgo) { mutableStateOf(mem.zramAlgo.ifBlank { "lz4" }) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("الذاكرة وZRAM وMGLRU", "Memory, ZRAM & MGLRU"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshMemory() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("إدارة ZRAM المتقدمة (LZ4 / LZ4KD / LZ4HC)", "ZRAM Studio (LZ4 / LZ4KD / LZ4HC)"),
                        subtitle = "${t("نسبة الضغط الفعلية", "Live Compression Ratio")}: ${String.format(Locale.US, "%.2fx", mem.zramRatio)}",
                        icon = ObsidianIcons.Memory,
                        accent = ObsidianPalette.Cyan
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniKpiBox(t("أصلي", "Original"), "${"%.0f".format(mem.zramOrigMb)} MB", accent = ObsidianPalette.Amethyst, modifier = Modifier.weight(1f))
                        MiniKpiBox(t("مضغوط", "Compressed"), "${"%.0f".format(mem.zramComprMb)} MB", accent = ObsidianPalette.Emerald, modifier = Modifier.weight(1f))
                        MiniKpiBox(t("حجم القرص", "Disksize"), "${mem.zramDiskSizeMb} MB", subValue = mem.zramAlgo, accent = ObsidianPalette.Cyan, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    ChipSelectorRow(
                        title = t("خوارزمية الضغط", "Compression Algorithm"),
                        options = mem.availableZramAlgos.ifEmpty { listOf("lz4", "lz4kd", "lz4hc") },
                        selected = selectedZramAlgo,
                        onSelect = { selectedZramAlgo = it }
                    )
                    ChipSelectorRow(
                        title = t("حجم ZRAM المطلوب", "Target ZRAM Size"),
                        options = listOf("1024", "2048", "3072", "4096", "6144"),
                        selected = selectedZramMb.toString(),
                        labelTransform = { "${it.toInt() / 1024} GB" },
                        onSelect = { selectedZramMb = it.toInt() }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.applyZramConfig(selectedZramMb, selectedZramAlgo) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(t("إعادة بناء ZRAM", "Apply ZRAM"))
                        }
                        FilledTonalButton(onClick = { vm.compactZram() }) {
                            Text(t("ضغط", "Compact"))
                        }
                        FilledTonalButton(onClick = { vm.dropCaches() }) {
                            Text(t("مسح الكاش", "Drop Cache"))
                        }
                    }
                }
            }

            // MGLRU Card
            if (mem.mglruSupported) {
                item {
                    val bit0 = (mem.mglruMask and 1) != 0
                    val bit1 = (mem.mglruMask and 2) != 0
                    val bit2 = (mem.mglruMask and 4) != 0
                    ObsidianCard {
                        SectionHeader(
                            title = t("إدارة الذاكرة متعددة الأجيال (MGLRU)", "Multi-Gen LRU (MGLRU)"),
                            subtitle = "lru_gen/enabled = ${mem.mglruMask} · ${t("مغلق افتراضياً في BatteryPro لتفادي تقطيع الاسترداد", "OFF by default in BatteryPro for stall-free reclaim")}",
                            icon = ObsidianIcons.Tune,
                            accent = ObsidianPalette.Emerald
                        )
                        ToggleSettingRow(t("تفعيل نواة MGLRU (Bit 1)", "MGLRU Core (Bit 1)"), "lru_gen bit 0x1", bit0, { on ->
                            val next = if (on) (mem.mglruMask or 1) else (mem.mglruMask and 1.inv())
                            vm.writeKernelNode(KernelPaths.MGLRU_ENABLED, next.toString(), "MGLRU mask") { vm.refreshMemory() }
                        })
                        ToggleSettingRow(t("مسح جدول الصفحات (Bit 2)", "Page Table Walk (Bit 2)"), "lru_gen bit 0x2", bit1, { on ->
                            val next = if (on) (mem.mglruMask or 2) else (mem.mglruMask and 2.inv())
                            vm.writeKernelNode(KernelPaths.MGLRU_ENABLED, next.toString(), "MGLRU mask") { vm.refreshMemory() }
                        })
                        ToggleSettingRow(t("تصفير المراجع (Bit 4)", "Clear Non-Leaf Refs (Bit 4)"), "lru_gen bit 0x4", bit2, { on ->
                            val next = if (on) (mem.mglruMask or 4) else (mem.mglruMask and 4.inv())
                            vm.writeKernelNode(KernelPaths.MGLRU_ENABLED, next.toString(), "MGLRU mask") { vm.refreshMemory() }
                        })
                        SliderSettingRow(
                            title = t("حماية Thrashing (min_ttl_ms)", "Thrashing Protection (min_ttl_ms)"),
                            value = mem.mglruMinTtlMs.toFloat(),
                            valueRange = 0f..5000f,
                            valueLabel = "${mem.mglruMinTtlMs} ms",
                            onValueChangeFinished = {
                                vm.writeKernelNode(KernelPaths.MGLRU_MIN_TTL, it.roundToInt().toString(), "MGLRU min_ttl_ms") { vm.refreshMemory() }
                            }
                        )
                    }
                }
            }

            // VM Sysctls
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("معاملات الذاكرة الافتراضية (VM Sysctls)", "Virtual Memory (VM) Parameters"),
                        subtitle = "/proc/sys/vm/*",
                        icon = ObsidianIcons.Code,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))
                    for ((k, v) in mem.vmParams) {
                        val desc = when (k) {
                            "swappiness" -> t("ميل الكيرنل لاستخدام ZRAM/Swap (0–200)", "Kernel preference for ZRAM/Swap (0–200)")
                            "vfs_cache_pressure" -> t("معدل استرداد كاش الملفات والمسارات", "Reclaim tendency for dentry/inode caches")
                            "dirty_ratio" -> t("أقصى نسبة صفحات غير مكتوبة قبل التزامن", "Max % dirty RAM before synchronous writeback")
                            "dirty_background_ratio" -> t("نسبة بدء الكتابة الخلفية على التخزين", "Threshold % to start background flush")
                            "dirty_expire_centisecs" -> t("عمر الصفحات قبل فرض الكتابة (0.01 ثانية)", "Dirty page expiration age (centisecs)")
                            "dirty_writeback_centisecs" -> t("فاصل تجميع الكتابة الخلفية (افتراضي BatteryPro: 1500 = 15s)", "Background writeback batch interval (BatteryPro default: 1500 = 15s)")
                            "stat_interval" -> t("فاصل تحديث إحصاءات الذاكرة (افتراضي BatteryPro: 30s لتوفير السكون)", "VM stat counter flush interval (BatteryPro default: 30s)")
                            "min_free_kbytes" -> t("الذاكرة المحجوزة للطوارئ (KB)", "Reserved emergency free memory (KB)")
                            "watermark_scale_factor" -> t("حساسية استيقاظ kswapd (10–1000)", "kswapd wakeup aggressiveness")
                            else -> "/proc/sys/vm/$k"
                        }
                        EditableValueRow(k, desc, v) { nv ->
                            vm.writeKernelNode("${KernelPaths.VM_ROOT}/$k", nv, "vm.$k") { vm.refreshMemory() }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// 3. DISPLAY (STANDALONE KCAL & ANTI-FLICKER / DC DIMMING)
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DisplayScreen(vm: ObsidianViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshDisplay() }
    val disp by vm.displayState.collectAsState()
    val dispCfg by vm.displayConfig.collectAsState()

    var r by remember(disp.kcalRed) { mutableIntStateOf(disp.kcalRed) }
    var g by remember(disp.kcalGreen) { mutableIntStateOf(disp.kcalGreen) }
    var b by remember(disp.kcalBlue) { mutableIntStateOf(disp.kcalBlue) }
    var kMin by remember(disp.kcalMin) { mutableIntStateOf(disp.kcalMin) }
    var sat by remember(disp.kcalSat) { mutableIntStateOf(disp.kcalSat) }
    var vVal by remember(disp.kcalVal) { mutableIntStateOf(disp.kcalVal) }
    var cont by remember(disp.kcalCont) { mutableIntStateOf(disp.kcalCont) }
    var hue by remember(disp.kcalHue) { mutableIntStateOf(disp.kcalHue) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("الشاشة والألوان (KCAL)", "Display & KCAL Studio"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshDisplay() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // KCAL Color Calibration
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("معايرة ألوان الشاشة (KCAL)", "KCAL Color Calibration"),
                        subtitle = if (disp.kcalSupported) "/sys/devices/platform/kcal_ctrl.0" else t("غير مدعوم على هذا الجهاز", "KCAL node not found"),
                        icon = ObsidianIcons.Display,
                        accent = ObsidianPalette.Emerald
                    )
                    Spacer(Modifier.height(10.dp))
                    KcalColorPreviewCard(r, g, b, sat, vVal, cont)
                    Spacer(Modifier.height(10.dp))

                    // Curated KCAL Presets
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(onClick = { vm.applyKcalPreset(256, 256, 256, 255, 255, 255, 0, 35) }, label = { Text(t("افتراضي", "Stock")) })
                        AssistChip(onClick = { vm.applyKcalPreset(256, 252, 248, 285, 258, 265, 0, 35) }, label = { Text(t("حيوي AMOLED", "Vivid")) })
                        AssistChip(onClick = { vm.applyKcalPreset(250, 248, 240, 265, 255, 260, 0, 35) }, label = { Text(t("سينما D65", "Cinema")) })
                        AssistChip(onClick = { vm.applyKcalPreset(256, 224, 185, 248, 250, 252, 0, 35) }, label = { Text(t("ليلي دافئ", "Warm Night")) })
                        AssistChip(onClick = { vm.applyKcalPreset(246, 252, 256, 270, 255, 260, 0, 35) }, label = { Text(t("بارد حاد", "Crisp Cool")) })
                    }

                    ToggleSettingRow(t("تفعيل KCAL", "Enable KCAL"), "kcal_enable", disp.kcalEnabled, { on ->
                        vm.setKcalEnabled(on)
                    })

                    SliderSettingRow(t("الأحمر (Red)", "Red"), "", r.toFloat(), 35f..256f, "$r", {
                        r = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("الأخضر (Green)", "Green"), "", g.toFloat(), 35f..256f, "$g", {
                        g = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("الأزرق (Blue)", "Blue"), "", b.toFloat(), 35f..256f, "$b", {
                        b = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("أدنى قيمة لونية (Min RGB)", "Minimum RGB Floor"), "kcal_min", kMin.toFloat(), 20f..200f, "$kMin", {
                        kMin = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("التشبع (Saturation)", "Saturation"), "", sat.toFloat(), 128f..383f, "$sat", {
                        sat = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("السطوع اللوني (Value)", "Value"), "", vVal.toFloat(), 128f..383f, "$vVal", {
                        vVal = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("التباين (Contrast)", "Contrast"), "", cont.toFloat(), 128f..383f, "$cont", {
                        cont = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                    SliderSettingRow(t("الدرجة اللونية (Hue)", "Hue"), "", hue.toFloat(), 0f..1536f, "$hue", {
                        hue = it.roundToInt(); vm.applyKcalPreset(r, g, b, sat, vVal, cont, hue, kMin)
                    })
                }
            }

            // Anti-Flicker / DC Dimming
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("مانع الوميض (Anti-Flicker / DC Dimming)", "Anti-Flicker & Panel Telemetry"),
                        subtitle = disp.panelInfo.ifBlank { "Backlight ${disp.brightness} / ${disp.maxBrightness}" },
                        icon = ObsidianIcons.Display,
                        accent = ObsidianPalette.Cyan
                    )
                    if (disp.antiFlickerSupported) {
                        ToggleSettingRow(
                            title = t("تفعيل DC Dimming", "Enable DC Dimming"),
                            subtitle = "anti_flicker/dc · ${disp.antiFlickerStatus}",
                            checked = disp.antiFlickerDc > 0,
                            onCheckedChange = { on -> vm.setAntiFlickerDc(on) }
                        )
                        EditableValueRow("anti_flicker/mode", t("وضع مانع الوميض", "Anti-flicker hardware mode"), disp.antiFlickerMode.toString()) { raw ->
                            raw.toIntOrNull()?.let { vm.setAntiFlickerMode(it) }
                        }
                        EditableValueRow("anti_flicker/threshold", t("عتبة التفعيل", "Brightness activation threshold"), disp.antiFlickerThreshold.toString()) { raw ->
                            raw.toIntOrNull()?.let { vm.setAntiFlickerThreshold(it) }
                        }
                    } else {
                        Text(
                            t("عقدة anti_flicker غير ظاهرة، السطوع الحالي: ${disp.brightness}/${disp.maxBrightness}", "anti_flicker node not exposed; Backlight: ${disp.brightness}/${disp.maxBrightness}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Optional Display Persistence
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("حفظ إعدادات الشاشة عند الإقلاع", "Display Boot Persistence"),
                        subtitle = t("اختياري ومغلق افتراضياً لعدم التعارض مع XiaomiParts", "Optional (OFF by default to avoid conflicting with XiaomiParts)"),
                        icon = ObsidianIcons.Shield,
                        accent = ObsidianPalette.Emerald
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(
                        title = t("تطبيق الشاشة تلقائياً عند إعادة التشغيل", "Apply Display Settings on Boot"),
                        subtitle = if (dispCfg.hasCustomSaved) t("إعدادات KCAL/DC محفوظة وجاهزة", "Saved KCAL/DC snapshot ready") else t("سيتم حفظ القيم الحالية عند التفعيل", "Captures current display values when enabled"),
                        checked = dispCfg.applyOnBoot,
                        onCheckedChange = { vm.setDisplayApplyOnBoot(it) }
                    )
                    Spacer(Modifier.height(6.dp))
                    FilledTonalButton(
                        onClick = { vm.saveAndApplyDisplayNow() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t("حفظ وتطبيق إعدادات الشاشة الآن", "Save & Apply Display Settings Now"))
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// 4. STORAGE I/O + F2FS + NETWORK TCP / WIREGUARD / BPF
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageNetworkScreen(vm: ObsidianViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshStorageNetwork() }
    val sn by vm.storageNet.collectAsState()
    val busy by vm.busy.collectAsState()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("التخزين I/O والشبكة TCP", "Storage I/O & TCP Network"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshStorageNetwork() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Network & TCP
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("الشبكة وخوارزميات TCP وBPF", "Network, TCP Congestion & BPF JIT"),
                        subtitle = "RX ${"%.1f".format(sn.rxTotalMb)} MB · TX ${"%.1f".format(sn.txTotalMb)} MB · BPF JIT: ${sn.bpfJitEnabled.ifBlank { "ON" }}",
                        icon = ObsidianIcons.Network,
                        accent = ObsidianPalette.Cyan
                    )
                    Spacer(Modifier.height(8.dp))
                    ChipSelectorRow(
                        title = t("خوارزمية ازدحام TCP (BBR / Cubic / Westwood)", "TCP Congestion Control"),
                        options = sn.availableTcpCongestions.ifEmpty { listOf("cubic", "bbr", "westwood") },
                        selected = sn.tcpCongestion,
                        onSelect = { algo ->
                            vm.writeKernelNode(KernelPaths.TCP_CONG, algo, "TCP Congestion") { vm.refreshStorageNetwork() }
                        }
                    )
                    if (sn.defaultQdisc.isNotBlank()) {
                        ChipSelectorRow(
                            title = t("مجدول الحزم الافتراضي (default_qdisc)", "Default Qdisc"),
                            options = listOf("fq_codel", "pfifo_fast", "fq", "htb"),
                            selected = sn.defaultQdisc,
                            onSelect = { q ->
                                vm.writeKernelNode(KernelPaths.DEFAULT_QDISC, q, "default_qdisc") { vm.refreshStorageNetwork() }
                            }
                        )
                    }
                    if (sn.wireGuardInterfaces.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        StatusPill("WireGuard: ${sn.wireGuardInterfaces.joinToString()}", ObsidianPalette.Emerald)
                    }
                    Spacer(Modifier.height(6.dp))
                    for ((k, v) in sn.netSysctls) {
                        val path = if (k == "rmem_max" || k == "wmem_max") "/proc/sys/net/core/$k" else "/proc/sys/net/ipv4/$k"
                        EditableValueRow(k, path, v) { nv ->
                            vm.writeKernelNode(path, nv, k) { vm.refreshStorageNetwork() }
                        }
                    }
                }
            }

            // Storage Block Devices
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("التخزين ومجدولات I/O (UFS / eMMC)", "Block Storage & I/O Schedulers"),
                        subtitle = "${sn.blockDevices.size} ${t("وحدة تخزين", "block devices")}",
                        icon = ObsidianIcons.Storage,
                        accent = ObsidianPalette.Amber,
                        trailing = {
                            FilledTonalButton(onClick = { vm.runFstrim() }, enabled = !busy) {
                                Text("FSTRIM")
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    for (dev in sn.blockDevices) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text("/dev/block/${dev.name}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            ChipSelectorRow(
                                title = t("مجدول I/O", "I/O Scheduler"),
                                options = dev.availableSchedulers,
                                selected = dev.scheduler,
                                onSelect = { sc ->
                                    vm.writeKernelNode("${dev.path}/scheduler", sc, "${dev.name} scheduler") { vm.refreshStorageNetwork() }
                                }
                            )
                            ChipSelectorRow(
                                title = "${t("القراءة المسبقة (read_ahead_kb)", "Read-Ahead")}: ${dev.readAheadKb} KB",
                                options = listOf("128", "256", "512", "1024", "2048"),
                                selected = dev.readAheadKb.toString(),
                                labelTransform = { "$it KB" },
                                onSelect = { kb ->
                                    vm.writeKernelNode("${dev.path}/read_ahead_kb", kb, "${dev.name} read_ahead") { vm.refreshStorageNetwork() }
                                }
                            )
                            EditableValueRow("nr_requests (${dev.name})", t("عمق طابور الطلبات", "I/O queue depth"), dev.nrRequests.toString()) {
                                vm.writeKernelNode("${dev.path}/nr_requests", it, "${dev.name} nr_requests") { vm.refreshStorageNetwork() }
                            }
                            ToggleSettingRow("iostats (${dev.name})", t("تعطيله يوفر قليلاً من الحمل", "Disabling slightly reduces overhead"), dev.ioStats, { on ->
                                vm.writeKernelNode("${dev.path}/iostats", if (on) "1" else "0", "${dev.name} iostats") { vm.refreshStorageNetwork() }
                            })
                            ToggleSettingRow("add_random (${dev.name})", t("إضافة عشوائية التخزين للـ Entropy", "Contribute I/O timing to entropy pool"), dev.addRandom, { on ->
                                vm.writeKernelNode("${dev.path}/add_random", if (on) "1" else "0", "${dev.name} add_random") { vm.refreshStorageNetwork() }
                            })
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                    }
                }
            }

            // F2FS Tuning
            if (sn.f2fsNodes.isNotEmpty()) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("نظام الملفات F2FS", "F2FS Filesystem Tunables"),
                            subtitle = "/sys/fs/f2fs/*",
                            icon = ObsidianIcons.Storage,
                            accent = ObsidianPalette.Emerald
                        )
                        for (f2 in sn.f2fsNodes) {
                            Text(f2.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            EditableValueRow("gc_urgent", t("وضع تنظيف F2FS (0=عادي، 1=سريع، 2=وسط)", "GC urgent mode (0/1/2)"), f2.gcUrgent.toString()) {
                                vm.writeKernelNode("${f2.path}/gc_urgent", it, "${f2.name} gc_urgent") { vm.refreshStorageNetwork() }
                            }
                            EditableValueRow("cp_interval", t("فاصل Checkpoint بالثواني", "Checkpoint interval (sec)"), f2.cpInterval.toString(), "s") {
                                vm.writeKernelNode("${f2.path}/cp_interval", it, "${f2.name} cp_interval") { vm.refreshStorageNetwork() }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// 5. THERMAL SENSOR MATRIX
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThermalScreen(vm: ObsidianViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshThermal() }
    val thermal by vm.thermalState.collectAsState()
    val hist by vm.history.collectAsState()
    var query by remember { mutableStateOf("") }

    val filtered = remember(thermal.zones, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) thermal.zones else thermal.zones.filter { it.type.lowercase().contains(q) }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("الحرارة ومصفوفة المستشعرات", "Thermal Sensor Matrix"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshThermal() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("المنحنى الحراري الحيّ", "Live Peak Thermal Curve"),
                        subtitle = "${thermal.zones.size} ${t("مستشعر نشط", "active thermal zones")}",
                        icon = ObsidianIcons.Thermal,
                        accent = ObsidianPalette.Amber
                    )
                    Spacer(Modifier.height(8.dp))
                    LiveLineChart(values = hist.tempsC, lineColor = ObsidianPalette.Amber, minY = 20f, maxY = 75f, height = 95.dp, unitSuffix = "°C")

                    if (thermal.xiaomiSconfigSupported) {
                        Spacer(Modifier.height(10.dp))
                        val sconfigProfiles = listOf(
                            "0" to t("افتراضي (0)", "Default (0)"),
                            "9" to t("ألعاب (9)", "Gaming (9)"),
                            "10" to t("بنشمارك (10)", "Benchmark (10)"),
                            "11" to t("متصفح (11)", "Browser (11)"),
                            "12" to t("كاميرا (12)", "Camera (12)"),
                            "20" to t("أداء مفتوح (20)", "Eval / Max (20)")
                        )
                        ChipSelectorRow(
                            title = t("بروفايل حرارة Xiaomi (thermal_message/sconfig)", "Xiaomi Thermal Profile (sconfig)"),
                            options = sconfigProfiles.map { it.first },
                            selected = thermal.xiaomiSconfig.toString(),
                            labelTransform = { code -> sconfigProfiles.firstOrNull { it.first == code }?.second ?: code },
                            onSelect = { code ->
                                vm.writeKernelNode(KernelPaths.XIAOMI_THERMAL_SCONFIG, code, "Xiaomi sconfig") { vm.refreshThermal() }
                            }
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    placeholder = { Text(t("تصفية المستشعرات (cpu, gpu, battery, skin...)", "Filter sensors (cpu, gpu, battery, skin...)")) }
                )
            }

            item {
                ObsidianCard {
                    for (z in filtered) {
                        val color = when {
                            z.tempC >= 60f -> ObsidianPalette.Crimson
                            z.tempC >= 48f -> ObsidianPalette.Coral
                            z.tempC >= 38f -> ObsidianPalette.Amber
                            else -> ObsidianPalette.Emerald
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(z.type, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "zone${z.id} · ${z.policy.ifBlank { "step_wise" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(fmtTemp(z.tempC), color)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

// ============================================================================
// 6. OBSIDIAN INTEGRITY (KazeSU / SuSFS / NoMount) + RAW SYSFS + SCRIPT STUDIO
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntegrityAndRawExplorerScreen(vm: ObsidianViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshIntegrity() }
    val info by vm.integrityState.collectAsState()
    val rootDiag by vm.rootDiagnostics.collectAsState()
    val settings by vm.settings.collectAsState()
    val audit by vm.auditLog.collectAsState()
    val scope = rememberCoroutineScope()

    var rawPath by remember { mutableStateOf("/sys/devices/system/cpu/cpufreq/policy0/scaling_governor") }
    var rawValue by remember { mutableStateOf("") }
    var scriptText by remember { mutableStateOf("uname -a\ncat /sys/devices/system/cpu/cpufreq/policy0/scaling_available_governors") }
    var scriptOutput by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("Obsidian / KazeSU ومتصفح sysfs الخام", "Obsidian Integrity & Raw Sysfs"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshIntegrity() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Obsidian / KazeSU / SuSFS / NoMount Card
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("هوية وأمان كيرنل Obsidian", "Obsidian Kernel & Stealth Integrity"),
                        subtitle = info.deviceModel,
                        icon = ObsidianIcons.Shield,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(if (info.isObsidianKernel) "Obsidian Verified" else "Generic Kernel", if (info.isObsidianKernel) ObsidianPalette.Emerald else ObsidianPalette.Amber)
                        StatusPill(if (info.ksuDetected) "KazeSU Active" else "SU", ObsidianPalette.Amethyst)
                        StatusPill(if (info.susfsFeatures.isNotEmpty()) "SuSFS (${info.susfsFeatures.size})" else "SuSFS N/A", ObsidianPalette.Cyan)
                        StatusPill(if (info.nomountDetected) "NoMount ON" else "NoMount OFF", ObsidianPalette.Emerald)
                        StatusPill(if (info.selinuxEnforcing) "SELinux Enforcing" else "SELinux Permissive", if (info.selinuxEnforcing) ObsidianPalette.Emerald else ObsidianPalette.Amber)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(if (info.easActive) "EAS Active" else "Legacy Sched", if (info.easActive) ObsidianPalette.Emerald else ObsidianPalette.Amber)
                        StatusPill(if (info.lpmDeepSleepActive) "LPM C3/C4 ON" else "LPM Sleep OFF", if (info.lpmDeepSleepActive) ObsidianPalette.Emerald else ObsidianPalette.Coral)
                        StatusPill(if (info.adrenoIdlerActive) "Adreno Idler ON" else "Adreno Idler OFF", if (info.adrenoIdlerActive) ObsidianPalette.Cyan else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (info.lseAtomicsActive) StatusPill("ARMv8.2 LSE", ObsidianPalette.Amethyst)
                        if (info.crc32CeActive) StatusPill("CRC32 CE", ObsidianPalette.Cyan)
                        if (info.rqStatsDisabled) StatusPill("rq_stats OFF", ObsidianPalette.Emerald)
                        if (info.defaultIoScheduler.isNotBlank()) StatusPill("I/O: ${info.defaultIoScheduler}", ObsidianPalette.Amber)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("UTS: ${info.utsRelease}", style = MaterialTheme.typography.labelMedium, color = ObsidianPalette.Cyan)
                    Text(info.kernelBanner.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${t("الـ Governors المتاحة", "Available Governors")} (${info.availableGovernors.size}): ${info.availableGovernors.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Root: UID=${rootDiag.uid} · ${rootDiag.strategy.ifBlank { "none" }} · ${rootDiag.seContext.ifBlank { "unprivileged" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (rootDiag.granted) ObsidianPalette.Emerald else ObsidianPalette.Coral
                    )
                    Text(
                        "Entropy Pool: ${info.entropyAvail} bits · printk: ${info.printkLevel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    FilledTonalButton(onClick = { vm.requestRootAgain() }) {
                        Text(t("إعادة فحص وتثبيت جلسة الروت (UID=0)", "Reconnect Root Session (UID=0)"))
                    }
                }
            }

            // Raw sysfs / sysctl Editor + Bookmarks
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("محرر sysfs / sysctl الخام", "Raw sysfs / sysctl Node Explorer"),
                        subtitle = t("قراءة وكتابة مباشرة لأي مسار داخل /sys أو /proc/sys", "Inspect and edit any node under /sys or /proc/sys"),
                        icon = ObsidianIcons.Tune,
                        accent = ObsidianPalette.Cyan
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (bm in settings.sysfsBookmarks) {
                            AssistChip(
                                onClick = {
                                    rawPath = bm
                                    scope.launch { rawValue = vm.readRawNodeWithToast(bm) }
                                },
                                label = { Text(bm.substringAfterLast('/')) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rawPath,
                        onValueChange = { rawPath = it },
                        label = { Text(t("المسار الكامل", "Full Node Path")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rawValue,
                        onValueChange = { rawValue = it },
                        label = { Text(t("القيمة", "Value")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { scope.launch { rawValue = vm.readRawNodeWithToast(rawPath.trim()) } },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("قراءة", "Read")) }
                        Button(
                            onClick = { vm.writeKernelNode(rawPath.trim(), rawValue.trim(), "Raw Write") },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("كتابة", "Write")) }
                        OutlinedButton(onClick = {
                            val clean = rawPath.trim()
                            if (clean.isNotBlank()) {
                                if (clean in settings.sysfsBookmarks) {
                                    vm.notify("Node already bookmarked")
                                } else {
                                    vm.updateSettings { s -> s.copy(sysfsBookmarks = s.sysfsBookmarks + clean) }
                                }
                            }
                        }) { Text("★") }
                    }
                }
            }

            // Custom Root Script Studio
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("مشغّل السكربتات الاحترافي (Root Shell)", "Root Script Studio"),
                        subtitle = t("تنفيذ أوامر تشخيصية أو سكربتات مخصصة مع عرض المخرجات", "Run custom root shell diagnostics & scripts"),
                        icon = ObsidianIcons.Terminal,
                        accent = ObsidianPalette.Emerald
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = scriptText,
                        onValueChange = { scriptText = it },
                        modifier = Modifier.fillMaxWidth().height(110.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { scope.launch { scriptOutput = vm.runCustomScript(scriptText) } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("تشغيل السكربت", "Execute Script")) }
                    if (scriptOutput.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = scriptOutput,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            // Session Change Audit Trail & Rollback
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("سجل التعديلات والتراجع الفوري (${audit.size})", "Change Audit Trail (${audit.size})"),
                        subtitle = t("تراجع بضغطة واحدة عن كل التعديلات في هذه الجلسة", "One-tap rollback to session baseline values"),
                        icon = ObsidianIcons.Report,
                        accent = ObsidianPalette.Amber,
                        trailing = {
                            if (audit.isNotEmpty()) {
                                FilledTonalButton(onClick = { vm.rollbackAll() }) { Text(t("تراجع", "Rollback")) }
                            }
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    for (entry in audit.take(15)) {
                        Text(
                            text = "${if (entry.success) "✓" else "✗"} ${entry.label}: ${entry.oldValue} → ${entry.newValue}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (entry.success) ObsidianPalette.Emerald else ObsidianPalette.Coral
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

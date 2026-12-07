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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.kernel.*
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CpuTuningScreen(
    vm: ObsidianViewModel,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) { vm.refreshCpu() }

    val cpu by vm.cpuState.collectAsState()
    val isAr = LocalIsArabic.current
    var selectedClusterIdx by remember { mutableIntStateOf(0) }
    var selectedCatFilter by remember { mutableStateOf<GovernorCategory?>(null) }

    val cluster = cpu.clusters.getOrNull(selectedClusterIdx)

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("المعالج والـ 14 Governor والمجدول", "CPU, 14 Governors & Scheduler"), fontWeight = FontWeight.Bold) },
            navigationIcon = {
                TextButton(onClick = onBack) { Text(t("رجوع", "Back")) }
            },
            actions = {
                TextButton(onClick = { vm.refreshCpu() }) { Text(t("تحديث", "Refresh")) }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Cluster Segmented Selector
            if (cpu.clusters.isNotEmpty()) {
                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        cpu.clusters.forEachIndexed { idx, cl ->
                            SegmentedButton(
                                selected = selectedClusterIdx == idx,
                                onClick = { selectedClusterIdx = idx },
                                shape = SegmentedButtonDefaults.itemShape(idx, cpu.clusters.size)
                            ) {
                                Text(
                                    text = if (cl.policyId == 0) "LITTLE (policy0)" else "BIG (policy6)",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            if (cluster != null) {
                // 1. Cluster Frequency Limits & Live State
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = if (isAr) cluster.labelAr else cluster.labelEn,
                            subtitle = "${t("الحالي", "Current")}: ${fmtFreqMhz(cluster.curFreqKhz)} · ${t("الحاكم", "Gov")}: ${cluster.governor}",
                            icon = ObsidianIcons.Cpu,
                            accent = if (cluster.policyId == 0) ObsidianPalette.Cyan else ObsidianPalette.Amethyst
                        )
                        Spacer(Modifier.height(10.dp))

                        ChipSelectorRow(
                            title = "${t("أدنى تردد (Min Freq)", "Min Frequency")}: ${fmtFreqMhz(cluster.minFreqKhz)}",
                            options = cluster.availableFreqsKhz.map { it.toString() },
                            selected = cluster.minFreqKhz.toString(),
                            labelTransform = { fmtFreqMhz(it.toIntOrNull() ?: 0) },
                            onSelect = { khz ->
                                khz.toIntOrNull()?.let { vm.setClusterFreq(cluster.policyId, minKhz = it) }
                            }
                        )

                        ChipSelectorRow(
                            title = "${t("أقصى تردد (Max Freq)", "Max Frequency")}: ${fmtFreqMhz(cluster.maxFreqKhz)}",
                            options = cluster.availableFreqsKhz.map { it.toString() },
                            selected = cluster.maxFreqKhz.toString(),
                            labelTransform = { fmtFreqMhz(it.toIntOrNull() ?: 0) },
                            onSelect = { khz ->
                                khz.toIntOrNull()?.let { vm.setClusterFreq(cluster.policyId, maxKhz = it) }
                            }
                        )
                    }
                }

                // 2. Categorized 14-Governor Picker
                item {
                    val activeInfo = GovernorMetadata.infoFor(cluster.governor)
                    ObsidianCard {
                        SectionHeader(
                            title = t("اختيار الـ CPU Governor (${cluster.availableGovernors.size} متاح)", "CPU Governor (${cluster.availableGovernors.size} available)"),
                            subtitle = if (isAr) activeInfo.summaryAr else activeInfo.summaryEn,
                            icon = ObsidianIcons.Rocket,
                            accent = ObsidianPalette.Amethyst
                        )
                        Spacer(Modifier.height(8.dp))

                        // Category filter row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedCatFilter == null,
                                onClick = { selectedCatFilter = null },
                                label = { Text(t("الكل", "All")) }
                            )
                            for (cat in GovernorCategory.entries) {
                                FilterChip(
                                    selected = selectedCatFilter == cat,
                                    onClick = { selectedCatFilter = if (selectedCatFilter == cat) null else cat },
                                    label = { Text(if (isAr) cat.labelAr else cat.labelEn) }
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        val govList = cluster.availableGovernors.filter { gName ->
                            selectedCatFilter == null || GovernorMetadata.infoFor(gName).category == selectedCatFilter
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (gName in govList) {
                                val info = GovernorMetadata.infoFor(gName)
                                val isSel = gName == cluster.governor
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { vm.setGovernor(cluster.policyId, gName) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isAr) info.titleAr else info.titleEn,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (info.isObsidianCustom) {
                                                    StatusPill("Obsidian", ObsidianPalette.Amethyst)
                                                }
                                                StatusPill(
                                                    text = if (isAr) info.category.labelAr else info.category.labelEn,
                                                    color = when (info.category) {
                                                        GovernorCategory.GAMING -> ObsidianPalette.Coral
                                                        GovernorCategory.CODING -> ObsidianPalette.Cyan
                                                        GovernorCategory.DAILY -> ObsidianPalette.Emerald
                                                        GovernorCategory.BATTERY -> ObsidianPalette.Amber
                                                        GovernorCategory.CLASSIC -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = if (isAr) info.summaryAr else info.summaryEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Dynamic Per-Governor Parameter Studio
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("معاملات ${cluster.governor} (Parameters)", "${cluster.governor} Parameters"),
                            subtitle = t(
                                "كل معاملات الـ sysfs الخاصة بالحاكم النشط على policy${cluster.policyId}",
                                "Live per-policy sysfs tunables for active governor on policy${cluster.policyId}"
                            ),
                            icon = ObsidianIcons.Tune,
                            accent = ObsidianPalette.Emerald
                        )
                        Spacer(Modifier.height(10.dp))

                        if (cluster.governorParams.isEmpty()) {
                            Text(
                                text = t(
                                    "هذا الـ Governor لا يملك معاملات قابلة للتعديل (مثل performance أو powersave).",
                                    "This governor exposes no tunable parameters (e.g. performance / powersave)."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((key, curVal) in cluster.governorParams) {
                                    val meta = GovernorMetadata.paramMetaFor(key)
                                    val title = if (isAr) "${meta.titleAr} ($key)" else "${meta.titleEn} ($key)"
                                    val desc = if (isAr) meta.descAr else meta.descEn

                                    when (meta.kind) {
                                        ParamKind.ACTION_TRIGGER -> {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Button(onClick = {
                                                    vm.setGovernorParam(cluster.policyId, cluster.governor, key, "1")
                                                }) {
                                                    Text(t("تفعيل الآن", "Trigger"))
                                                }
                                            }
                                        }
                                        ParamKind.BOOLEAN_01 -> {
                                            ToggleSettingRow(
                                                title = title,
                                                subtitle = desc,
                                                checked = curVal.trim() == "1" || curVal.trim().equals("Y", true),
                                                onCheckedChange = { on ->
                                                    vm.setGovernorParam(cluster.policyId, cluster.governor, key, if (on) "1" else "0")
                                                }
                                            )
                                        }
                                        ParamKind.FREQ_KHZ -> {
                                            if (cluster.availableFreqsKhz.isNotEmpty()) {
                                                ChipSelectorRow(
                                                    title = "$title: ${fmtFreqMhz(curVal.toIntOrNull() ?: 0)}",
                                                    options = listOf("0") + cluster.availableFreqsKhz.map { it.toString() },
                                                    selected = curVal.trim(),
                                                    labelTransform = {
                                                        val v = it.toIntOrNull() ?: 0
                                                        if (v == 0) (if (isAr) "معطّل (0)" else "Off (0)") else fmtFreqMhz(v)
                                                    },
                                                    onSelect = { chosen ->
                                                        vm.setGovernorParam(cluster.policyId, cluster.governor, key, chosen)
                                                    }
                                                )
                                                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            } else {
                                                EditableValueRow(title, desc, curVal, "kHz") {
                                                    vm.setGovernorParam(cluster.policyId, cluster.governor, key, it)
                                                }
                                            }
                                        }
                                        ParamKind.PERCENT -> {
                                            val num = curVal.toFloatOrNull() ?: meta.minValue.toFloat()
                                            SliderSettingRow(
                                                title = title,
                                                subtitle = desc,
                                                value = num,
                                                valueRange = meta.minValue.toFloat()..meta.maxValue.toFloat(),
                                                valueLabel = "${num.roundToInt()}%",
                                                onValueChangeFinished = { v ->
                                                    vm.setGovernorParam(cluster.policyId, cluster.governor, key, v.roundToInt().toString())
                                                }
                                            )
                                        }
                                        else -> {
                                            EditableValueRow(title, desc, curVal, meta.unit) {
                                                vm.setGovernorParam(cluster.policyId, cluster.governor, key, it)
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                }
                            }
                        }
                    }
                }

                // 4. Frequency Residency (time_in_state)
                if (cluster.timeInState.isNotEmpty()) {
                    item {
                        ObsidianCard {
                            SectionHeader(
                                title = t("توزيع زمن الترددات (Time in State)", "Frequency Residency (Time in State)"),
                                subtitle = t("أكثر الترددات التي عمل عليها العنقود منذ الإقلاع", "Most used OPP frequencies since boot"),
                                icon = ObsidianIcons.Report,
                                accent = ObsidianPalette.Cyan
                            )
                            Spacer(Modifier.height(10.dp))
                            FrequencyResidencyChart(
                                items = cluster.timeInState,
                                accentColor = if (cluster.policyId == 0) ObsidianPalette.Cyan else ObsidianPalette.Amethyst
                            )
                        }
                    }
                }
            }

            // 5. Per-Core Online Control + CPU Idle + QTI LPM Deep Sleep (C3/C4)
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("حالة الأنوية والسكون العميق (LPM C3/C4)", "Per-Core Control & LPM Deep Sleep"),
                        subtitle = t("تشغيل/إيقاف الأنوية وحاكم السكون وحالات C3/C4 وجدولة EAS", "Core hotplug, idle governor, QTI LPM C3/C4 & EAS status"),
                        icon = ObsidianIcons.Leaf,
                        accent = ObsidianPalette.Emerald,
                        trailing = {
                            if (cpu.schedEnergyAware) {
                                StatusPill("EAS", ObsidianPalette.Emerald)
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (c in 0..7) {
                            val online = cpu.coreOnline[c] ?: true
                            FilterChip(
                                selected = online,
                                onClick = { vm.setCoreOnline(c, !online) },
                                enabled = c != 0,
                                modifier = Modifier.weight(1f),
                                label = { Text("$c", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    if (cpu.lpmSleepSupported) {
                        Spacer(Modifier.height(8.dp))
                        ToggleSettingRow(
                            title = t("تفعيل السكون العميق للمعالج (QTI LPM C3/C4)", "Enable QTI LPM Deep Sleep (C3/C4)"),
                            subtitle = if (cpu.lpmDeepSleepEnabled) {
                                t("مفعّل (sleep_disabled=N) — يسمح بدخول الأنوية والكلاستر في السكون العميق لتوفير البطارية", "Active (sleep_disabled=N) — allows C3/C4 rail collapse & cluster deep sleep")
                            } else {
                                t("معطّل (sleep_disabled=Y) — تحذير: سيستهلك بطارية أعلى بشكل ملحوظ!", "Disabled (sleep_disabled=Y) — warning: high standby & active battery drain!")
                            },
                            checked = cpu.lpmDeepSleepEnabled,
                            onCheckedChange = { vm.setLpmDeepSleepEnabled(it) }
                        )
                    }
                    if (cpu.availableCpuidleGovs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        ChipSelectorRow(
                            title = t("حاكم السكون (CPU Idle Governor)", "CPU Idle Governor"),
                            options = cpu.availableCpuidleGovs,
                            selected = cpu.cpuidleGov,
                            onSelect = { gov ->
                                vm.writeKernelNode(KernelPaths.CPUIDLE_GOV, gov, "cpuidle governor") { vm.refreshCpu() }
                            }
                        )
                    } else if (cpu.cpuidleGov.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        StatusPill("CPUIdle: ${cpu.cpuidleGov} (QTI LPM)", ObsidianPalette.Cyan)
                    }
                    if (cpu.cpuidleStates.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = t("إحصاءات حالات السكون (CPU0 C-States)", "CPU0 Idle State Residency (C-States)"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        val totalIdleUs = cpu.cpuidleStates.sumOf { it.timeUs }.coerceAtLeast(1L)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (st in cpu.cpuidleStates) {
                                val pct = ((st.timeUs.toFloat() / totalIdleUs.toFloat()) * 100f).coerceIn(0f, 100f)
                                val sec = st.timeUs / 1_000_000L
                                val isDeep = st.index >= 2 || st.name.contains("pc", true) || st.desc.contains("collapse", true)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "C${st.index} · ${st.name.ifBlank { st.desc }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${st.desc} · ${st.usageCount}× · ${sec}s",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    StatusPill(
                                        text = "${pct.roundToInt()}%",
                                        color = if (isDeep && st.usageCount > 0L) ObsidianPalette.Emerald else ObsidianPalette.Cyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. CPU Input Boost & MSM Performance
            if (cpu.inputBoostSupported || cpu.msmPerfSupported) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("تعزيز اللمس وMSM Performance", "CPU Input Boost & MSM Performance"),
                            subtitle = t("تردد ومدة التعزيز عند لمس الشاشة وحدود الأداء", "Touch boost duration/frequencies and QTI limits"),
                            icon = ObsidianIcons.Bolt,
                            accent = ObsidianPalette.Amber
                        )
                        Spacer(Modifier.height(8.dp))
                        if (cpu.inputBoostSupported) {
                            SliderSettingRow(
                                title = t("مدة تعزيز اللمس (input_boost_ms)", "Input Boost Duration (ms)"),
                                value = cpu.inputBoostMs.toFloat(),
                                valueRange = 0f..500f,
                                valueLabel = "${cpu.inputBoostMs} ms",
                                onValueChangeFinished = { v ->
                                    vm.writeKernelNode(KernelPaths.CPU_BOOST_MS, v.roundToInt().toString(), "input_boost_ms") { vm.refreshCpu() }
                                }
                            )
                            EditableValueRow(
                                title = "input_boost_freq",
                                subtitle = t("تردد التعزيز لكل نواة (مثال: 0:1324800 6:1516800)", "Per-CPU boost frequency map"),
                                currentValue = cpu.inputBoostFreq
                            ) {
                                vm.writeKernelNode(KernelPaths.CPU_BOOST_FREQ, it, "input_boost_freq") { vm.refreshCpu() }
                            }
                            ToggleSettingRow(
                                title = t("تفعيل Sched Boost عند اللمس", "Sched Boost on Input"),
                                subtitle = "sched_boost_on_input",
                                checked = cpu.schedBoostOnInput > 0,
                                onCheckedChange = { on ->
                                    vm.writeKernelNode(KernelPaths.CPU_BOOST_SCHED, if (on) "1" else "0", "sched_boost_on_input") { vm.refreshCpu() }
                                }
                            )
                        }
                        if (cpu.msmPerfSupported) {
                            EditableValueRow("msm_performance/cpu_min_freq", t("الحد الأدنى الإلزامي للأنوية", "QTI minimum frequency clamp"), cpu.msmPerfMinFreq) {
                                vm.writeKernelNode(KernelPaths.MSM_PERF_MIN, it, "msm_perf min") { vm.refreshCpu() }
                            }
                            EditableValueRow("msm_performance/cpu_max_freq", t("الحد الأقصى الإلزامي للأنوية", "QTI maximum frequency clamp"), cpu.msmPerfMaxFreq) {
                                vm.writeKernelNode(KernelPaths.MSM_PERF_MAX, it, "msm_perf max") { vm.refreshCpu() }
                            }
                        }
                    }
                }
            }

            // 7. SchedTune, UCLAMP & Kernel Scheduler Sysctls
            if (cpu.stuneGroups.isNotEmpty() || cpu.uclampGroups.isNotEmpty() || cpu.schedSysctls.isNotEmpty()) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("المجدول: SchedTune وUCLAMP وSysctls", "Scheduler: SchedTune, UCLAMP & Sysctls"),
                            subtitle = t("تحكم دقيق بأولويات التطبيقات النشطة والواجهة", "Fine-grained top-app, foreground, background & RT controls"),
                            icon = ObsidianIcons.Code,
                            accent = ObsidianPalette.Cyan
                        )
                        Spacer(Modifier.height(8.dp))
                        for (st in cpu.stuneGroups) {
                            SliderSettingRow(
                                title = "SchedTune [${st.name}] boost",
                                value = st.boost.toFloat(),
                                valueRange = -50f..50f,
                                valueLabel = "${st.boost}%",
                                onValueChangeFinished = { v ->
                                    vm.writeKernelNode("${st.path}/schedtune.boost", v.roundToInt().toString(), "stune/${st.name}") { vm.refreshCpu() }
                                }
                            )
                            ToggleSettingRow(
                                title = "SchedTune [${st.name}] prefer_idle",
                                subtitle = t("تفضيل الأنوية الخاملة لخفض زمن الاستجابة", "Prefer idle CPUs for lower wakeup latency"),
                                checked = st.preferIdle,
                                onCheckedChange = { on ->
                                    vm.writeKernelNode("${st.path}/schedtune.prefer_idle", if (on) "1" else "0", "stune/${st.name} prefer_idle") { vm.refreshCpu() }
                                }
                            )
                        }
                        for (uc in cpu.uclampGroups) {
                            EditableValueRow(
                                title = "UCLAMP [${uc.name}] min / max",
                                subtitle = "max=${uc.maxPct} · /dev/cpuctl/${uc.name}/cpu.uclamp.min",
                                currentValue = uc.minPct
                            ) {
                                vm.writeKernelNode("${uc.path}/cpu.uclamp.min", it, "uclamp/${uc.name} min") { vm.refreshCpu() }
                            }
                        }
                        for ((k, v) in cpu.schedSysctls) {
                            EditableValueRow(k, "/proc/sys/kernel/$k", v) {
                                vm.writeKernelNode("/proc/sys/kernel/$k", it, k) { vm.refreshCpu() }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

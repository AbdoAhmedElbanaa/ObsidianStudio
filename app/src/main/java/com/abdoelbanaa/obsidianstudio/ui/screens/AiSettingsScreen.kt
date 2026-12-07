package com.abdoelbanaa.obsidianstudio.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.ai.*
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(
    vm: ObsidianViewModel,
    onBack: () -> Unit
) {
    val cfg by vm.aiConfig.collectAsState()
    val live by vm.aiLiveState.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val memories by vm.aiAppMemories.collectAsState()
    val apps by vm.installedApps.collectAsState()
    val isAr = LocalIsArabic.current
    val context = LocalContext.current

    var showAddAppDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("إعدادات محرك Obsidian AI", "Obsidian AI Settings"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = {
                TextButton(onClick = { vm.syncAiToKernelNow() }) {
                    Text(t("مزامنة الكيرنل", "Sync Kernel"))
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. OPERATING MODE & BEHAVIOR
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("وضع التشغيل والتنبيهات", "Operating Mode & Notifications"),
                        subtitle = t("تحكم كامل بين الاقتراح التفاعلي والتفعيل التلقائي الصامت بدون تنبيه", "Switch seamlessly between interactive prompts and silent autonomous mode"),
                        icon = ObsidianIcons.AiBrain,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(
                        title = t("تشغيل محرك Obsidian AI اللحظي", "Enable Real-Time Obsidian AI Engine"),
                        subtitle = t("يعمل بالخلفية مع توقف تام عند إطفاء الشاشة (0% استهلاك في السبات)", "Runs in foreground service; auto-sleeps on screen off"),
                        checked = cfg.enabled,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(enabled = on) } }
                    )
                    ChipSelectorRow(
                        title = t("وضع التفاعل (Operating Mode)", "Operating Mode"),
                        options = AiOperatingMode.entries.map { it.code },
                        selected = cfg.operatingMode.code,
                        labelTransform = { code ->
                            val m = AiOperatingMode.fromCode(code)
                            if (isAr) m.titleAr else m.titleEn
                        },
                        onSelect = { code -> vm.updateAiConfig { it.copy(operatingMode = AiOperatingMode.fromCode(code)) } }
                    )
                    ToggleSettingRow(
                        title = t("استعادة البروفايل اليومي تلقائياً بعد الانتهاء", "Auto-Restore Daily Profile on Exit"),
                        subtitle = t("يعود للوضع الطبيعي فور خروجك من اللعبة أو المهمة الثقيلة لتوفير البطارية", "Restores previous profile automatically when game/heavy task ends"),
                        checked = cfg.autoRestoreOnExit,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(autoRestoreOnExit = on) } }
                    )
                    ToggleSettingRow(
                        title = t("إشعار صامت مصغّر عند التبديل التلقائي", "Quiet Status Banner in Auto Mode"),
                        subtitle = t("أوقفه لجعل الوضع التلقائي صامتاً 100% بدون أي إشعارات", "Disable for 100% zero-notification silent auto mode"),
                        checked = cfg.showQuietToastInAuto,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(showQuietToastInAuto = on) } }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Text(t("إذن اكتشاف التطبيقات (Usage Access)", "Grant Usage Access")) }
                    }
                }
            }

            // 2. SENSITIVITY, TIMING & KERNEL SAMPLING
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("الحساسية والأزمنة وسرعة الاكتشاف", "Sensitivity, Hold Timers & Kernel Speed"),
                        subtitle = t("ضبط دقيق لمنع الإشعارات الكاذبة وسرعة الاستجابة اللحظية", "Fine-tune detection confidence, debounce hold, cooldown & kernel tick rate"),
                        icon = ObsidianIcons.Tune,
                        accent = ObsidianPalette.Cyan
                    )
                    SliderSettingRow(
                        title = t("عتبة الثقة للتدخل (Confidence Threshold)", "Minimum AI Confidence (%)"),
                        value = cfg.confidenceThresholdPct.toFloat(),
                        valueRange = 55f..95f,
                        valueLabel = "${cfg.confidenceThresholdPct}%",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(confidenceThresholdPct = v.roundToInt()) } }
                    )
                    SliderSettingRow(
                        title = t("مدة التأكيد قبل التفعيل/الإشعار (ثانية)", "Entry Confirmation Hold (sec)"),
                        value = cfg.entryHoldSeconds.toFloat(),
                        valueRange = 2f..20f,
                        valueLabel = "${cfg.entryHoldSeconds}s",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(entryHoldSeconds = v.roundToInt()) } }
                    )
                    SliderSettingRow(
                        title = t("مهلة الاستعادة بعد الخروج (ثانية)", "Exit Auto-Restore Delay (sec)"),
                        value = cfg.exitRestoreSeconds.toFloat(),
                        valueRange = 10f..120f,
                        valueLabel = "${cfg.exitRestoreSeconds}s",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(exitRestoreSeconds = v.roundToInt()) } }
                    )
                    SliderSettingRow(
                        title = t("تهدئة الإشعارات لنفس التطبيق (دقيقة)", "Notification Cooldown (min)"),
                        value = cfg.notificationCooldownMinutes.toFloat(),
                        valueRange = 2f..60f,
                        valueLabel = "${cfg.notificationCooldownMinutes}m",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(notificationCooldownMinutes = v.roundToInt()) } }
                    )
                    SliderSettingRow(
                        title = t("سرعة فحص نواة الكيرنل (ms)", "Kernel AI Sample Interval (ms)"),
                        subtitle = "/sys/kernel/obsidian_ai/sample_interval_ms · ${t("افتراضي BatteryPro: 1000ms", "BatteryPro default: 1000ms")}",
                        value = cfg.kernelSampleIntervalMs.toFloat(),
                        valueRange = 250f..3000f,
                        valueLabel = "${cfg.kernelSampleIntervalMs} ms",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(kernelSampleIntervalMs = v.roundToInt()) } }
                    )
                    SliderSettingRow(
                        title = t("نافذة استقرار الكيرنل Hysteresis (ms)", "Kernel Hysteresis Window (ms)"),
                        subtitle = "/sys/kernel/obsidian_ai/hysteresis_ms",
                        value = cfg.kernelHysteresisMs.toFloat(),
                        valueRange = 500f..10000f,
                        valueLabel = "${cfg.kernelHysteresisMs} ms",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(kernelHysteresisMs = v.roundToInt()) } }
                    )
                }
            }

            // 3. GAMING ENHANCEMENT PACK
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("حزمة تحسينات الألعاب (Gaming Pack)", "Gaming Optimization Pack"),
                        subtitle = t("ما الذي يطبقه محرك AI فور اكتشاف أو قبول وضع الألعاب", "Actions executed automatically when Gaming Mode triggers"),
                        icon = ObsidianIcons.Rocket,
                        accent = ObsidianPalette.Coral
                    )
                    ChipSelectorRow(
                        title = t("بروفايل الألعاب المستهدف", "Target Gaming Profile"),
                        options = profiles.map { it.id },
                        selected = cfg.gamingProfileId,
                        labelTransform = { id -> profiles.firstOrNull { it.id == id }?.let { if (isAr) it.nameAr else it.nameEn } ?: id },
                        onSelect = { id -> vm.updateAiConfig { it.copy(gamingProfileId = id) } }
                    )
                    ToggleSettingRow(
                        title = t("تفعيل نبضة Boost فورية لـ gaming governor", "Trigger Instant gaming/boost Pulse"),
                        subtitle = "policy0 & policy6 gaming/boost = 1",
                        checked = cfg.gamingInstantBoost,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingInstantBoost = on) } }
                    )
                    ToggleSettingRow(
                        title = t("منع سبات GPU أثناء اللعب (force_no_nap)", "Lock GPU No-Nap for Zero Frame Drops"),
                        subtitle = "kgsl-3d0/force_no_nap = 1",
                        checked = cfg.gamingGpuNoNap,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingGpuNoNap = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تجاوز الشحن تلقائياً عند اللعب على الشاحن (Bypass)", "Auto Bypass Charging While Plugged-In Gaming"),
                        subtitle = t("يمنع سخونة البطارية أثناء اللعب ويستأنف الشحن تلقائياً عند الخروج", "Keeps battery cool during plugged-in play and resumes on exit"),
                        checked = cfg.gamingAutoBypassCharge,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingAutoBypassCharge = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تفعيل بروفايل حرارة الألعاب Xiaomi (sconfig=9)", "Apply Xiaomi Gaming Thermal (sconfig=9)"),
                        subtitle = "thermal_message/sconfig = 9",
                        checked = cfg.gamingThermalSconfig,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingThermalSconfig = on) } }
                    )
                    ToggleSettingRow(
                        title = t("مسح الكاش قبل بدء اللعب (Drop Caches)", "Drop Page Caches on Game Entry"),
                        subtitle = "/proc/sys/vm/drop_caches = 3",
                        checked = cfg.gamingDropCaches,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingDropCaches = on) } }
                    )
                }
            }

            // 4. HEAVY COMPUTE, PREDICTIVE THERMAL & BATTERY GUARDS
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("المهام الثقيلة + الحماية الحرارية التنبؤية + البطارية", "Heavy Compute, Thermal & Battery Guards"),
                        subtitle = t("تدخل استباقي للبرمجة والـ Build ومنع السخونة واستنزاف البطارية", "Proactive optimization for coding/builds, thermal slope protection & low battery"),
                        icon = ObsidianIcons.Thermal,
                        accent = ObsidianPalette.Amber
                    )
                    ChipSelectorRow(
                        title = t("بروفايل البرمجة والمهام الثقيلة", "Heavy Compute / Dev Profile"),
                        options = profiles.map { it.id },
                        selected = cfg.computeProfileId,
                        labelTransform = { id -> profiles.firstOrNull { it.id == id }?.let { if (isAr) it.nameAr else it.nameEn } ?: id },
                        onSelect = { id -> vm.updateAiConfig { it.copy(computeProfileId = id) } }
                    )
                    ToggleSettingRow(t("ضغط ZRAM تلقائياً عند المهام الثقيلة", "Auto Compact ZRAM on Heavy Compute"), "", cfg.computeZramCompact, { on ->
                        vm.updateAiConfig { it.copy(computeZramCompact = on) }
                    })
                    ToggleSettingRow(
                        t("تفعيل MGLRU أثناء البناء (اختياري)", "Enable MGLRU During Builds (Optional)"),
                        t("معطّل افتراضياً في BatteryPro لتفادي تقطيع استرداد الذاكرة", "Off by default in BatteryPro for stall-free reclaim"),
                        cfg.computeEnsureMglru,
                        { on -> vm.updateAiConfig { it.copy(computeEnsureMglru = on) } }
                    )

                    HorizontalDivider(Modifier.padding(vertical = 6.dp))

                    ToggleSettingRow(
                        title = t("تفعيل الحماية الحرارية التنبؤية (Thermal Guard)", "Enable Predictive Thermal Guard"),
                        subtitle = t("يتدخل قبل وصول الجهاز للخنق الحراري العنيف", "Steps down proactively before hard thermal throttling hits"),
                        checked = cfg.thermalGuardEnabled,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(thermalGuardEnabled = on) } }
                    )
                    SliderSettingRow(
                        title = t("درجة حرارة التدخل (°C)", "Thermal Intervention Temp (°C)"),
                        value = cfg.thermalTempTriggerC,
                        valueRange = 40f..55f,
                        valueLabel = "${cfg.thermalTempTriggerC.roundToInt()}°C",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(thermalTempTriggerC = v) } }
                    )
                    SliderSettingRow(
                        title = t("معدل الارتفاع التنبؤي (°C/دقيقة)", "Thermal Rise Slope Trigger (°C/min)"),
                        value = cfg.thermalSlopeTriggerCPerMin,
                        valueRange = 1.0f..4.5f,
                        valueLabel = String.format(Locale.US, "+%.1f°/m", cfg.thermalSlopeTriggerCPerMin),
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(thermalSlopeTriggerCPerMin = v) } }
                    )
                    ToggleSettingRow(t("إيقاف الشحن مؤقتاً عند السخونة", "Pause Charging on Overheat"), "", cfg.thermalPauseCharging, { on ->
                        vm.updateAiConfig { it.copy(thermalPauseCharging = on) }
                    })

                    HorizontalDivider(Modifier.padding(vertical = 6.dp))

                    ToggleSettingRow(
                        title = t("التبديل التلقائي لتوفير البطارية عند الانخفاض", "Low Battery Auto-Saver Guard"),
                        subtitle = t("يفعّل Ultra Battery (SchedSave) عند انخفاض الشحن", "Switches to Ultra Battery (SchedSave) below threshold"),
                        checked = cfg.lowBatteryGuardEnabled,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(lowBatteryGuardEnabled = on) } }
                    )
                    SliderSettingRow(
                        title = t("نسبة البطارية للتفعيل (%)", "Low Battery Trigger (%)"),
                        value = cfg.lowBatteryThresholdPct.toFloat(),
                        valueRange = 10f..35f,
                        valueLabel = "${cfg.lowBatteryThresholdPct}%",
                        onValueChangeFinished = { v -> vm.updateAiConfig { it.copy(lowBatteryThresholdPct = v.roundToInt()) } }
                    )
                }
            }

            // 5. SMART TIME-OF-DAY SCHEDULES
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("جدولة الأوقات الذكية (Smart Schedules)", "Smart Time-of-Day Schedules"),
                        subtitle = t("تخصيص سلوك الذكاء الاصطناعي حسب وقت اليوم (نوم هادئ / عمل / ألعاب)", "Adapt AI weights and silence prompts during specific daily windows"),
                        icon = ObsidianIcons.Leaf,
                        accent = ObsidianPalette.Emerald
                    )

                    ScheduleWindowEditor(
                        title = t("ساعات النوم الهادئة (كتم إشعارات AI + أولوية بطارية)", "Night Quiet Window (Mute Prompts + Battery Bias)"),
                        window = cfg.nightQuietWindow,
                        onChange = { w -> vm.updateAiConfig { it.copy(nightQuietWindow = w) } }
                    )
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    ScheduleWindowEditor(
                        title = t("ساعات العمل والبرمجة (أولوية DevKit وDaily Smooth)", "Work / Coding Window (DevKit Bias)"),
                        window = cfg.workCodingWindow,
                        onChange = { w -> vm.updateAiConfig { it.copy(workCodingWindow = w) } }
                    )
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    ScheduleWindowEditor(
                        title = t("ساعات الألعاب المسائية (استجابة أسرع لـ Gaming)", "Gaming Prime Window (Faster Gaming Boost)"),
                        window = cfg.gamingPrimeWindow,
                        onChange = { w -> vm.updateAiConfig { it.copy(gamingPrimeWindow = w) } }
                    )
                }
            }

            // 6. LEARNED APP MEMORY & KERNEL OVERRIDE
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("ذاكرة التطبيقات المتعلَّمة وربط النواة (${memories.size})", "Learned App Memory & Kernel Bridge (${memories.size})"),
                        subtitle = t("تخصيص التطبيقات التلقائية دائماً أو المتجاهلة ومزامنة الأوزان للكيرنل", "Manage Always-Auto / Ignored apps and online weight calibration"),
                        icon = ObsidianIcons.Shield,
                        accent = ObsidianPalette.Amethyst,
                        trailing = {
                            FilledTonalButton(onClick = {
                                vm.loadInstalledApps()
                                showAddAppDialog = true
                            }) { Text(t("إضافة تطبيق", "Add App")) }
                        }
                    )
                    ToggleSettingRow(
                        title = t("مزامنة الأوزان المتعلَّمة إلى الكيرنل تلقائياً", "Auto-Sync Learned Weights to Kernel"),
                        subtitle = "/sys/kernel/obsidian_ai/weights (${live.kernelLink.weights.joinToString(" ")})",
                        checked = cfg.syncWeightsToKernel,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(syncWeightsToKernel = on) } }
                    )
                    if (live.kernelLink.available) {
                        val overrideOpts = listOf("-1", "0", "1", "2", "3", "4", "5")
                        ChipSelectorRow(
                            title = t("قفل تصنيف الكيرنل يدوياً (override_class)", "Kernel Class Manual Lock (override_class)"),
                            options = overrideOpts,
                            selected = live.kernelLink.overrideClass.toString(),
                            labelTransform = { code ->
                                val id = code.toInt()
                                if (id < 0) (if (isAr) "تلقائي (-1)" else "Auto (-1)")
                                else AiWorkloadClass.fromKernelId(id).let { if (isAr) it.titleAr else it.titleEn }
                            },
                            onSelect = { code -> vm.setKernelAiOverride(code.toInt()) }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    for (m in memories) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(m.appLabel.ifBlank { m.packageName }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${if (isAr) m.policy.titleAr else m.policy.titleEn} · ✓${m.acceptCount} ✗${m.dismissCount} · bias ${"%.2f".format(m.gamingBias)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = {
                                val nextPol = when (m.policy) {
                                    AiAppPolicy.PROMPT -> AiAppPolicy.AUTO
                                    AiAppPolicy.AUTO -> AiAppPolicy.IGNORE
                                    AiAppPolicy.IGNORE -> AiAppPolicy.PROMPT
                                }
                                vm.setAiAppPolicy(m.packageName, m.appLabel, nextPol)
                            }) { Text(if (isAr) m.policy.titleAr else m.policy.titleEn) }
                            TextButton(onClick = { vm.deleteAiAppMemory(m.packageName) }) {
                                Text("×", color = ObsidianPalette.Coral)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { vm.resetAiLearning() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t("تصفير التعلّم وإعادة معايرة أوزان النموذج", "Reset AI Learning & Calibration Weights"), color = ObsidianPalette.Coral)
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showAddAppDialog) {
        var q by remember { mutableStateOf("") }
        var chosenPolicy by remember { mutableStateOf(AiAppPolicy.AUTO) }
        AlertDialog(
            onDismissRequest = { showAddAppDialog = false },
            title = { Text(t("إضافة تطبيق لقائمة محرك AI", "Add App to AI Policy List")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipSelectorRow(
                        title = t("السياسة", "Policy"),
                        options = AiAppPolicy.entries.map { it.code },
                        selected = chosenPolicy.code,
                        labelTransform = { code -> AiAppPolicy.fromCode(code).let { if (isAr) it.titleAr else it.titleEn } },
                        onSelect = { code -> chosenPolicy = AiAppPolicy.fromCode(code) }
                    )
                    OutlinedTextField(
                        value = q,
                        onValueChange = { q = it },
                        singleLine = true,
                        label = { Text(t("بحث عن تطبيق أو لعبة...", "Search app or game...")) }
                    )
                    val filtered = apps.filter {
                        q.isBlank() || it.label.contains(q, true) || it.packageName.contains(q, true)
                    }.take(10)
                    Column(Modifier.heightIn(max = 220.dp)) {
                        for (a in filtered) {
                            TextButton(
                                onClick = {
                                    vm.setAiAppPolicy(a.packageName, a.label, chosenPolicy)
                                    showAddAppDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("${a.label} (${a.packageName})", maxLines = 1) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showAddAppDialog = false }) { Text(t("إغلاق", "Close")) } }
        )
    }
}

@Composable
private fun ScheduleWindowEditor(
    title: String,
    window: AiScheduleWindow,
    onChange: (AiScheduleWindow) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        ToggleSettingRow(
            title = title,
            subtitle = "${String.format(Locale.US, "%02d:00", window.startHour)} → ${String.format(Locale.US, "%02d:00", window.endHour)}",
            checked = window.enabled,
            onCheckedChange = { onChange(window.copy(enabled = it)) }
        )
        if (window.enabled) {
            SliderSettingRow(
                title = t("ساعة البداية", "Start Hour"),
                value = window.startHour.toFloat(),
                valueRange = 0f..23f,
                valueLabel = String.format(Locale.US, "%02d:00", window.startHour),
                onValueChangeFinished = { onChange(window.copy(startHour = it.roundToInt())) }
            )
            SliderSettingRow(
                title = t("ساعة النهاية", "End Hour"),
                value = window.endHour.toFloat(),
                valueRange = 0f..23f,
                valueLabel = String.format(Locale.US, "%02d:00", window.endHour),
                onValueChangeFinished = { onChange(window.copy(endHour = it.roundToInt())) }
            )
        }
    }
}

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
            title = { Text(t("إعدادات محرك Obsidian AI v2.0", "Obsidian AI v2.0 Settings"), fontWeight = FontWeight.Bold) },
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
                        title = t("وضع التشغيل والتنبيهات والاستعادة", "Operating Mode, Alerts & Auto-Restore"),
                        subtitle = t("تحكم كامل بين الاقتراح التفاعلي والتفعيل التلقائي الصامت مع استعادة دقيقة لكل الأنظمة", "Switch seamlessly between interactive prompts and silent autonomous orchestration across all subsystems"),
                        icon = ObsidianIcons.AiBrain,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(
                        title = t("تشغيل محرك Obsidian AI اللحظي", "Enable Real-Time Obsidian AI Engine"),
                        subtitle = t("يعمل بالخلفية مع توقف تام عند إطفاء الشاشة (0% استهلاك في السبات)", "Runs in foreground service; zero drain on screen off"),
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
                        title = t("استعادة جميع الأنظمة تلقائياً بعد الانتهاء", "Auto-Restore All Subsystems on Exit"),
                        subtitle = t("يعيد البروفايل، الشحن السريع، Adreno Idler، WakelockPro، الاهتزاز والشاشة لإعداداتك المحفوظة", "Restores Profile, FastChargePro, Adreno Idler, WakelockPro, Haptics & Display cleanly on exit"),
                        checked = cfg.autoRestoreOnExit,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(autoRestoreOnExit = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تنبيه هادئ داخل التطبيق والإشعارات عند التبديل التلقائي", "Quiet Live Toast & Banner on Auto-Switch"),
                        subtitle = t("أوقفه لجعل الوضع التلقائي صامتاً 100% بدون أي تنبيهات", "Disable for 100% silent zero-notification auto switching"),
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

            // 3. GAMING ENHANCEMENT PACK (CPU + GPU + FastChargePro/Bypass + AW8624 Haptics + Thermal)
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("حزمة تحسينات الألعاب الشاملة (Gaming Pack)", "Unified Gaming Optimization Pack"),
                        subtitle = t("تنسّق CPU وGPU وFastChargePro/Bypass والاهتزاز AW8624 والحرارة معاً", "Coordinates CPU, GPU, FastChargePro/Bypass, AW8624 4D Haptics & Xiaomi Thermal"),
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
                        title = t("منع سبات GPU وإيقاف Adreno Idler مؤقتاً", "Lock GPU No-Nap & Pause Adreno Idler"),
                        subtitle = t("يعيد Adreno Idler لإعدادك المحفوظ تلقائياً عند الخروج", "Restores your exact saved Adreno Idler setting on exit"),
                        checked = cfg.gamingGpuNoNap,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingGpuNoNap = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تجاوز الشحن تلقائياً عند اللعب على الشاحن (Bypass)", "Auto Bypass Charging While Plugged-In Gaming"),
                        subtitle = t("متناسق مع Charge Guard — يستأنف الشحن تلقائياً عند الخروج", "Coordinated with Charge Guard — cleanly resumes on exit"),
                        checked = cfg.gamingAutoBypassCharge,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingAutoBypassCharge = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تهدئة FastChargePro أثناء اللعب (إذا كان Bypass معطّلاً)", "Step-Down FastChargePro to Stock While Gaming"),
                        subtitle = t("يخفض الشحن من Turbo إلى Stock لتقليل الحرارة أثناء اللعب بالشاحن", "Steps Turbo down to cool Stock charging when playing plugged-in without bypass"),
                        checked = cfg.gamingStepDownFastCharge,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingStepDownFastCharge = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تعزيز اهتزاز الألعاب 4D (AW8624 Gaming Punch)", "Boost AW8624 Linear Haptics (Gaming Punch)"),
                        subtitle = t("يفعّل قوة AW8624 للألعاب ويعيد إعدادك المحفوظ تلقائياً عند الخروج", "Boosts AW8624 motor during games & restores your saved haptics on exit"),
                        checked = cfg.gamingHapticsBoost,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(gamingHapticsBoost = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تفعيل بروفايل حرارة الألعاب Xiaomi (sconfig=9)", "Apply Xiaomi Gaming Thermal (sconfig=9)"),
                        subtitle = "thermal_message/sconfig = 9 → 0",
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

            // 4. HEAVY COMPUTE / DEV & MEDIA VIDEO PACKS
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("حزمة البرمجة والمهام الثقيلة + حزمة الفيديو والوسائط", "Heavy Compute / Dev & Media Video Packs"),
                        subtitle = t("تخصيص ذكي لتطبيقات Termux/المونتاج/البناء وتطبيقات YouTube/البث", "Smart packs for Termux/editing/compilers and YouTube/streaming video playback"),
                        icon = ObsidianIcons.Cpu,
                        accent = ObsidianPalette.Cyan
                    )
                    ChipSelectorRow(
                        title = t("بروفايل البرمجة والمهام الثقيلة", "Heavy Compute / Dev Profile"),
                        options = profiles.map { it.id },
                        selected = cfg.computeProfileId,
                        labelTransform = { id -> profiles.firstOrNull { it.id == id }?.let { if (isAr) it.nameAr else it.nameEn } ?: id },
                        onSelect = { id -> vm.updateAiConfig { it.copy(computeProfileId = id) } }
                    )
                    ToggleSettingRow(
                        title = t("ضغط ZRAM تلقائياً عند المهام الثقيلة", "Auto Compact ZRAM on Heavy Compute"),
                        subtitle = "zram0/compact = 1",
                        checked = cfg.computeZramCompact,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(computeZramCompact = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تهدئة FastChargePro أثناء البناء والمونتاج", "Cool FastChargePro Step-Down During Builds"),
                        subtitle = t("يمنع تراكم حرارة الشحن Turbo مع حمل المعالج المرتفع", "Prevents Turbo charge heat stacking on top of high CPU load"),
                        checked = cfg.computeStepDownFastCharge,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(computeStepDownFastCharge = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تفعيل MGLRU أثناء البناء (اختياري)", "Enable MGLRU During Builds (Optional)"),
                        subtitle = t("معطّل افتراضياً في BatteryPro ويُغلق تلقائياً عند الخروج", "Off by default in BatteryPro; auto-restored OFF on exit"),
                        checked = cfg.computeEnsureMglru,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(computeEnsureMglru = on) } }
                    )

                    HorizontalDivider(Modifier.padding(vertical = 8.dp))

                    ToggleSettingRow(
                        title = t("تفعيل حزمة الفيديو والوسائط الذكية (Media Pack)", "Enable Smart Media & Video Pack"),
                        subtitle = t("تضمن تشغيل Adreno Idler وسلاسة الفيديو بأقل استهلاك طاقة", "Keeps Adreno Idler active for ultra-efficient smooth video streaming"),
                        checked = cfg.mediaPackEnabled,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(mediaPackEnabled = on) } }
                    )
                    if (cfg.mediaPackEnabled) {
                        ChipSelectorRow(
                            title = t("بروفايل الفيديو والوسائط", "Media & Video Profile"),
                            options = profiles.map { it.id },
                            selected = cfg.mediaProfileId,
                            labelTransform = { id -> profiles.firstOrNull { it.id == id }?.let { if (isAr) it.nameAr else it.nameEn } ?: id },
                            onSelect = { id -> vm.updateAiConfig { it.copy(mediaProfileId = id) } }
                        )
                        ToggleSettingRow(
                            title = t("تفعيل مانع الوميض (DC Dimming) أثناء الفيديو", "Enable Anti-Flicker DC Dimming for Media"),
                            subtitle = t("مريح للعين أثناء المشاهدة ويُستعاد تلقائياً عند الخروج", "Eye-friendly DC dimming during video; cleanly restored on exit"),
                            checked = cfg.mediaDcDimming,
                            onCheckedChange = { on -> vm.updateAiConfig { it.copy(mediaDcDimming = on) } }
                        )
                    }
                }
            }

            // 5. PREDICTIVE THERMAL GUARD, FASTCHARGEPRO, LOW BATTERY & WAKELOCKPRO SYNC
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("الحماية الحرارية + FastChargePro + WakelockPro", "Thermal Guard, FastChargePro & WakelockPro Sync"),
                        subtitle = t("تدخل استباقي موحّد يمنع السخونة ويحمي البطارية أثناء الانخفاض والنوم", "Unified thermal/charge protection & safe WakelockPro power orchestration"),
                        icon = ObsidianIcons.Thermal,
                        accent = ObsidianPalette.Amber
                    )
                    ToggleSettingRow(
                        title = t("تفعيل الحماية الحرارية التنبؤية (Thermal Guard)", "Enable Predictive Thermal Guard"),
                        subtitle = t("يتدخل تلقائياً عند ارتفاع الحرارة أو حماية obsidian_chg (SOFT_THERM/CRIT_STOP/OV_CLAMP)", "Intervenes automatically on high temp, steep slope, or obsidian_chg SOFT_THERM/CRIT_STOP/OV_CLAMP"),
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
                    ToggleSettingRow(
                        title = t("تخفيض FastChargePro إلى Stock عند السخونة", "Step-Down FastChargePro to Stock on Overheat"),
                        subtitle = t("يعود تلقائياً لوضع الشحن السريع المحفوظ بعد التبريد", "Automatically restores your saved FastChargePro mode once cool"),
                        checked = cfg.thermalStepDownFastCharge,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(thermalStepDownFastCharge = on) } }
                    )
                    ToggleSettingRow(
                        title = t("إيقاف الشحن مؤقتاً (Bypass) عند السخونة العالية", "Pause Charging (Bypass) on Overheat"),
                        subtitle = t("يستأنف الشحن تلقائياً بمجرد انخفاض الحرارة", "Automatically resumes charging once temperature drops"),
                        checked = cfg.thermalPauseCharging,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(thermalPauseCharging = on) } }
                    )

                    HorizontalDivider(Modifier.padding(vertical = 8.dp))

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
                    ToggleSettingRow(
                        title = t("تفعيل WakelockPro الآمن + LPM C3/C4 عند انخفاض البطارية", "Engage WakelockPro Safe + LPM C3/C4 on Low Battery"),
                        subtitle = t("يحجب مصادر الاستنزاف بأمان (strict_safety=1) دون تأخير الإشعارات", "Enables strict_safety=1 wakelock blocker, power-efficient WQ & LPM deep sleep"),
                        checked = cfg.lowBatteryWakelockBoost,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(lowBatteryWakelockBoost = on) } }
                    )
                    ToggleSettingRow(
                        title = t("الشحن الليلي البارد الذكي (يحافظ على عمر البطارية)", "Smart Night Cool Charging"),
                        subtitle = t("يخفض Turbo إلى Stock خلال ساعات النوم مع إبقاء True-Charge 100% نشطاً", "Steps Turbo → Stock during Night Quiet while keeping True-Charge 100% intact"),
                        checked = cfg.nightCoolCharging,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(nightCoolCharging = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تفعيل حماية WakelockPro خلال ساعات النوم الهادئة", "Engage WakelockPro Saver in Night Quiet"),
                        subtitle = t("يضمن أقصى سكون عميق ليلي ويعيد إعداداتك صباحاً", "Maximizes overnight deep sleep with strict safety & restores cleanly"),
                        checked = cfg.nightWakelockBoost,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(nightWakelockBoost = on) } }
                    )
                    ToggleSettingRow(
                        title = t("تفعيل مانع الوميض DC Dimming ليلاً", "Auto Anti-Flicker DC Dimming at Night"),
                        subtitle = t("راحة للعين خلال نافذة النوم الهادئة", "Eye-care DC dimming active during Night Quiet window"),
                        checked = cfg.nightDcDimming,
                        onCheckedChange = { on -> vm.updateAiConfig { it.copy(nightDcDimming = on) } }
                    )
                }
            }

            // 6. SMART TIME-OF-DAY SCHEDULES
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("جدولة الأوقات الذكية (Smart Schedules)", "Smart Time-of-Day Schedules"),
                        subtitle = t("تخصيص سلوك الذكاء الاصطناعي حسب وقت اليوم (نوم هادئ / عمل / ألعاب)", "Adapt AI weights, Cool Charging, WakelockPro & silence prompts during daily windows"),
                        icon = ObsidianIcons.Leaf,
                        accent = ObsidianPalette.Emerald
                    )

                    ScheduleWindowEditor(
                        title = t("ساعات النوم الهادئة (كتم الإشعارات + شحن بارد + WakelockPro)", "Night Quiet Window (Mute Prompts + Cool Chg + Battery Bias)"),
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

            // 7. LEARNED APP MEMORY & KERNEL OVERRIDE
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("ذاكرة التطبيقات المتعلَّمة وربط النواة (${memories.size})", "Learned App Memory & Kernel Bridge (${memories.size})"),
                        subtitle = t("تخصيص التطبيقات التلقائية دائماً أو المتجاهلة ومزامنة أوزان الألعاب والبرمجة والوسائط للكيرنل", "Manage Always-Auto / Ignored apps and calibrate Gaming/Compute/Media kernel weights"),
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
                                    "${if (isAr) m.policy.titleAr else m.policy.titleEn} · ✓${m.acceptCount} ✗${m.dismissCount} · G:${"%.1f".format(m.gamingBias)} C:${"%.1f".format(m.computeBias)} M:${"%.1f".format(m.mediaBias)}",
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

package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import com.abdoelbanaa.obsidianstudio.core.ai.AiSubsystem
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.model.AndroidHapticTestKind
import com.abdoelbanaa.obsidianstudio.core.model.VibrationDiagType
import com.abdoelbanaa.obsidianstudio.core.model.VibrationPreset
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.LocalIsArabic
import com.abdoelbanaa.obsidianstudio.ui.theme.ObsidianPalette
import com.abdoelbanaa.obsidianstudio.ui.theme.t
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VibrationScreen(
    vm: ObsidianViewModel,
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit = {}
) {
    LaunchedEffect(Unit) { vm.refreshVibration() }

    val vib by vm.vibrationState.collectAsState()
    val cfg by vm.vibrationConfig.collectAsState()
    val aiLive by vm.aiLiveState.collectAsState()
    val aiCfg by vm.aiConfig.collectAsState()
    val customPresets by vm.customVibrationPresets.collectAsState()
    val busy by vm.busy.collectAsState()
    val isAr = LocalIsArabic.current
    val aiManagingHaptics = aiLive.activeSession?.controlledSubsystems?.contains(AiSubsystem.HAPTICS.key) == true

    val allPresets = remember(customPresets) { VibrationPreset.BUILT_IN + customPresets }
    val activePreset = allPresets.firstOrNull { it.id == cfg.activePresetId }

    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showAdvancedLra by remember { mutableStateOf(false) }
    var customTestMs by remember { mutableFloatStateOf(55f) }

    val ulevelPct = KernelParsers.ulevelToPercent(vib.ulevel)
    val gainPct = KernelParsers.gainToPercent(vib.gain)

    val kernelSynced = remember(vib, cfg) {
        if (!cfg.hasCustomSaved || !vib.supported) true
        else {
            val uOk = !vib.hasUlevel || vib.ulevel == KernelParsers.clampUlevel(cfg.ulevel)
            val gOk = !vib.hasGain || vib.gain == KernelParsers.clampGain(cfg.gain)
            val vOk = !vib.hasRamVbatComp || vib.ramVbatComp == cfg.ramVbatComp
            val bOk = !vib.hasContNumBrk || vib.contNumBrk == KernelParsers.clampBrakeCycles(cfg.contNumBrk)
            uOk && gOk && vOk && bOk
        }
    }

    val savedTimeLabel = remember(cfg.savedAtMs) {
        if (cfg.savedAtMs <= 0L) ""
        else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(cfg.savedAtMs))
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(t("استوديو الاهتزاز AW8624", "Vibration & AW8624 Studio"), fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text(t("رجوع", "Back")) } },
            actions = { TextButton(onClick = { vm.refreshVibration() }) { Text(t("تحديث", "Refresh")) } }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. HERO STATUS, SYNC BADGE & PERSISTENCE CARD
            item {
                ObsidianCard(
                    borderColor = ObsidianPalette.Amethyst.copy(alpha = 0.45f)
                ) {
                    SectionHeader(
                        title = t("محرك الاهتزاز الخطي AW8624", "AW8624 Linear Haptics Engine"),
                        subtitle = if (vib.supported) vib.path else t("لم يتم العثور على عقدة الاهتزاز (تحقق من الروت)", "Haptic sysfs node not detected (check root)"),
                        icon = ObsidianIcons.Haptics,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when {
                            !vib.supported -> StatusPill(t("وضع النظام فقط", "System Only"), ObsidianPalette.Coral)
                            cfg.hasCustomSaved && kernelSynced -> StatusPill(t("محفوظ ومتزامن ✓", "Saved & Synced ✓"), ObsidianPalette.Emerald)
                            cfg.hasCustomSaved && !kernelSynced -> StatusPill(t("تغيّر في الكيرنل — اضغط تطبيق", "Kernel Drifted — Tap Apply"), ObsidianPalette.Amber)
                            else -> StatusPill(t("قراءة حية من الكيرنل", "Live Kernel Values"), ObsidianPalette.Cyan)
                        }
                        if (cfg.hasCustomSaved && cfg.applyOnBoot) {
                            StatusPill(t("تلقائي عند الإقلاع", "Boot Restore ON"), ObsidianPalette.Amethyst)
                        }
                        if (aiManagingHaptics) {
                            StatusPill(t("AI: تعزيز 4D للألعاب نشط", "AI: 4D Gaming Active"), ObsidianPalette.Coral)
                        } else if (aiCfg.enabled && aiCfg.gamingHapticsBoost) {
                            StatusPill(t("مرتبط بـ AI للألعاب", "AI Gaming Linked"), ObsidianPalette.Cyan)
                        }
                        if (savedTimeLabel.isNotBlank()) {
                            StatusPill(savedTimeLabel, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (aiCfg.enabled && (aiManagingHaptics || aiCfg.gamingHapticsBoost)) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = onOpenAiSettings,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = if (aiManagingHaptics) {
                                    t("Obsidian AI يدير اهتزاز الألعاب الآن (حارس الانجراف متوقف مؤقتاً) · إعدادات AI", "Obsidian AI boosting Gaming Haptics (drift guard paused) · AI Settings")
                                } else {
                                    t("اهتزاز 4D للألعاب مرتبط بمحرك AI — اضغط للتخصيص", "Gaming 4D Haptics linked to Obsidian AI — tap to configure")
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniKpiBox(
                            label = t("القوة الرئيسية", "Master Strength"),
                            value = "$ulevelPct%",
                            subValue = "${vib.ulevel}/128 · ${String.format(Locale.US, "0x%02x", vib.ulevel)}",
                            accent = ObsidianPalette.Amethyst,
                            modifier = Modifier.weight(1f)
                        )
                        MiniKpiBox(
                            label = t("قوة المستمر", "Loop Gain"),
                            value = "$gainPct%",
                            subValue = "${vib.gain}/255 · ${String.format(Locale.US, "0x%02x", vib.gain)}",
                            accent = ObsidianPalette.Cyan,
                            modifier = Modifier.weight(1f)
                        )
                        MiniKpiBox(
                            label = t("الفرملة", "Brake"),
                            value = "${vib.contNumBrk}/7",
                            subValue = if (vib.ramVbatComp) "VBAT ON" else "VBAT OFF",
                            accent = ObsidianPalette.Emerald,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.saveAndApplyVibrationNow() },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(t("حفظ وتطبيق الآن", "Save & Apply Now"))
                        }
                        FilledTonalButton(
                            onClick = { vm.resetVibrationToStock() },
                            enabled = !busy
                        ) {
                            Text(t("افتراضي", "Stock"))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Spacer(Modifier.height(4.dp))

                    ToggleSettingRow(
                        title = t("تطبيق تلقائي عند إعادة التشغيل", "Apply Vibration on Boot"),
                        subtitle = t("يحفظ ويعيد تطبيق تخصيصات الاهتزاز تلقائياً بعد كل Reboot بشكل مستقل", "Independently restores saved vibration settings after every reboot"),
                        checked = cfg.applyOnBoot,
                        onCheckedChange = { vm.updateVibrationPersistenceFlags(applyOnBoot = it) }
                    )
                    ToggleSettingRow(
                        title = t("حماية ضد إعادة التعيين (Drift Guard)", "Auto-Restore on Kernel Reset"),
                        subtitle = t("يعيد تطبيق قيمك المحفوظة تلقائياً إذا أعاد الكيرنل ضبط الشريحة", "Re-applies your saved tuning if the driver resets the chip"),
                        checked = cfg.autoReapplyOnDrift,
                        onCheckedChange = { vm.updateVibrationPersistenceFlags(autoReapplyOnDrift = it) }
                    )
                }
            }

            // 2. VIBRATION PRESETS (BUILT-IN + USER CUSTOM PRESETS)
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("بروفايلات الاهتزاز الجاهزة والمخصصة", "Vibration Presets"),
                        subtitle = activePreset?.let { if (isAr) it.descAr else it.descEn }
                            ?: t("إعدادات مخصصة محفوظة تلقائياً مع كل تعديل", "Custom tuning auto-saved on every adjustment"),
                        icon = ObsidianIcons.Profiles,
                        accent = ObsidianPalette.Cyan,
                        trailing = {
                            FilledTonalButton(
                                onClick = { showSavePresetDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(t("+ حفظ", "+ Save"), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (preset in allPresets) {
                            val selected = cfg.activePresetId == preset.id
                            FilterChip(
                                selected = selected,
                                onClick = { vm.applyVibrationPreset(preset) },
                                label = {
                                    Text(
                                        text = if (isAr) preset.nameAr else preset.nameEn,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            )
                        }
                    }

                    if (customPresets.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = t("بروفايلاتك المحفوظة", "Your Saved Presets"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (cp in customPresets) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { vm.applyVibrationPreset(cp) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(cp.nameEn, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                if (isAr) cp.descAr else cp.descEn,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        TextButton(onClick = { vm.deleteCustomVibrationPreset(cp.id) }) {
                                            Text(t("حذف", "Delete"), color = ObsidianPalette.Coral)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. AW8624 HARDWARE STRENGTH & PROTECTION CONTROLS
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("تخصيص قوة محرك AW8624 (الكيرنل)", "AW8624 Hardware Strength & Gain"),
                        subtitle = t("تُكتب مباشرة إلى الشريحة وتُحفظ دائماً مع التحقق من النطاق الآمن", "Written directly to AW8624 sysfs with kernel range clamping & persistence"),
                        icon = ObsidianIcons.Tune,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))

                    if (vib.supported) {
                        if (vib.hasUlevel) {
                            SliderSettingRow(
                                title = t("القوة الرئيسية الشاملة (ulevel)", "Master Haptic Strength (ulevel)"),
                                subtitle = t("تتحكم في قوة كل نقرات اللمس والكيبورد والإشعارات (0–128)", "Scales ALL clicks, keyboard taps, gestures & alerts (0–128)"),
                                value = ulevelPct.toFloat(),
                                valueRange = 0f..100f,
                                valueLabel = "$ulevelPct% (${vib.ulevel})",
                                onValueChangeFinished = { pct ->
                                    vm.setVibrationUlevel(KernelParsers.percentToUlevel(pct.roundToInt()))
                                }
                            )
                        }

                        if (vib.hasGain) {
                            SliderSettingRow(
                                title = t("قوة الاهتزاز المستمر والمكالمات (gain)", "Continuous / Timed Gain (gain)"),
                                subtitle = t("100% (0x80) افتراضي · فوق 100% تعزيز إضافي للرنين والتنبيهات", "100% (0x80) nominal · >100% boosts ringtones & timed pulses"),
                                value = gainPct.toFloat(),
                                valueRange = 0f..199f,
                                valueLabel = "$gainPct% (${String.format(Locale.US, "0x%02x", vib.gain)})",
                                onValueChangeFinished = { pct ->
                                    vm.setVibrationGain(KernelParsers.percentToGain(pct.roundToInt()))
                                }
                            )
                        }

                        if (vib.hasRamVbatComp) {
                            ToggleSettingRow(
                                title = t("تعويض جهد البطارية (ram_vbat_comp)", "Battery Voltage Compensation"),
                                subtitle = t("يعوّض هبوط الجهد تلقائياً لتبقى قوة الاهتزاز ثابتة عند انخفاض البطارية", "Compensates VBAT drop so vibration stays strong at low battery"),
                                checked = vib.ramVbatComp,
                                onCheckedChange = { vm.setVibrationVbatComp(it) }
                            )
                        }

                        if (vib.hasPrctMode) {
                            ToggleSettingRow(
                                title = t("حماية المحرك الكهربائية (prctmode)", "Hardware Motor Over-Drive Protection"),
                                subtitle = t("تفعيل الحماية العتادية ضد الجهد الزائد المستمر للملف", "Enables AW8624 coil over-drive protection circuit"),
                                checked = vib.motorProtectEnabled,
                                onCheckedChange = { vm.setVibrationMotorProtect(it) }
                            )
                        }
                    } else {
                        Text(
                            t("عقدة محرك AW8624 غير متاحة حالياً — تأكد من منح صلاحية الروت للتطبيق ثم اضغط تحديث.", "AW8624 sysfs node unavailable — grant root in KazeSU Manager and tap Refresh."),
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.Coral
                        )
                    }
                }
            }

            // 4. PER-CATEGORY ANDROID SYSTEM VIBRATION CUSTOMIZATIONS
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("تخصيص شدة الاهتزاز لكل فئة (النظام)", "Per-Category System Vibration"),
                        subtitle = t("تحكم منفصل في الرنين والإشعارات واللمس والمنبه ولوحة المفاتيح والوسائط", "Independent intensity levels for calls, notifications, touch, alarms & keyboard"),
                        icon = ObsidianIcons.Haptics,
                        accent = ObsidianPalette.Emerald
                    )
                    Spacer(Modifier.height(6.dp))

                    ToggleSettingRow(
                        title = t("الاهتزاز العام للنظام", "Master System Vibration"),
                        subtitle = "settings/system/vibrate_on",
                        checked = vib.system.vibrateOn,
                        onCheckedChange = { vm.setSystemVibrationToggle("vibrate_on", it) }
                    )
                    ToggleSettingRow(
                        title = t("اهتزاز اللمس وإيماءات التنقل", "Touch & Gesture Haptics"),
                        subtitle = "settings/system/haptic_feedback_enabled",
                        checked = vib.system.hapticFeedbackEnabled,
                        onCheckedChange = { vm.setSystemVibrationToggle("haptic_feedback_enabled", it) }
                    )
                    ToggleSettingRow(
                        title = t("اهتزاز لوحة المفاتيح", "Keyboard Keypress Vibration"),
                        subtitle = "settings/system/keyboard_vibration_enabled",
                        checked = vib.system.keyboardVibrationEnabled,
                        onCheckedChange = { vm.setSystemVibrationToggle("keyboard_vibration_enabled", it) }
                    )

                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Spacer(Modifier.height(6.dp))

                    IntensitySelectorRow(
                        title = t("المكالمات والرنين", "Calls & Ringtone"),
                        level = vib.system.ringIntensity,
                        onSelect = { vm.setSystemVibrationIntensity("ring_vibration_intensity", it) }
                    )
                    IntensitySelectorRow(
                        title = t("الإشعارات والرسائل", "Notifications"),
                        level = vib.system.notificationIntensity,
                        onSelect = { vm.setSystemVibrationIntensity("notification_vibration_intensity", it) }
                    )
                    IntensitySelectorRow(
                        title = t("اللمس والرجوع (Haptic Feedback)", "Touch & Back Gesture"),
                        level = vib.system.hapticIntensity,
                        onSelect = { vm.setSystemVibrationIntensity("haptic_feedback_intensity", it) }
                    )
                    IntensitySelectorRow(
                        title = t("المنبه والتذكيرات", "Alarms"),
                        level = vib.system.alarmIntensity,
                        onSelect = { vm.setSystemVibrationIntensity("alarm_vibration_intensity", it) }
                    )
                    IntensitySelectorRow(
                        title = t("لوحة المفاتيح", "Keyboard Intensity"),
                        level = vib.system.keyboardIntensity,
                        onSelect = { vm.setSystemVibrationIntensity("keyboard_vibration_intensity", it) }
                    )
                    IntensitySelectorRow(
                        title = t("الوسائط والألعاب", "Media & Games"),
                        level = vib.system.mediaIntensity,
                        onSelect = { vm.setSystemVibrationIntensity("media_vibration_intensity", it) }
                    )
                }
            }

            // 5. INTERACTIVE VIBRATION TEST LAB
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("مختبر تجربة الاهتزاز الفوري", "Interactive Vibration Lab"),
                        subtitle = t("اختبر نقرات أندرويد الفعلية ونبضات محرك AW8624 مباشرة بعد التعديل", "Feel live Android haptic effects and direct AW8624 hardware pulses"),
                        icon = ObsidianIcons.Bolt,
                        accent = ObsidianPalette.Coral
                    )
                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = t("نقرات أندرويد الحقيقية (تختبر ulevel وإعدادات النظام)", "Android System Haptics (Tests ulevel & HAL)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(onClick = { vm.testAndroidHapticEffect(AndroidHapticTestKind.TICK) }) {
                            Text(t("تكة خفيفة", "Tick"))
                        }
                        FilledTonalButton(onClick = { vm.testAndroidHapticEffect(AndroidHapticTestKind.CLICK) }) {
                            Text(t("نقرة", "Click"))
                        }
                        FilledTonalButton(onClick = { vm.testAndroidHapticEffect(AndroidHapticTestKind.DOUBLE_CLICK) }) {
                            Text(t("نقرتين", "Double"))
                        }
                        Button(onClick = { vm.testAndroidHapticEffect(AndroidHapticTestKind.HEAVY_CLICK) }) {
                            Text(t("ثقيلة", "Heavy"))
                        }
                        OutlinedButton(onClick = { vm.testAndroidHapticEffect(AndroidHapticTestKind.ALERT_PATTERN) }) {
                            Text(t("نمط إشعار", "Alert"))
                        }
                    }

                    if (vib.supported) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = t("نبضة محرك AW8624 المباشرة (تختبر gain + ulevel + VBAT)", "Direct AW8624 Pulse (Tests gain + ulevel + VBAT)"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { vm.testHardwareHapticPulse(25) }, modifier = Modifier.weight(1f)) {
                                Text("25ms")
                            }
                            FilledTonalButton(onClick = { vm.testHardwareHapticPulse(65) }, modifier = Modifier.weight(1f)) {
                                Text("65ms")
                            }
                            Button(onClick = { vm.testHardwareHapticPulse(140) }, modifier = Modifier.weight(1f)) {
                                Text("140ms")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        SliderSettingRow(
                            title = t("مدة النبضة المخصصة", "Custom Pulse Duration"),
                            value = customTestMs,
                            valueRange = 15f..350f,
                            valueLabel = "${customTestMs.roundToInt()} ms",
                            onValueChangeFinished = { customTestMs = it }
                        )
                        FilledTonalButton(
                            onClick = { vm.testHardwareHapticPulse(customTestMs.roundToInt()) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(t("تشغيل النبضة (${customTestMs.roundToInt()} ms)", "Fire Custom Pulse (${customTestMs.roundToInt()} ms)"))
                        }
                    }
                }
            }

            // 6. ADVANCED LRA MOTOR TUNING (COLLAPSIBLE)
            if (vib.supported && (vib.hasContNumBrk || vib.hasContDrv || vib.hasIndex || vib.hasActivateMode)) {
                item {
                    ObsidianCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showAdvancedLra = !showAdvancedLra },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f)) {
                                SectionHeader(
                                    title = t("ضبط محرك LRA المتقدم (للمحترفين)", "Advanced LRA Motor Tuning"),
                                    subtitle = t("الفرملة التلقائية، مستوى القيادة، Overdrive، الموجة، ووضع التفعيل", "Auto-brake cycles, drive level, overdrive, waveform slot & mode"),
                                    icon = ObsidianIcons.Code,
                                    accent = ObsidianPalette.Amber
                                )
                            }
                            TextButton(onClick = { showAdvancedLra = !showAdvancedLra }) {
                                Text(if (showAdvancedLra) t("إخفاء", "Hide") else t("عرض", "Expand"))
                            }
                        }

                        AnimatedVisibility(visible = showAdvancedLra) {
                            Column(Modifier.padding(top = 8.dp)) {
                                if (vib.hasContNumBrk) {
                                    SliderSettingRow(
                                        title = t("حدة التوقف / الفرملة التلقائية (cont_num_brk)", "Auto-Brake Sharpness (cont_num_brk)"),
                                        subtitle = t("0 = توقف ناعم · 7 = فرملة فورية حادة بدون ارتداد (افتراضي 3)", "0 = soft fade · 7 = sharpest stop with zero ringing (stock 3)"),
                                        value = vib.contNumBrk.toFloat(),
                                        valueRange = 0f..7f,
                                        steps = 6,
                                        valueLabel = "${vib.contNumBrk} / 7",
                                        onValueChangeFinished = { vm.setVibrationBrakeCycles(it.roundToInt()) }
                                    )
                                }
                                if (vib.hasContDrv) {
                                    SliderSettingRow(
                                        title = t("مستوى قيادة المستمر (cont_drv_lvl)", "Continuous Drive Level"),
                                        subtitle = t("مستوى القيادة الأساسي لمحرك LRA (افتراضي 100)", "Base LRA drive level (miatoll stock 100)"),
                                        value = vib.contDrvLvl.toFloat(),
                                        valueRange = 20f..127f,
                                        valueLabel = "${vib.contDrvLvl}",
                                        onValueChangeFinished = { vm.setVibrationContDrv(it.roundToInt(), vib.contDrvLvlOv) }
                                    )
                                    SliderSettingRow(
                                        title = t("سقف الـ Overdrive (cont_drv_lvl_ov)", "Overdrive Clamp Level"),
                                        subtitle = t("الحد الأقصى للاندفاع اللحظي (افتراضي 105)", "Peak overdrive clamp (miatoll stock 105)"),
                                        value = vib.contDrvLvlOv.toFloat(),
                                        valueRange = 20f..127f,
                                        valueLabel = "${vib.contDrvLvlOv}",
                                        onValueChangeFinished = { vm.setVibrationContDrv(vib.contDrvLvl, it.roundToInt()) }
                                    )
                                }
                                if (vib.hasIndex) {
                                    ChipSelectorRow(
                                        title = t("معرف الموجة الافتراضية في RAM (index)", "Default RAM Waveform Slot (index)"),
                                        options = (1..10).map { it.toString() },
                                        selected = vib.waveformIndex.toString(),
                                        labelTransform = { "#$it" },
                                        onSelect = { it.toIntOrNull()?.let { idx -> vm.setVibrationWaveformIndex(idx) } }
                                    )
                                }
                                if (vib.hasActivateMode) {
                                    val modes = listOf(
                                        "0" to "RAM (0)",
                                        "1" to "CONT (1)",
                                        "2" to "RTP (2)",
                                        "3" to "RAM Loop (3)"
                                    )
                                    ChipSelectorRow(
                                        title = t("وضع التفعيل (activate_mode)", "Driver Activate Mode"),
                                        options = modes.map { it.first },
                                        selected = vib.activateMode.toString(),
                                        labelTransform = { code -> modes.firstOrNull { it.first == code }?.second ?: code },
                                        onSelect = { it.toIntOrNull()?.let { m -> vm.setVibrationActivateMode(m) } }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. ON-DEMAND HARDWARE DIAGNOSTICS & CALIBRATION (SAFE — NO AUTO-BUZZ!)
            if (vib.supported) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("تشخيص ومعايرة المحرك (عند الطلب فقط)", "On-Demand Hardware Diagnostics"),
                            subtitle = t("لا يتم تشغيل الفحص تلقائياً عند فتح الشاشة؛ وتُعاد مزامنة قيمك المحفوظة فور انتهاء أي فحص", "Never auto-runs on load; saved tuning is re-synced automatically after any check"),
                            icon = ObsidianIcons.Shield,
                            accent = ObsidianPalette.Cyan
                        )
                        Spacer(Modifier.height(10.dp))

                        val shownF0 = vib.measuredF0Hz ?: vib.contF0Hz
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniKpiBox(
                                label = "F0 Freq",
                                value = shownF0?.let { "${"%.1f".format(Locale.US, it)} Hz" } ?: "—",
                                accent = ObsidianPalette.Cyan,
                                modifier = Modifier.weight(1f)
                            )
                            MiniKpiBox(
                                label = "LRA Coil",
                                value = vib.measuredLraOhm?.let { "${"%.2f".format(Locale.US, it)} Ω" } ?: "—",
                                accent = ObsidianPalette.Emerald,
                                modifier = Modifier.weight(1f)
                            )
                            MiniKpiBox(
                                label = "Chip VBAT",
                                value = vib.measuredVbatMv?.let { "${it} mV" } ?: "—",
                                accent = ObsidianPalette.Amber,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "F0 Trim: ${vib.f0SaveHex.ifBlank { "—" }} · OSC Trim: ${vib.oscSaveHex.ifBlank { "—" }} · Recoveries: ${vib.recoverAttempts}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { vm.runVibrationDiagnostic(VibrationDiagType.MEASURE_F0) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text(t("قياس F0", "Measure F0")) }
                            FilledTonalButton(
                                onClick = { vm.runVibrationDiagnostic(VibrationDiagType.MEASURE_LRA) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text(t("مقاومة LRA", "LRA Ohm")) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { vm.runVibrationDiagnostic(VibrationDiagType.MEASURE_VBAT) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text(t("جهد VBAT", "Read VBAT")) }
                            OutlinedButton(
                                onClick = { vm.runVibrationDiagnostic(VibrationDiagType.CALIBRATE_F0) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            ) { Text(t("معايرة F0", "Calibrate F0")) }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text(t("حفظ بروفايل اهتزاز مخصص", "Save Custom Vibration Preset"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t("سيتم حفظ القوة الرئيسية (${ulevelPct}%)، قوة المستمر (${gainPct}%)، الفرملة، وشدة اهتزاز كل فئة.", "Saves current strength (${ulevelPct}%), gain (${gainPct}%), braking & per-category intensities."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        singleLine = true,
                        label = { Text(t("اسم البروفايل", "Preset Name")) },
                        placeholder = { Text(t("مثال: ليلي ناعم أو ألعاب", "e.g. Night Soft or Gaming")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.saveCurrentVibrationAsPreset(presetName)
                        showSavePresetDialog = false
                    },
                    enabled = presetName.trim().isNotEmpty()
                ) {
                    Text(t("حفظ", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text(t("إلغاء", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun IntensitySelectorRow(
    title: String,
    level: Int,
    onSelect: (Int) -> Unit
) {
    val options = listOf(
        0 to t("إيقاف", "Off"),
        1 to t("خفيف", "Low"),
        2 to t("متوسط", "Med"),
        3 to t("قوي", "High")
    )
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for ((v, label) in options) {
                val selected = level == v
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(v) },
                    modifier = Modifier.weight(1f),
                    label = {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                )
            }
        }
    }
}

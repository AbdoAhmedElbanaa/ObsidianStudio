package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.ai.AiSubsystem
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BatteryLabScreen(
    vm: ObsidianViewModel,
    onOpenWakelock: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {}
) {
    LaunchedEffect(Unit) { vm.refreshBatteryAnalytics(24) }

    val snap by vm.snapshot.collectAsState()
    val hist by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val fcConfig by vm.fastChargeConfig.collectAsState()
    val aiLive by vm.aiLiveState.collectAsState()
    val aiCfg by vm.aiConfig.collectAsState()
    val summary by vm.batterySummary.collectAsState()
    val dbSamples by vm.historicalSamples.collectAsState()
    val ct = snap.chargingTruth
    val aiControllingCharge = (aiLive.activeSession?.controlledSubsystems?.contains(AiSubsystem.FAST_CHARGE.key) == true) ||
        aiLive.nightCoolChargingActive

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. LIVE POWER & CHARGING LAB
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("مختبر البطارية والطاقة الحيّ", "Live Battery & Power Lab"),
                    subtitle = "${snap.batteryStatus} · ${snap.chargerType} · ${snap.batteryHealth}",
                    icon = ObsidianIcons.Battery,
                    accent = ObsidianPalette.Emerald,
                    trailing = {
                        StatusPill(
                            text = String.format(Locale.US, "%+.2f W", snap.batteryPowerW),
                            color = if (snap.batteryPowerW >= 0f) ObsidianPalette.Emerald else ObsidianPalette.Amber
                        )
                    }
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadialGauge(
                        progress = snap.batteryPct / 100f,
                        valueText = "${snap.batteryPct}%",
                        label = fmtTemp(snap.batteryTempC),
                        accentColor = if (snap.batteryPct > 25) ObsidianPalette.Emerald else ObsidianPalette.Coral,
                        sizeDp = 104.dp
                    )
                    RadialGauge(
                        progress = (snap.batteryHealthPct / 100f).coerceIn(0f, 1f),
                        valueText = if (snap.batteryHealthPct > 0f) "${snap.batteryHealthPct.toInt()}%" else "—",
                        label = t("الصحة", "Health"),
                        accentColor = ObsidianPalette.Cyan,
                        sizeDp = 104.dp
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniKpiBox(t("التيار", "Current"), "${snap.batteryCurrentMa} mA", accent = ObsidianPalette.Cyan, modifier = Modifier.weight(1f))
                    MiniKpiBox(t("الجهد", "Voltage"), "${snap.batteryVoltageMv} mV", accent = ObsidianPalette.Amethyst, modifier = Modifier.weight(1f))
                    MiniKpiBox(
                        label = t("السعة الفعلية", "Real Cap"),
                        value = if (snap.batteryChargeFullMah > 0) "${snap.batteryChargeFullMah} mAh" else "—",
                        subValue = "/ ${snap.batteryDesignMah} · ${snap.batteryCycles}c",
                        accent = ObsidianPalette.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                LiveLineChart(
                    values = hist.powerWatts,
                    lineColor = ObsidianPalette.Emerald,
                    minY = -10f,
                    maxY = 36f,
                    height = 90.dp,
                    unitSuffix = "W"
                )
            }
        }

        // 1A. OBSIDIAN AI CHARGE COORDINATION STRIP
        if (aiCfg.enabled) {
            item {
                val accent = if (aiControllingCharge) ObsidianPalette.Amber else ObsidianPalette.Amethyst
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onOpenAiSettings() },
                    shape = RoundedCornerShape(20.dp),
                    color = accent.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.38f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(ObsidianIcons.AiBrain, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    aiLive.nightCoolChargingActive -> t("AI نشط: شحن ليلي بارد (Stock) مع True-Charge", "AI Active: Night Cool Charging (Stock + True-Charge)")
                                    aiControllingCharge -> t("AI ينسّق الشحن وBypass حالياً (${aiLive.activeSession?.targetClass?.titleAr.orEmpty()})", "AI Managing Charge/Bypass (${aiLive.activeSession?.targetClass?.titleEn.orEmpty()})")
                                    else -> t("مرتبط بمحرك Obsidian AI v2.0", "Synced with Obsidian AI v2.0")
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                            Text(
                                text = t(
                                    "تهدئة حرارية: ${if (aiCfg.thermalStepDownFastCharge) "ON" else "OFF"} · Bypass ألعاب: ${if (aiCfg.gamingAutoBypassCharge) "ON" else "OFF"} · شحن ليلي: ${if (aiCfg.nightCoolCharging) "ON" else "OFF"}",
                                    "Thermal Step-Down: ${if (aiCfg.thermalStepDownFastCharge) "ON" else "OFF"} · Game Bypass: ${if (aiCfg.gamingAutoBypassCharge) "ON" else "OFF"} · Night Cool: ${if (aiCfg.nightCoolCharging) "ON" else "OFF"}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onOpenAiSettings) {
                            Text(t("تخصيص", "Tune"))
                        }
                    }
                }
            }
        }

        // 1B. OBSIDIAN FAST-CHARGE & TRUE-CHARGE STUDIO (ALL CHARGERS + ANTI-PHANTOM)
        item {
            val activeMode = if (ct.supported) ct.mode else fcConfig.mode
            val activeTrueChg = if (ct.supported) ct.trueChargeEnabled else fcConfig.trueChargeEnabled
            val activeUsbFc = if (ct.supported) ct.usbFastCharge else fcConfig.usbFastCharge
            val activeCritC = if (ct.supported) ct.critTempC else fcConfig.critTempC
            val activeSoftC = if (ct.supported) ct.softTempC else (fcConfig.critTempC - 2)
            val activeCustomFcc = if (ct.supported) ct.customFccMa else fcConfig.customFccMa
            val accentColor = when (activeMode) {
                2 -> ObsidianPalette.Coral
                1 -> ObsidianPalette.Amber
                else -> ObsidianPalette.Cyan
            }
            val guardColor = when (ct.guardState) {
                "CRIT_STOP", "COLD_STOP" -> ObsidianPalette.Coral
                "SOFT_THERM", "OV_CLAMP", "BYPASS" -> ObsidianPalette.Amber
                else -> ObsidianPalette.Emerald
            }
            val guardLabel = when (ct.guardState) {
                "SOFT_THERM" -> t("تهدئة حرارية ${activeSoftC}°C", "Soft Therm ${activeSoftC}°C")
                "CRIT_STOP" -> t("إيقاف طوارئ ${activeCritC}°C", "Crit Stop ${activeCritC}°C")
                "COLD_STOP" -> t("إيقاف برودة ≤0°C", "Cold Stop ≤0°C")
                "OV_CLAMP" -> t("حماية جهد زائد (OV)", "OV Voltage Clamp")
                "BYPASS" -> t("Bypass نشط", "Bypass Active")
                else -> t("آمن (${activeSoftC}/${activeCritC}°C)", "Safe (${activeSoftC}/${activeCritC}°C)")
            }
            val stageLabel = when (ct.stage) {
                "STAGE1_BULK" -> t("مرحلة 1: شحن سريع مباشر", "Stage 1: Bulk Fast Charge")
                "STAGE2_TRUE_CV" -> t("مرحلة 2: تشبّع حقيقي 4.45V", "Stage 2: True CV 4.45V")
                else -> t("خامل (غير متصل)", "Idle (Unplugged)")
            }

            ObsidianCard {
                SectionHeader(
                    title = t("استوديو الشحن السريع والحقيقي", "Fast & True Charging Studio"),
                    subtitle = t(
                        "دعم كامل لجميع الشواحن (أصلي + بديل/PD/QC/DCP/FLOAT) وإلغاء الشحن الوهمي",
                        "Universal charger unlock (OEM + 3rd-party PD/QC/DCP/FLOAT) & anti-phantom logic"
                    ),
                    icon = ObsidianIcons.Bolt,
                    accent = accentColor,
                    trailing = {
                        StatusPill(
                            text = if (ct.supported) guardLabel else t("حدّث الكيرنل", "Update Kernel"),
                            color = if (ct.supported) guardColor else ObsidianPalette.Coral
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))

                if (!ct.supported) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianPalette.Amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ObsidianPalette.Amber.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = t(
                                "واجهة /sys/kernel/obsidian_chg غير موجودة في الكيرنل الحالي. فلّش أحدث إصدار من Obsidian Kernel لتفعيل التحكم الكامل.",
                                "/sys/kernel/obsidian_chg not detected. Flash the latest Obsidian Kernel to enable full hardware control."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.Amber,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // 3-Mode Fast Charge Selector
                val lblStock = t("متوازن Stock", "Stock")
                val lblFast = t("شحن سريع", "Fast")
                val lblTurbo = t("أقصى سرعة Turbo", "Max Turbo")
                ChipSelectorRow(
                    title = t("وضع قوة الشحن في الكيرنل", "Kernel Fast-Charge Mode"),
                    options = listOf("0", "1", "2"),
                    selected = activeMode.toString(),
                    labelTransform = { code ->
                        when (code) {
                            "1" -> lblFast
                            "2" -> lblTurbo
                            else -> lblStock
                        }
                    },
                    onSelect = { code -> code.toIntOrNull()?.let { vm.setFastChargeMode(it) } }
                )

                val modeHint = when (activeMode) {
                    2 -> t(
                        "Max Turbo: أقصى تيار عتادي (${if (ct.boardMaxFccMa > 0) "${ct.boardMaxFccMa} mA" else "MAX"}) · فتح Thermal/PD/QC/Step-Chg/Six-Pin/FLOAT/كابلات بديلة · الحماية الحرجة فقط (${activeSoftC}°C خفض / ${activeCritC}°C إيقاف + AICL + OVP).",
                        "Max Turbo: Full board FCC (${if (ct.boardMaxFccMa > 0) "${ct.boardMaxFccMa} mA" else "MAX"}) · Bypasses Thermal/PD/QC/Step/Six-Pin/FLOAT caps · Critical guards only (${activeSoftC}°C soft / ${activeCritC}°C stop + AICL + OVP)."
                    )
                    1 -> t(
                        "Fast Charge: فتح اختناق Thermal Daemon وشواحن PD/PPS وQC2/3/22W وDCP/FLOAT الأصلية والبديلة مع إبقاء تدرّج الامتلاء الآمن.",
                        "Fast Charge: Unlocks Thermal Daemon, 3rd-party PD/PPS, QC2/3/22W & DCP/FLOAT chargers while keeping gentle upper step-down."
                    )
                    else -> t(
                        "متوازن Stock: سلوك المصنع القياسي مع بقاء حماية الشحن الحقيقي (True-Charge) إذا كانت مفعّلة.",
                        "Stock: Default OEM limits (True-Charge saturation stays active if toggled ON below)."
                    )
                }
                Text(
                    text = modeHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeMode == 2) ObsidianPalette.Coral else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                ToggleSettingRow(
                    title = t("شحن حقيقي 100% (إلغاء الشحن الوهمي)", "True-Charge 100% (Anti-Phantom)"),
                    subtitle = t(
                        "تشبّع فعلي عند 4.45V حتى ${ct.itermMa} mA · تعطيل TCSS وقفز 95% الوهمي وعقوبة 4.40V · تتبّع 5s/15s",
                        "Real 4.45V CV saturation to ${ct.itermMa} mA · Disables TCSS, fake 95% jump & 4.40V aging cap · 5s/15s tracking"
                    ),
                    checked = activeTrueChg,
                    onCheckedChange = { vm.setTrueChargeEnabled(it) }
                )

                ToggleSettingRow(
                    title = t("تسريع شحن USB / الكمبيوتر (SDP Boost)", "USB / PC Fast Charge (SDP Boost)"),
                    subtitle = t(
                        "يرفع منفذ الكمبيوتر من 500 mA إلى ${if (activeMode == 2) "1500" else "1000"} mA بحماية AICL العتادية",
                        "Boosts PC USB from 500 mA to ${if (activeMode == 2) "1500" else "1000"} mA with hardware AICL guard"
                    ),
                    checked = activeUsbFc,
                    onCheckedChange = { vm.setUsbFastCharge(it) }
                )

                SliderSettingRow(
                    title = t("حد الأمان الحراري الحرج (إيقاف الطوارئ)", "Critical Thermal Cutoff (Hard Guard)"),
                    value = activeCritC.toFloat(),
                    valueRange = 44f..50f,
                    valueLabel = "${activeSoftC}°C / ${activeCritC}°C",
                    onValueChangeFinished = { v -> vm.setFastChargeCritTempC(v.roundToInt()) }
                )

                val fccOptions = buildList {
                    add("0")
                    add("2000")
                    add("3000")
                    if (ct.boardMaxFccMa <= 0 || ct.boardMaxFccMa >= 3600) add("3600")
                    if (ct.boardMaxFccMa <= 0 || ct.boardMaxFccMa >= 4500) add("4500")
                    if (ct.boardMaxFccMa <= 0 || ct.boardMaxFccMa >= 5500) add("5900")
                }
                val lblAuto = t("تلقائي", "Auto")
                ChipSelectorRow(
                    title = "${t("سقف تيار مخصص (FCC)", "Custom FCC Ceiling")}: ${
                        if (activeCustomFcc == 0) t("تلقائي (أقصى عتاد)", "Auto (Board Max)") else "$activeCustomFcc mA"
                    }",
                    options = fccOptions,
                    selected = activeCustomFcc.toString(),
                    labelTransform = { if (it == "0") lblAuto else "$it mA" },
                    onSelect = { v -> v.toIntOrNull()?.let { vm.setCustomFccMa(it) } }
                )

                ToggleSettingRow(
                    title = t("تطبيق إعدادات الشحن عند الإقلاع", "Apply Fast-Charge on Boot"),
                    subtitle = t("يعيد تفعيل الوضع المحدد وحد الأمان تلقائياً بعد إعادة التشغيل", "Restores mode, True-Charge & thermal guard after reboot"),
                    checked = fcConfig.applyOnBoot,
                    onCheckedChange = { vm.setFastChargeApplyOnBoot(it) }
                )

                // LIVE CHARGING TRUTH TELEMETRY MONITOR
                if (ct.supported) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = t("لوحة حقيقة الشحن الحية", "Live Charging Truth Monitor"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                                StatusPill(
                                    text = stageLabel,
                                    color = if (ct.stage == "STAGE2_TRUE_CV") ObsidianPalette.Cyan else accentColor
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniKpiBox(
                                    label = t("قدرة المدخل USB", "Input W"),
                                    value = String.format(Locale.US, "%.1f W", ct.inputPowerW),
                                    subValue = "${ct.vbusMv}mV · ${ct.ibusMa}mA",
                                    accent = ObsidianPalette.Cyan,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniKpiBox(
                                    label = t("مضخة 2:1 CP", "SMB1398 CP"),
                                    value = if (ct.cpEnabled) t("نشطة", "ON") else t("متوقفة", "OFF"),
                                    subValue = "${ct.realType}${if (ct.ffcActive) " · FFC" else ""}",
                                    accent = if (ct.cpEnabled) ObsidianPalette.Emerald else ObsidianPalette.Amber,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniKpiBox(
                                    label = t("النسبة الخام", "Raw vs UI"),
                                    value = if (ct.rawSoc >= 0) "${ct.rawSoc}% / ${snap.batteryPct}%" else "${snap.batteryPct}%",
                                    subValue = if (ct.ccSoc >= 0) "CC ${ct.ccSoc}% · It ${ct.itermMa}mA" else "It ${ct.itermMa}mA",
                                    accent = ObsidianPalette.Amethyst,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniKpiBox(
                                    label = "FCC ${t("الفعلي", "Eff")}",
                                    value = "${ct.effFccMa} mA",
                                    subValue = ct.fccVoter.removeSuffix("_VOTER"),
                                    accent = ObsidianPalette.Emerald,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniKpiBox(
                                    label = "ICL ${t("الفعلي", "Eff")}",
                                    value = "${ct.effIclMa} mA",
                                    subValue = ct.iclVoter.removeSuffix("_VOTER"),
                                    accent = ObsidianPalette.Amber,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniKpiBox(
                                    label = "FV ${t("الفعلي", "Eff")}",
                                    value = "${ct.effFvMv} mV",
                                    subValue = ct.fvVoter.removeSuffix("_VOTER"),
                                    accent = ObsidianPalette.Cyan,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. SMART CHARGING GUARD & BYPASS CHARGING
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("حارس الشحن الذكي وBypass Charging", "Smart Charge Guard & Bypass"),
                    subtitle = t("إيقاف الشحن تلقائياً لحماية عمر البطارية أثناء اللعب أو الشحن الليلي", "Auto-stop charging & thermal protection to preserve battery health"),
                    icon = ObsidianIcons.Bolt,
                    accent = ObsidianPalette.Amber
                )
                Spacer(Modifier.height(8.dp))
                ToggleSettingRow(
                    title = t("إيقاف/تجاوز الشحن الآن (Bypass Charging)", "Bypass / Pause Charging Now"),
                    subtitle = "battery/battery_charging_enabled · BYPASS_VOTER",
                    checked = snap.chargingSuspended,
                    onCheckedChange = { vm.toggleChargeBypass(it) }
                )
                ToggleSettingRow(
                    title = t("تفعيل حارس الشحن التلقائي في الخلفية", "Enable Background Auto Charge Guard"),
                    subtitle = t(
                        "يوقف الشحن عند ${settings.chargeStopPct}% أو حرارة ${settings.chargeMaxTempC.toInt()}°C ويستأنفه عند ${settings.chargeResumePct}%",
                        "Stops at ${settings.chargeStopPct}% or ${settings.chargeMaxTempC.toInt()}°C; resumes below ${settings.chargeResumePct}%"
                    ),
                    checked = settings.chargeGuardEnabled,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(chargeGuardEnabled = on) } }
                )
                SliderSettingRow(
                    title = t("حد إيقاف الشحن (%)", "Auto-Stop Charge Limit (%)"),
                    value = settings.chargeStopPct.toFloat(),
                    valueRange = 50f..98f,
                    valueLabel = "${settings.chargeStopPct}%",
                    onValueChangeFinished = { v ->
                        val stop = v.roundToInt()
                        vm.updateSettings { it.copy(chargeStopPct = stop, chargeResumePct = minOf(it.chargeResumePct, stop - 3)) }
                    }
                )
                SliderSettingRow(
                    title = t("حد استئناف الشحن (%)", "Auto-Resume Threshold (%)"),
                    value = settings.chargeResumePct.toFloat(),
                    valueRange = 40f..94f,
                    valueLabel = "${settings.chargeResumePct}%",
                    onValueChangeFinished = { v ->
                        vm.updateSettings { it.copy(chargeResumePct = v.roundToInt().coerceAtMost(it.chargeStopPct - 2)) }
                    }
                )
                SliderSettingRow(
                    title = t("حد إيقاف الشحن عند الحرارة (°C)", "Thermal Charge Pause (°C)"),
                    value = settings.chargeMaxTempC,
                    valueRange = 36f..48f,
                    valueLabel = "${settings.chargeMaxTempC.roundToInt()}°C",
                    onValueChangeFinished = { v -> vm.updateSettings { it.copy(chargeMaxTempC = v) } }
                )
                ChipSelectorRow(
                    title = "${t("تحديد أقصى تيار شحن (mA)", "Max Charge Current Cap")}: ${if (snap.maxChargeCurrentMa > 0) "${snap.maxChargeCurrentMa} mA" else "Default"}",
                    options = listOf("500", "1000", "1500", "2000", "3000", "4500", "6000"),
                    selected = snap.maxChargeCurrentMa.toString(),
                    labelTransform = { "$it mA" },
                    onSelect = { ma -> ma.toIntOrNull()?.let { vm.setMaxChargeCurrent(it) } }
                )
            }
        }

        // 3. TELEMETRY LOGGER & DRAIN ANALYTICS
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("تحليلات الاستنزاف وSOT والسبات العميق", "Drain Analytics, SOT & Deep Sleep"),
                    subtitle = "${t("آخر 24 ساعة", "Last 24h")} · ${summary.sampleCount} ${t("عينة مسجلة", "logged samples")}",
                    icon = ObsidianIcons.Report,
                    accent = ObsidianPalette.Cyan,
                    trailing = {
                        TextButton(onClick = { vm.refreshBatteryAnalytics(24) }) { Text(t("تحديث", "Refresh")) }
                    }
                )
                ToggleSettingRow(
                    title = t("تسجيل تاريخ البطارية والحرارة بالخلفية", "Background Telemetry Logger"),
                    subtitle = t("يسجّل العينات في SQLite لحساب SOT ومعدل الاستنزاف والرسوم التاريخية", "Records periodic samples in SQLite for SOT & drain charts"),
                    checked = settings.monitorServiceEnabled,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(monitorServiceEnabled = on) } }
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniKpiBox(
                        label = t("شاشة مفتوحة SOT", "Screen-On (SOT)"),
                        value = "${summary.sotMinutes} m",
                        subValue = "${String.format(Locale.US, "%.1f%%/hr", summary.activeDrainPctPerHr)}",
                        accent = ObsidianPalette.Amethyst,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiBox(
                        label = t("شاشة مغلقة", "Screen-Off"),
                        value = "${summary.screenOffMinutes} m",
                        subValue = "${String.format(Locale.US, "%.2f%%/hr", summary.idleDrainPctPerHr)}",
                        accent = ObsidianPalette.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiBox(
                        label = t("سبات عميق", "Deep Sleep"),
                        value = "${String.format(Locale.US, "%.0f%%", summary.deepSleepPct)}",
                        subValue = "Peak ${fmtTemp(summary.peakTempC)}",
                        accent = ObsidianPalette.Cyan,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (dbSamples.size >= 2) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        t("منحنى نسبة البطارية المسجل (24 ساعة)", "Logged Battery Level Curve (24h)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    LiveLineChart(
                        values = dbSamples.map { it.batteryPct.toFloat() },
                        lineColor = ObsidianPalette.Cyan,
                        minY = 0f,
                        maxY = 100f,
                        height = 85.dp,
                        unitSuffix = "%"
                    )
                }
            }
        }

        // 4. TOP KERNEL WAKELOCKS
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("أكثر موقظات الكيرنل استهلاكاً (Wakelocks)", "Top Kernel Wakelocks"),
                    subtitle = t("يساعد في اكتشاف سبب استنزاف البطارية أثناء السكون", "Identify what prevents deep sleep during standby"),
                    icon = ObsidianIcons.Wakelock,
                    accent = ObsidianPalette.Coral,
                    trailing = {
                        TextButton(onClick = onOpenWakelock) {
                            Text(t("تحكم كامل", "Full Studio"))
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                if (summary.wakelocks.isEmpty()) {
                    Text(
                        t("لا توجد بيانات wakelocks متاحة حالياً (تحتاج صلاحية الروت).", "No wakelock entries available yet (requires root)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    for (w in summary.wakelocks.take(10)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(w.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${w.activeCount} ${t("استيقاظ", "wakes")} · ${t("منع نوم", "prev")} ${w.preventSuspendTimeMs / 1000}s" +
                                        if (w.blocked) " · ${t("محجوب", "BLOCKED")} ${w.blockedCount}×" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (w.blocked) ObsidianPalette.Amethyst else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill("${w.totalTimeMs / 1000}s", if (w.blocked) ObsidianPalette.Amethyst else ObsidianPalette.Amber)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onOpenWakelock,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(t("فتح استوديو Wakelock والتحكم الكامل بالطاقة →", "Open Full Wakelock & Power Studio →"))
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

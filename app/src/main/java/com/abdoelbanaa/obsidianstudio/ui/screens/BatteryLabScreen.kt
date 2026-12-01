package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun BatteryLabScreen(vm: ObsidianViewModel) {
    LaunchedEffect(Unit) { vm.refreshBatteryAnalytics(24) }

    val snap by vm.snapshot.collectAsState()
    val hist by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val summary by vm.batterySummary.collectAsState()
    val dbSamples by vm.historicalSamples.collectAsState()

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
                    maxY = 25f,
                    height = 90.dp,
                    unitSuffix = "W"
                )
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
                    icon = ObsidianIcons.Shield,
                    accent = ObsidianPalette.Coral
                )
                Spacer(Modifier.height(8.dp))
                if (summary.wakelocks.isEmpty()) {
                    Text(
                        t("لا توجد بيانات wakelocks متاحة حالياً (تحتاج صلاحية الروت).", "No wakelock entries available yet (requires root)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    for (w in summary.wakelocks.take(12)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(w.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${w.activeCount} ${t("استيقاظ", "wakeups")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill("${w.totalTimeMs / 1000}s", ObsidianPalette.Amber)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

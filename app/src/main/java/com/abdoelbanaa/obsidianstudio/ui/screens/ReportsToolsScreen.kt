package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.BuildConfig
import com.abdoelbanaa.obsidianstudio.core.model.AppLanguage
import com.abdoelbanaa.obsidianstudio.core.model.AppThemeMode
import com.abdoelbanaa.obsidianstudio.core.model.SavedReportMeta
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportsToolsScreen(vm: ObsidianViewModel) {
    LaunchedEffect(Unit) {
        vm.refreshReports()
        vm.refreshDmesg()
    }

    val reports by vm.savedReports.collectAsState()
    val dmesg by vm.dmesgLines.collectAsState()
    val settings by vm.settings.collectAsState()
    val busy by vm.busy.collectAsState()
    val isAr = LocalIsArabic.current

    var dmesgFilter by remember { mutableStateOf("ALL") }
    var dmesgQuery by remember { mutableStateOf("") }
    var previewReport by remember { mutableStateOf<SavedReportMeta?>(null) }

    val filteredDmesg = remember(dmesg, dmesgFilter, dmesgQuery) {
        dmesg.filter { line ->
            val lvlOk = when (dmesgFilter) {
                "ERR" -> line.level == "E"
                "WARN" -> line.level == "E" || line.level == "W"
                else -> true
            }
            val qOk = dmesgQuery.isBlank() || line.message.contains(dmesgQuery, ignoreCase = true)
            lvlOk && qOk
        }.takeLast(120).reversed()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. REPORT GENERATOR STUDIO
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("مولّد التقارير الشاملة (MD / JSON / HTML)", "Comprehensive Diagnostic Reports"),
                    subtitle = t("توليد وحفظ ومشاركة تقارير احترافية كاملة للعتاد والبطارية والاستقرار", "Generate & export full hardware, battery, and kernel stability bundles"),
                    icon = ObsidianIcons.Report,
                    accent = ObsidianPalette.Emerald
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.generateReport("full_audit", "Full System & Obsidian Kernel Audit") },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t("توليد تقرير تدقيق شامل للكيرنل والعتاد", "Generate Full Hardware & Kernel Audit"))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { vm.generateReport("battery_thermal", "Battery Health & Thermal Report") },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) { Text(t("تقرير البطارية والحرارة", "Battery & Thermal")) }
                        FilledTonalButton(
                            onClick = { vm.generateReport("stability_dmesg", "Stability & dmesg Crash Bundle") },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) { Text(t("حزمة الاستقرار dmesg", "Stability Bundle")) }
                    }
                }
            }
        }

        // 2. SAVED REPORTS ARCHIVE
        if (reports.isNotEmpty()) {
            item {
                Text(
                    t("أرشيف التقارير المحفوظة (${reports.size})", "Saved Reports Archive (${reports.size})"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            itemsIndexed(reports, key = { idx, rep -> "rep_${idx}_${rep.id}" }) { _, rep ->
                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(rep.createdAtMs))
                ObsidianCard {
                    Text(rep.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(dateStr, style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.Cyan)
                    Spacer(Modifier.height(4.dp))
                    Text(rep.summaryText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(onClick = { previewReport = rep }) { Text(t("معاينة", "Preview")) }
                        OutlinedButton(onClick = { vm.shareReport(rep.markdownPath, "text/markdown") }) { Text("Share MD") }
                        OutlinedButton(onClick = { vm.shareReport(rep.jsonPath, "application/json") }) { Text("JSON") }
                        OutlinedButton(onClick = { vm.shareReport(rep.htmlPath, "text/html") }) { Text("HTML") }
                        TextButton(onClick = { vm.deleteReport(rep.id) }) { Text(t("حذف", "Del"), color = ObsidianPalette.Coral) }
                    }
                }
            }
        }

        // 3. LIVE DMESG KERNEL LOG VIEWER
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("سجل الكيرنل الحيّ (dmesg Viewer)", "Live Kernel Log Viewer (dmesg)"),
                    subtitle = "${filteredDmesg.size} ${t("سطر معروض", "lines displayed")}",
                    icon = ObsidianIcons.Terminal,
                    accent = ObsidianPalette.Amber,
                    trailing = {
                        TextButton(onClick = { vm.refreshDmesg() }) { Text(t("تحديث", "Reload")) }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (f in listOf("ALL", "WARN", "ERR")) {
                        FilterChip(selected = dmesgFilter == f, onClick = { dmesgFilter = f }, label = { Text(f) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = dmesgQuery,
                    onValueChange = { dmesgQuery = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text(t("بحث داخل dmesg (cpufreq, wlan, bpf, thermal...)", "Filter dmesg (cpufreq, wlan, bpf, thermal...)")) }
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                ) {
                    LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filteredDmesg) { line ->
                            val c = when (line.level) {
                                "E" -> ObsidianPalette.Coral
                                "W" -> ObsidianPalette.Amber
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                text = "[${line.level}][${line.timestamp}] ${line.message}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = c
                            )
                        }
                    }
                }
            }
        }

        // 4. APP APPEARANCE, LANGUAGE (RTL/LTR) & TELEMETRY SETTINGS
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("إعدادات Obsidian Studio (اللغة، الثيم، التحديث)", "Obsidian Studio Settings"),
                    subtitle = t("تبديل فوري بين العربية (خط Expo Arabic) والإنجليزية وثيمات M3 Expressive", "Instant Arabic (Expo Arabic) / English & M3 Expressive themes"),
                    icon = ObsidianIcons.Tune,
                    accent = ObsidianPalette.Amethyst
                )
                Spacer(Modifier.height(8.dp))
                ChipSelectorRow(
                    title = t("لغة الواجهة (Language)", "App Language"),
                    options = AppLanguage.entries.map { it.code },
                    selected = settings.language.code,
                    labelTransform = { code ->
                        when (AppLanguage.fromCode(code)) {
                            AppLanguage.ARABIC -> "العربية (Expo RTL)"
                            AppLanguage.ENGLISH -> "English (LTR)"
                            AppLanguage.SYSTEM -> if (isAr) "لغة النظام" else "System Default"
                        }
                    },
                    onSelect = { code -> vm.updateSettings { it.copy(language = AppLanguage.fromCode(code)) } }
                )
                ChipSelectorRow(
                    title = t("المظهر (Material 3 Theme)", "Material 3 Theme"),
                    options = AppThemeMode.entries.map { it.code },
                    selected = settings.themeMode.code,
                    labelTransform = { code ->
                        when (AppThemeMode.fromCode(code)) {
                            AppThemeMode.OBSIDIAN_DARK -> if (isAr) "Obsidian داكن" else "Obsidian Dark"
                            AppThemeMode.AMOLED_BLACK -> if (isAr) "أسود AMOLED" else "AMOLED Black"
                            AppThemeMode.DYNAMIC_SYSTEM -> if (isAr) "Material You ديناميكي" else "Dynamic You"
                            AppThemeMode.LIGHT -> if (isAr) "فاتح" else "Light"
                        }
                    },
                    onSelect = { code -> vm.updateSettings { it.copy(themeMode = AppThemeMode.fromCode(code)) } }
                )
                ChipSelectorRow(
                    title = t("سرعة تحديث لوحة القيادة", "Dashboard Refresh Interval"),
                    options = listOf("500", "1000", "1500", "2000", "5000"),
                    selected = settings.pollIntervalMs.toString(),
                    labelTransform = { "${it} ms" },
                    onSelect = { ms ->
                        ms.toLongOrNull()?.let { v -> vm.updateSettings { it.copy(pollIntervalMs = v) } }
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Obsidian Studio v${BuildConfig.VERSION_NAME} · Built for Obsidian Kernel (SM6250 / miatoll) by AbdoElbanaa",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }

    previewReport?.let { rep ->
        val content = remember(rep.markdownPath) {
            try { File(rep.markdownPath).readText() } catch (_: Throwable) { rep.summaryText }
        }
        AlertDialog(
            onDismissRequest = { previewReport = null },
            title = { Text(rep.title, fontWeight = FontWeight.Bold) },
            text = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                ) {
                    LazyColumn(contentPadding = PaddingValues(10.dp)) {
                        item {
                            Text(
                                text = content,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.shareReport(rep.markdownPath, "text/markdown") }) {
                    Text(t("مشاركة التقرير", "Share Report"))
                }
            },
            dismissButton = {
                TextButton(onClick = { previewReport = null }) { Text(t("إغلاق", "Close")) }
            }
        )
    }
}

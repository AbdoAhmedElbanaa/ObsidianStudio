package com.abdoelbanaa.obsidianstudio.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.model.KernelProfile
import com.abdoelbanaa.obsidianstudio.core.model.PerAppRule
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun ProfilesScreen(
    vm: ObsidianViewModel,
    onOpenAiSettings: () -> Unit = {}
) {
    LaunchedEffect(Unit) { vm.refreshProfilesAndRules() }

    val profiles by vm.profiles.collectAsState()
    val rules by vm.perAppRules.collectAsState()
    val settings by vm.settings.collectAsState()
    val aiCfg by vm.aiConfig.collectAsState()
    val apps by vm.installedApps.collectAsState()
    val isAr = LocalIsArabic.current
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var showCreateDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showPerAppDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. HEADER & ACTIONS
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("بروفايلات Obsidian الذكية", "Obsidian Expert Profiles"),
                    subtitle = t("تحويل شامل وفوري لكل الـ Governors وGPU والذاكرة والشبكة بضغطة واحدة", "One-tap multi-subsystem presets tuned specifically for Obsidian Kernel"),
                    icon = ObsidianIcons.Profiles,
                    accent = ObsidianPalette.Amethyst
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showCreateDialog = true }, modifier = Modifier.weight(1f)) {
                        Text(t("حفظ الإعدادات الحالية", "Save Live Profile"))
                    }
                    FilledTonalButton(onClick = { showImportDialog = true }) {
                        Text(t("استيراد JSON", "Import"))
                    }
                    OutlinedButton(onClick = onOpenAiSettings) {
                        Text(t("ربط AI", "AI Bind"))
                    }
                }
            }
        }

        // 2. PROFILES LIST (with Live Obsidian AI Workload Bindings)
        itemsIndexed(profiles, key = { idx, prof -> "prof_${idx}_${prof.id}" }) { _, prof ->
            val selected = prof.id == settings.activeProfileId
            val accent = when (prof.category) {
                "gaming" -> ObsidianPalette.Coral
                "dev" -> ObsidianPalette.Cyan
                "smooth" -> ObsidianPalette.Emerald
                "battery" -> ObsidianPalette.Amber
                "custom" -> ObsidianPalette.Amethyst
                else -> MaterialTheme.colorScheme.primary
            }
            val aiBindings = buildList {
                if (aiCfg.gamingProfileId == prof.id) add(if (isAr) "AI: ألعاب" else "AI: Gaming")
                if (aiCfg.computeProfileId == prof.id) add(if (isAr) "AI: برمجة" else "AI: Compute")
                if (aiCfg.mediaPackEnabled && aiCfg.mediaProfileId == prof.id) add(if (isAr) "AI: وسائط" else "AI: Media")
                if (aiCfg.thermalFallbackProfileId == prof.id) add(if (isAr) "AI: حرارة" else "AI: Thermal")
                if (aiCfg.lowBatteryProfileId == prof.id) add(if (isAr) "AI: بطارية" else "AI: Battery")
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { vm.applyProfile(prof) },
                shape = RoundedCornerShape(22.dp),
                color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) prof.nameAr else prof.nameEn,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (selected) StatusPill(t("مفعّل", "Active"), ObsidianPalette.Emerald)
                            StatusPill("${prof.knobs.size} knobs", accent)
                        }
                    }
                    if (aiBindings.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (tag in aiBindings) {
                                StatusPill(tag, ObsidianPalette.Amethyst)
                            }
                        }
                    }
                    Text(
                        text = if (isAr) prof.descriptionAr else prof.descriptionEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(vm.exportProfileJson(prof)))
                            vm.notify("Profile JSON copied to clipboard")
                        }) { Text(t("نسخ JSON", "Copy JSON")) }
                        if (!prof.isBuiltIn) {
                            TextButton(onClick = { vm.deleteCustomProfile(prof.id) }) {
                                Text(t("حذف", "Delete"), color = ObsidianPalette.Coral)
                            }
                        }
                        FilledTonalButton(onClick = { vm.applyProfile(prof) }) {
                            Text(t("تطبيق", "Apply"))
                        }
                    }
                }
            }
        }

        // 3. APPLY ON BOOT + BOOTLOOP SAFETY GUARD
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("التطبيق عند الإقلاع + حماية Bootloop", "Apply-on-Boot & Boot-Loop Guard"),
                    subtitle = t(
                        "يطبق البروفايل النشط بعد مهلة أمان، ويعطّل نفسه تلقائياً إذا حدث إعادة تشغيل غير متوقعة خلال 60 ثانية",
                        "Applies active profile after safety countdown and auto-disables if device reboots within 60s"
                    ),
                    icon = ObsidianIcons.Shield,
                    accent = ObsidianPalette.Emerald
                )
                if (settings.bootLoopGuardTripped) {
                    Spacer(Modifier.height(6.dp))
                    StatusPill(
                        t("تم تفعيل حماية Bootloop وإيقاف التطبيق التلقائي", "Boot-Loop Guard tripped — auto-apply paused"),
                        ObsidianPalette.Coral
                    )
                }
                ToggleSettingRow(
                    title = t("تطبيق البروفايل النشط تلقائياً عند الإقلاع", "Apply Active Profile on Boot"),
                    subtitle = t("مع إشعار عدّ تنازلي قابل للإلغاء", "With cancellable countdown notification"),
                    checked = settings.applyOnBoot,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(applyOnBoot = on, bootLoopGuardTripped = false) } }
                )
                SliderSettingRow(
                    title = t("مهلة الأمان قبل التطبيق (ثانية)", "Boot Safety Delay (seconds)"),
                    value = settings.bootDelaySeconds.toFloat(),
                    valueRange = 5f..60f,
                    valueLabel = "${settings.bootDelaySeconds}s",
                    onValueChangeFinished = { v -> vm.updateSettings { it.copy(bootDelaySeconds = v.roundToInt()) } }
                )
            }
        }

        // 4. PER-APP AUTO-PROFILE ENGINE
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("بروفايل تلقائي لكل تطبيق (Per-App)", "Per-App Auto-Profile Engine"),
                    subtitle = t("تبديل تلقائي إلى Gaming Pro عند فتح الألعاب أو DevKit عند فتح Termux", "Auto-switch to Gaming Pro for games or DevKit for Termux"),
                    icon = ObsidianIcons.Rocket,
                    accent = ObsidianPalette.Cyan,
                    trailing = {
                        FilledTonalButton(onClick = {
                            vm.loadInstalledApps()
                            showPerAppDialog = true
                        }) { Text(t("إضافة", "Add")) }
                    }
                )
                ToggleSettingRow(
                    title = t("تفعيل محرك Per-App في الخلفية", "Enable Per-App Profile Watcher"),
                    subtitle = t("يتطلب إذن Usage Access لمعرفة التطبيق المفتوح", "Requires Usage Access permission"),
                    checked = settings.perAppEnabled,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(perAppEnabled = on) } }
                )
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) {
                    Text(t("فتح إعدادات Usage Access", "Open Usage Access Settings"))
                }

                for (rule in rules) {
                    val pName = profiles.firstOrNull { it.id == rule.profileId }?.let { if (isAr) it.nameAr else it.nameEn } ?: rule.profileId
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.appLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("${rule.packageName} → $pName", style = MaterialTheme.typography.labelSmall, color = ObsidianPalette.Cyan)
                        }
                        TextButton(onClick = { vm.deletePerAppRule(rule.packageName) }) {
                            Text(t("حذف", "Remove"), color = ObsidianPalette.Coral)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }

    // Create custom profile dialog
    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(t("حفظ بروفايل من إعدادات الكيرنل الحالية", "Save Current Kernel Settings")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(t("اسم البروفايل", "Profile Name")) }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(t("وصف اختياري", "Description")) })
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createProfileFromLive(name, desc)
                    showCreateDialog = false
                }) { Text(t("حفظ", "Save")) }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text(t("إلغاء", "Cancel")) } }
        )
    }

    // Import JSON dialog
    if (showImportDialog) {
        var rawJson by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(t("استيراد بروفايل JSON", "Import Profile JSON")) },
            text = {
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    label = { Text("JSON") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.importProfileJson(rawJson)
                    showImportDialog = false
                }) { Text(t("استيراد", "Import")) }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text(t("إلغاء", "Cancel")) } }
        )
    }

    // Per-App Rule Dialog
    if (showPerAppDialog) {
        var appQuery by remember { mutableStateOf("") }
        var chosenProfileId by remember { mutableStateOf(profiles.firstOrNull()?.id ?: "gaming_pro") }
        AlertDialog(
            onDismissRequest = { showPerAppDialog = false },
            title = { Text(t("ربط تطبيق ببروفايل Obsidian", "Bind App to Profile")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipSelectorRow(
                        title = t("البروفايل المستهدف", "Target Profile"),
                        options = profiles.map { it.id },
                        selected = chosenProfileId,
                        labelTransform = { id -> profiles.firstOrNull { it.id == id }?.nameEn ?: id },
                        onSelect = { chosenProfileId = it }
                    )
                    OutlinedTextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        singleLine = true,
                        label = { Text(t("ابحث عن تطبيق...", "Search installed apps...")) }
                    )
                    val filteredApps = apps.filter {
                        appQuery.isBlank() || it.label.contains(appQuery, true) || it.packageName.contains(appQuery, true)
                    }.take(12)
                    Column(modifier = Modifier.heightIn(max = 220.dp)) {
                        for (a in filteredApps) {
                            TextButton(
                                onClick = {
                                    vm.savePerAppRule(PerAppRule(a.packageName, a.label, chosenProfileId, true))
                                    showPerAppDialog = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${a.label} (${a.packageName})", maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showPerAppDialog = false }) { Text(t("إغلاق", "Close")) } }
        )
    }
}

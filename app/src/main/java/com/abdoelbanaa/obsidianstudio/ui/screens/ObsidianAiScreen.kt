package com.abdoelbanaa.obsidianstudio.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.ai.*
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AiTabMode { LIVE_AI, PROFILES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObsidianAiScreen(
    vm: ObsidianViewModel,
    initialSubTab: AiTabMode = AiTabMode.LIVE_AI,
    openSettings: Boolean = false,
    onOpenSettingsChange: (Boolean) -> Unit,
    onOpenCpu: () -> Unit = {},
    onOpenGpu: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenBattery: () -> Unit = {},
    onOpenWakelock: () -> Unit = {},
    onOpenVibration: () -> Unit = {},
    onOpenDisplay: () -> Unit = {},
    onOpenThermal: () -> Unit = {}
) {
    if (openSettings) {
        AiSettingsScreen(vm = vm, onBack = { onOpenSettingsChange(false) })
        return
    }

    var subTab by remember(initialSubTab) { mutableStateOf(initialSubTab) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Segmented Header: Live Obsidian AI | Profiles + Dedicated AI Settings Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                SegmentedButton(
                    selected = subTab == AiTabMode.LIVE_AI,
                    onClick = { subTab = AiTabMode.LIVE_AI },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) {
                    Text(t("محرك Obsidian AI", "Obsidian AI"), fontWeight = FontWeight.SemiBold)
                }
                SegmentedButton(
                    selected = subTab == AiTabMode.PROFILES,
                    onClick = { subTab = AiTabMode.PROFILES },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) {
                    Text(t("البروفايلات", "Profiles"), fontWeight = FontWeight.SemiBold)
                }
            }
            FilledTonalIconButton(onClick = { onOpenSettingsChange(true) }) {
                Icon(ObsidianIcons.Tune, contentDescription = t("إعدادات محرك AI", "AI Settings"))
            }
        }

        if (subTab == AiTabMode.PROFILES) {
            ProfilesScreen(vm = vm, onOpenAiSettings = { onOpenSettingsChange(true) })
        } else {
            LiveAiBrainContent(
                vm = vm,
                onOpenSettings = { onOpenSettingsChange(true) },
                onOpenCpu = onOpenCpu,
                onOpenGpu = onOpenGpu,
                onOpenMemory = onOpenMemory,
                onOpenBattery = onOpenBattery,
                onOpenWakelock = onOpenWakelock,
                onOpenVibration = onOpenVibration,
                onOpenDisplay = onOpenDisplay,
                onOpenThermal = onOpenThermal
            )
        }
    }
}

@Composable
private fun LiveAiBrainContent(
    vm: ObsidianViewModel,
    onOpenSettings: () -> Unit,
    onOpenCpu: () -> Unit,
    onOpenGpu: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenWakelock: () -> Unit,
    onOpenVibration: () -> Unit,
    onOpenDisplay: () -> Unit,
    onOpenThermal: () -> Unit
) {
    val live by vm.aiLiveState.collectAsState()
    val cfg by vm.aiConfig.collectAsState()
    val snap by vm.snapshot.collectAsState()
    val fcCfg by vm.fastChargeConfig.collectAsState()
    val wlCfg by vm.wakelockConfig.collectAsState()
    val vibCfg by vm.vibrationConfig.collectAsState()
    val dispCfg by vm.displayConfig.collectAsState()
    val decisions by vm.aiDecisions.collectAsState()
    val memories by vm.aiAppMemories.collectAsState()
    val isAr = LocalIsArabic.current
    val context = LocalContext.current

    val hasUsageAccess = remember(live.timestampMs) { vm.hasUsageAccess() }
    val winnerColor = workloadColor(live.winner)
    val activeSession = live.activeSession
    val controlledKeys = activeSession?.controlledSubsystems?.toSet().orEmpty()

    val acceptedCount = decisions.count { it.actionTaken == "USER_ACCEPTED" || it.actionTaken == "USER_ALWAYS_AUTO" }
    val dismissedCount = decisions.count { it.actionTaken == "USER_DISMISSED" }
    val totalFeedback = acceptedCount + dismissedCount
    val accuracyPct = if (totalFeedback > 0) (acceptedCount * 100 / totalFeedback) else 100

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. LIVE AI BRAIN v2.0 HERO CARD
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, winnerColor.copy(alpha = 0.45f)),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    winnerColor.copy(alpha = 0.24f),
                                    MaterialTheme.colorScheme.surfaceContainer,
                                    ObsidianPalette.AmethystDeep.copy(alpha = 0.22f)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadialGauge(
                                progress = live.confidencePct / 100f,
                                valueText = "${live.confidencePct}%",
                                label = t("الثقة", "Conf"),
                                accentColor = winnerColor,
                                sizeDp = 88.dp
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = t("Obsidian AI v2.0 · المنسّق الذكي الشامل", "Obsidian AI v2.0 · Unified Orchestrator"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isAr) live.winner.titleAr else live.winner.titleEn,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = winnerColor
                                )
                                Text(
                                    text = "${t("الوضع", "Mode")}: ${if (isAr) cfg.operatingMode.titleAr else cfg.operatingMode.titleEn}" +
                                        if (live.decisionReason.isNotBlank()) " · ${live.decisionReason}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = cfg.enabled,
                                onCheckedChange = { on -> vm.updateAiConfig { it.copy(enabled = on) } }
                            )
                        }

                        // Live Telemetry & Readiness Pills
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPill(
                                text = if (live.kernelLink.available) {
                                    t("نواة AI متصلة (${live.kernelLink.inferenceUs}µs)", "Kernel AI Linked (${live.kernelLink.inferenceUs}µs)")
                                } else {
                                    t("محرك التطبيق MLP (${live.inferenceMicros}µs)", "App MLP (${live.inferenceMicros}µs)")
                                },
                                color = if (live.kernelLink.available) ObsidianPalette.Emerald else ObsidianPalette.Cyan
                            )
                            StatusPill(
                                text = if (hasUsageAccess) t("اكتشاف التطبيقات ✓", "App Detection ✓") else t("Usage Access مطلوب", "Needs Usage Access"),
                                color = if (hasUsageAccess) ObsidianPalette.Emerald else ObsidianPalette.Amber
                            )
                            if (live.nightCoolChargingActive) {
                                StatusPill(t("شحن ليلي بارد 🌙", "Night Cool Chg 🌙"), ObsidianPalette.Cyan)
                            }
                            if (live.activeScheduleTag.isNotBlank()) {
                                StatusPill(live.activeScheduleTag, ObsidianPalette.Amethyst)
                            }
                            if (live.features.foregroundLabel.isNotBlank()) {
                                val appBadge = when {
                                    live.features.isGameCategory -> "🎮 "
                                    live.features.isDevComputeApp -> "💻 "
                                    live.features.isMediaApp -> "🎬 "
                                    else -> ""
                                }
                                StatusPill("$appBadge${live.features.foregroundLabel.take(18)}", ObsidianPalette.Cyan)
                            }
                        }

                        // Active Boost / Guard Session Banner with 1-Tap Restore
                        if (activeSession != null) {
                            val boostAccent = workloadColor(activeSession.targetClass)
                            val elapsedSec = ((System.currentTimeMillis() - activeSession.startedAtMs) / 1000L).coerceAtLeast(0L)
                            val elapsedStr = if (elapsedSec >= 60L) "${elapsedSec / 60}m ${elapsedSec % 60}s" else "${elapsedSec}s"
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = boostAccent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, boostAccent.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = "${t("جلسة نشطة", "Active Session")}: ${if (isAr) activeSession.targetClass.titleAr else activeSession.targetClass.titleEn}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = boostAccent
                                            )
                                            Text(
                                                text = "${activeSession.appliedSummary.ifBlank { activeSession.triggeredBy }} · $elapsedStr",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        FilledTonalButton(
                                            onClick = { vm.restoreAiBaselineNow() },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(t("استعادة الآن", "Restore Now"), style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if (activeSession.controlledSubsystems.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            for (k in activeSession.controlledSubsystems) {
                                                val sub = AiSubsystem.fromKey(k)
                                                if (sub != null) {
                                                    StatusPill(if (isAr) sub.titleAr else sub.titleEn, boostAccent)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!hasUsageAccess) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = ObsidianPalette.Amber.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, ObsidianPalette.Amber.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = t(
                                            "فعّل إذن Usage Access لتمكين اكتشاف الألعاب وتطبيقات البرمجة والفيديو تلقائياً",
                                            "Grant Usage Access so AI detects Games, Dev & Video apps automatically"
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianPalette.Amber,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }) { Text(t("تفعيل", "Grant")) }
                                }
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenSettings,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(t("صفحة إعدادات محرك AI الكاملة", "Full AI Settings"))
                            }
                            FilledTonalButton(onClick = { vm.syncAiToKernelNow() }) {
                                Text(t("مزامنة", "Sync"))
                            }
                        }
                    }
                }
            }
        }

        // 2. UNIFIED AI ECOSYSTEM MATRIX (ALL 6 INTERCONNECTED SUBSYSTEMS — TAP TO JUMP!)
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("منظومة الترابط الشامل مع محرك AI", "Unified AI Connected Ecosystem"),
                    subtitle = t("كل أنظمة التطبيق مترابطة ومُنسّقة لحظياً مع محرك الذكاء — اضغط على أي نظام للتحكم المباشر", "Every subsystem is synchronized with Obsidian AI — tap any module to jump directly"),
                    icon = ObsidianIcons.Shield,
                    accent = ObsidianPalette.Emerald
                )
                Spacer(Modifier.height(10.dp))

                val fcModeLabel = when (if (snap.chargingTruth.supported) snap.chargingTruth.mode else fcCfg.mode) {
                    2 -> "Turbo"
                    1 -> "Fast"
                    else -> "Stock"
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiSubsystemTile(
                            title = t("المعالج والـ Governors", "CPU & Profiles"),
                            status = "${snap.littleGov} / ${snap.bigGov}",
                            aiManaged = AiSubsystem.CPU_PROFILES.key in controlledKeys,
                            accent = ObsidianPalette.Amethyst,
                            icon = ObsidianIcons.Cpu,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenCpu
                        )
                        AiSubsystemTile(
                            title = t("GPU وAdreno Idler", "GPU & Idler"),
                            status = "${snap.gpuFreqMhz}MHz · ${if (snap.adrenoIdlerActive) "Idler ON" else "Idler OFF"}",
                            aiManaged = AiSubsystem.GPU_IDLER.key in controlledKeys,
                            accent = ObsidianPalette.Coral,
                            icon = ObsidianIcons.Gpu,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenGpu
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiSubsystemTile(
                            title = t("FastChargePro والشحن", "FastChargePro"),
                            status = when {
                                snap.chargingSuspended -> t("Bypass نشط", "Bypass ON")
                                live.nightCoolChargingActive -> t("شحن ليلي بارد", "Night Cool")
                                else -> "$fcModeLabel · ${snap.chargingTruth.guardState}"
                            },
                            aiManaged = AiSubsystem.FAST_CHARGE.key in controlledKeys || live.nightCoolChargingActive,
                            accent = ObsidianPalette.Emerald,
                            icon = ObsidianIcons.Battery,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenBattery
                        )
                        AiSubsystemTile(
                            title = t("Wakelock والطاقة", "WakelockPro"),
                            status = if (snap.wakelockBlockerEnabled && snap.wakelockBlockedRulesCount > 0) {
                                "${snap.wakelockBlockedRulesCount}r · LPM ${if (snap.lpmDeepSleepEnabled) "ON" else "OFF"}"
                            } else if (wlCfg.hasCustomSaved) {
                                t("مضبوط · LPM ON", "Saved · LPM ON")
                            } else {
                                "LPM ${if (snap.lpmDeepSleepEnabled) "C3/C4" else "OFF"}"
                            },
                            aiManaged = AiSubsystem.WAKELOCK_POWER.key in controlledKeys,
                            accent = ObsidianPalette.Cyan,
                            icon = ObsidianIcons.Wakelock,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenWakelock
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiSubsystemTile(
                            title = t("الاهتزاز AW8624", "AW8624 Haptics"),
                            status = if (cfg.gamingHapticsBoost) t("4D ألعاب مرتبط", "4D Gaming Linked")
                            else if (vibCfg.hasCustomSaved) t("إعداد محفوظ", "Saved Profile")
                            else t("مراقبة عادية", "Baseline"),
                            aiManaged = AiSubsystem.HAPTICS.key in controlledKeys,
                            accent = ObsidianPalette.Amethyst,
                            icon = ObsidianIcons.Haptics,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenVibration
                        )
                        AiSubsystemTile(
                            title = t("الشاشة وDC Dimming", "Display & DC"),
                            status = if (cfg.mediaDcDimming || cfg.nightDcDimming) t("DC مرتبط بـ AI", "AI DC Linked")
                            else if (dispCfg.antiFlickerDc > 0) "DC Dimming ON"
                            else t("ألوان KCAL", "KCAL Active"),
                            aiManaged = AiSubsystem.DISPLAY.key in controlledKeys,
                            accent = ObsidianPalette.Amber,
                            icon = ObsidianIcons.Display,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenDisplay
                        )
                    }
                }
            }
        }

        // 3. INSTANT OPERATING MODE SELECTOR (Prompt vs Auto Silent vs Hybrid vs Monitor)
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("وضع عمل الذكاء الاصطناعي", "AI Operating Mode"),
                    subtitle = when (cfg.operatingMode) {
                        AiOperatingMode.HYBRID -> t("إشعار تفاعلي للألعاب/المهام الجديدة + تفعيل تلقائي صامت للتطبيقات المعتمدة والطوارئ الحرارية والليل", "Interactive prompt for new workloads + silent auto for trusted apps, thermal saves & Night Quiet")
                        AiOperatingMode.ADVISORY -> t("يقترح عليك دائماً عبر إشعار تفاعلي (تفعيل الآن / تلقائي دائماً / تجاهل) قبل أي تغيير", "Always notifies with 1-tap Accept / Always Auto / Dismiss before changing settings")
                        AiOperatingMode.AUTONOMOUS -> t("تحكم تلقائي كامل لحظياً بكل الأنظمة مع استعادة دقيقة لجميع الإعدادات بعد الانتهاء", "Full silent autonomous real-time orchestration across all subsystems + full auto-restore")
                        AiOperatingMode.SHADOW -> t("مراقبة وتحليل لحظي فقط بدون تعديل إعدادات الكيرنل", "Live classification & telemetry logging only without changing kernel knobs")
                    },
                    icon = ObsidianIcons.AiBrain,
                    accent = ObsidianPalette.Amethyst
                )
                Spacer(Modifier.height(10.dp))
                ChipSelectorRow(
                    title = t("اختر أسلوب التفاعل", "Select Behavior Mode"),
                    options = AiOperatingMode.entries.map { it.code },
                    selected = cfg.operatingMode.code,
                    labelTransform = { code ->
                        val m = AiOperatingMode.fromCode(code)
                        if (isAr) m.titleAr else m.titleEn
                    },
                    onSelect = { code ->
                        vm.updateAiConfig { it.copy(operatingMode = AiOperatingMode.fromCode(code)) }
                    }
                )
            }
        }

        // 4. LIVE 6-CLASS NEURAL PROBABILITY DISTRIBUTION + LIVE FEATURES
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("توزيع احتمالات الشبكة العصبية الحيّ (16→24→6)", "Live Neural MLP Probabilities (16→24→6)"),
                    subtitle = "${t("استدلال MLP", "MLP")} ${live.inferenceMicros}µs · ${t("نواة", "Kernel")}: ${live.kernelLink.totalInferences} inf / ${live.kernelLink.totalTransitions} shifts",
                    icon = ObsidianIcons.Dashboard,
                    accent = ObsidianPalette.Cyan
                )
                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (cls in AiWorkloadClass.entries) {
                        val prob = (live.probabilities[cls.kernelName] ?: 0f).coerceIn(0f, 1f)
                        val anim by animateFloatAsState(prob, tween(350), label = cls.kernelName)
                        val col = workloadColor(cls)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isAr) cls.titleAr else cls.titleEn,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (cls == live.winner) FontWeight.Bold else FontWeight.Normal,
                                color = if (cls == live.winner) col else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(118.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(11.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(anim.coerceAtLeast(0.02f))
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(col)
                                )
                            }
                            Text(
                                text = "${(prob * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = col,
                                modifier = Modifier.width(36.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                val f = live.features
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniKpiBox("GPU", "${f.gpuBusyPct.toInt()}%", "${f.gpuFreqMhz} MHz", ObsidianPalette.Coral, Modifier.weight(1f))
                    MiniKpiBox("BIG / LIT", "${f.bigLoadPct.toInt()}% / ${f.littleLoadPct.toInt()}%", "Touch ${f.touchRatePerSec.toInt()}/s", ObsidianPalette.Amethyst, Modifier.weight(1f))
                    MiniKpiBox(
                        label = t("انحدار الحرارة", "Thermal dT"),
                        value = String.format(Locale.US, "%+.1f°/m", f.tempSlopeCPerMin),
                        subValue = fmtTemp(f.socTempC),
                        accent = if (f.tempSlopeCPerMin >= cfg.thermalSlopeTriggerCPerMin || f.fastChargeGuardActive) ObsidianPalette.Coral else ObsidianPalette.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. COMPLETE 6-WORKLOAD QUICK TRIGGERS & PROMPT SIMULATION
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("التشغيل اليدوي الفوري واختبار الإشعارات", "Instant 6-Workload Triggers & Prompt Tests"),
                    subtitle = t("فعّل أي حزمة AI شاملة فوراً (مع استعادة بضغطة واحدة) أو اختبر الإشعارات التفاعلية", "Activate any complete cross-subsystem AI pack instantly (1-tap restore) or test heads-up prompts"),
                    icon = ObsidianIcons.Rocket,
                    accent = ObsidianPalette.Coral
                )
                Spacer(Modifier.height(10.dp))

                // 6-Workload Manual Activation Grid (3 rows x 2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.GAMING) },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("🎮 وضع الألعاب", "🎮 Gaming Pack"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        FilledTonalButton(
                            onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.HEAVY_COMPUTE) },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("💻 برمجة وبناء", "💻 Compute/Dev"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.MEDIA) },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("🎬 فيديو وبث", "🎬 Media Pack"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        FilledTonalButton(
                            onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.IDLE_BATTERY) },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("🔋 سكون وبطارية", "🔋 Battery+WL"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.THERMAL_GUARD) },
                            modifier = Modifier.weight(1f)
                        ) { Text(t("🌡️ حماية حرارية", "🌡️ Thermal Guard"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        OutlinedButton(
                            onClick = {
                                if (activeSession != null) vm.restoreAiBaselineNow()
                                else vm.applyAiWorkloadManually(AiWorkloadClass.DAILY_SMOOTH)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (activeSession != null) t("↩ استعادة الأساس", "↩ Restore Base")
                                else t("✨ يومي سلس", "✨ Daily Smooth"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(onClick = { vm.triggerAiTestPrompt(AiWorkloadClass.GAMING) }) {
                        Text(t("تجربة إشعار الألعاب", "Test Gaming Prompt"))
                    }
                    TextButton(onClick = { vm.triggerAiTestPrompt(AiWorkloadClass.HEAVY_COMPUTE) }) {
                        Text(t("تجربة DevKit", "Test DevKit"))
                    }
                    TextButton(onClick = { vm.triggerAiTestPrompt(AiWorkloadClass.MEDIA) }) {
                        Text(t("تجربة الوسائط", "Test Media"))
                    }
                    TextButton(onClick = { vm.triggerAiTestPrompt(AiWorkloadClass.THERMAL_GUARD) }) {
                        Text(t("تجربة الحرارة", "Test Thermal"))
                    }
                }
            }
        }

        // 6. AI LEARNING STATS & LIVE DISCOVERY TIMELINE
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("ذكاء التعلّم وسجل الاكتشافات اللحظي (${decisions.size})", "AI Learning & Live Discovery Timeline (${decisions.size})"),
                    subtitle = "${t("دقة القبول", "Acceptance")}: $accuracyPct% · ${memories.size} ${t("تطبيق متعلَّم", "learned apps")}",
                    icon = ObsidianIcons.Report,
                    accent = ObsidianPalette.Emerald,
                    trailing = {
                        if (decisions.isNotEmpty()) {
                            TextButton(onClick = { vm.clearAiHistory() }) { Text(t("مسح", "Clear")) }
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                if (decisions.isEmpty()) {
                    Text(
                        text = t(
                            "لم تُسجَّل اكتشافات بعد — ابدأ اللعب أو فعّل أي حزمة أعلاه لمشاهدة قرارات المحرك وترابط الأنظمة لحظياً.",
                            "No discoveries logged yet — launch a game or run any pack above to see real-time AI decisions."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        itemsIndexed(decisions.take(30), key = { idx, ev -> "ai_ev_${idx}_${ev.id}" }) { _, ev ->
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ev.timestampMs))
            val col = workloadColor(ev.detectedClass)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, col.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "${if (isAr) ev.detectedClass.titleAr else ev.detectedClass.titleEn} (${ev.confidencePct}%) · ${ev.actionTaken}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = col
                        )
                        Text(
                            text = "${if (ev.appLabel.isNotBlank()) "${ev.appLabel} · " else ""}${ev.details}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(ts, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun AiSubsystemTile(
    title: String,
    status: String,
    aiManaged: Boolean,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val borderColor = if (aiManaged) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val bgColor = if (aiManaged) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                if (aiManaged) {
                    Text(
                        text = t("AI نشط", "AI LIVE"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun workloadColor(cls: AiWorkloadClass): Color = when (cls) {
    AiWorkloadClass.GAMING -> ObsidianPalette.Coral
    AiWorkloadClass.HEAVY_COMPUTE -> ObsidianPalette.Cyan
    AiWorkloadClass.MEDIA -> ObsidianPalette.Amethyst
    AiWorkloadClass.DAILY_SMOOTH -> ObsidianPalette.Emerald
    AiWorkloadClass.IDLE_BATTERY -> ObsidianPalette.Amber
    AiWorkloadClass.THERMAL_GUARD -> ObsidianPalette.Crimson
}

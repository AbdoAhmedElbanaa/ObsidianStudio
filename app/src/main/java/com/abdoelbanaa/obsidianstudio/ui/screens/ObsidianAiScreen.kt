package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
    onOpenSettingsChange: (Boolean) -> Unit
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
            ProfilesScreen(vm = vm)
        } else {
            LiveAiBrainContent(vm = vm, onOpenSettings = { onOpenSettingsChange(true) })
        }
    }
}

@Composable
private fun LiveAiBrainContent(
    vm: ObsidianViewModel,
    onOpenSettings: () -> Unit
) {
    val live by vm.aiLiveState.collectAsState()
    val cfg by vm.aiConfig.collectAsState()
    val decisions by vm.aiDecisions.collectAsState()
    val memories by vm.aiAppMemories.collectAsState()
    val isAr = LocalIsArabic.current

    val winnerColor = workloadColor(live.winner)
    val acceptedCount = decisions.count { it.actionTaken == "USER_ACCEPTED" || it.actionTaken == "USER_ALWAYS_AUTO" }
    val dismissedCount = decisions.count { it.actionTaken == "USER_DISMISSED" }
    val totalFeedback = acceptedCount + dismissedCount
    val accuracyPct = if (totalFeedback > 0) (acceptedCount * 100 / totalFeedback) else 100

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. LIVE AI BRAIN HERO CARD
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
                                    text = t("الحالة المكتشفة لحظياً", "Real-Time AI State"),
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
                                    text = "${t("الوضع", "Mode")}: ${if (isAr) cfg.operatingMode.titleAr else cfg.operatingMode.titleEn}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = cfg.enabled,
                                onCheckedChange = { on -> vm.updateAiConfig { it.copy(enabled = on) } }
                            )
                        }

                        // Live Kernel & Model Telemetry Pills
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPill(
                                text = if (live.kernelLink.available) {
                                    t("نواة AI متصلة (${live.kernelLink.inferenceUs}µs)", "Kernel AI Linked (${live.kernelLink.inferenceUs}µs)")
                                } else {
                                    t("وضع التطبيق MLP (${live.inferenceMicros}µs)", "App MLP Active (${live.inferenceMicros}µs)")
                                },
                                color = if (live.kernelLink.available) ObsidianPalette.Emerald else ObsidianPalette.Cyan
                            )
                            live.currentlyBoostedClass?.let { boosted ->
                                StatusPill(
                                    text = "${t("مُعزّز الآن", "Boosted")}: ${if (isAr) boosted.titleAr else boosted.titleEn}",
                                    color = ObsidianPalette.Coral
                                )
                            }
                            if (live.activeScheduleTag.isNotBlank()) {
                                StatusPill(live.activeScheduleTag, ObsidianPalette.Amethyst)
                            }
                            if (live.features.foregroundLabel.isNotBlank()) {
                                StatusPill(live.features.foregroundLabel.take(18), ObsidianPalette.Cyan)
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenSettings,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(t("صفحة إعدادات محرك AI الكاملة", "Open Full AI Settings"))
                            }
                            FilledTonalButton(onClick = { vm.syncAiToKernelNow() }) {
                                Text(t("مزامنة", "Sync"))
                            }
                        }
                    }
                }
            }
        }

        // 2. INSTANT OPERATING MODE SELECTOR (Prompt vs Auto Silent vs Hybrid vs Monitor)
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("وضع عمل الذكاء الاصطناعي", "AI Operating Mode"),
                    subtitle = when (cfg.operatingMode) {
                        AiOperatingMode.HYBRID -> t("إشعار تفاعلي للألعاب/المهام الجديدة + تفعيل تلقائي صامت للتطبيقات المعتمدة والطوارئ الحرارية", "Interactive prompt for new workloads + silent auto for trusted apps & thermal saves")
                        AiOperatingMode.ADVISORY -> t("يقترح عليك دائماً عبر إشعار تفاعلي (تفعيل الآن / تلقائي دائماً / تجاهل) قبل أي تغيير", "Always notifies with 1-tap Accept / Always Auto / Dismiss before changing settings")
                        AiOperatingMode.AUTONOMOUS -> t("تحكم تلقائي كامل لحظياً بدون إزعاجك بإشعارات مع استعادة تلقائية بعد الانتهاء", "Full silent autonomous real-time tuning without prompt notifications + auto-restore")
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

        // 3. LIVE 6-CLASS NEURAL PROBABILITY DISTRIBUTION + 16 FEATURES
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
                        accent = if (f.tempSlopeCPerMin >= cfg.thermalSlopeTriggerCPerMin) ObsidianPalette.Coral else ObsidianPalette.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. INTERACTIVE SIMULATION & ONE-TAP BOOST TEST
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("اختبار الإشعار التفاعلي والتدخل الفوري", "Live Prompt Test & Instant Boost"),
                    subtitle = t("جرّب إشعار الألعاب التفاعلي بأزراره الثلاثة الآن أو فعّل أي وضع فوراً", "Test the 3-button Heads-Up AI notification right now or force a workload pack"),
                    icon = ObsidianIcons.Rocket,
                    accent = ObsidianPalette.Coral
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.triggerAiTestPrompt(AiWorkloadClass.GAMING) },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("اختبار إشعار الألعاب", "Test Gaming Prompt")) }
                    FilledTonalButton(
                        onClick = { vm.triggerAiTestPrompt(AiWorkloadClass.HEAVY_COMPUTE) },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("اختبار إشعار DevKit", "Test DevKit Prompt")) }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.GAMING) },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("تشغيل حزمة الألعاب", "Run Gaming Pack")) }
                    OutlinedButton(
                        onClick = { vm.applyAiWorkloadManually(AiWorkloadClass.THERMAL_GUARD) },
                        modifier = Modifier.weight(1f)
                    ) { Text(t("حماية حرارية الآن", "Thermal Guard")) }
                }
            }
        }

        // 5. AI LEARNING STATS & LIVE DISCOVERY TIMELINE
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
                            "لم تُسجَّل اكتشافات بعد — ابدأ اللعب أو اضغط «اختبار إشعار الألعاب» أعلاه لمشاهدة قرارات المحرك لحظياً.",
                            "No discoveries logged yet — launch a game or tap 'Test Gaming Prompt' above to see live AI decisions."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(decisions.take(30), key = { it.id }) { ev ->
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

fun workloadColor(cls: AiWorkloadClass): Color = when (cls) {
    AiWorkloadClass.GAMING -> ObsidianPalette.Coral
    AiWorkloadClass.HEAVY_COMPUTE -> ObsidianPalette.Cyan
    AiWorkloadClass.MEDIA -> ObsidianPalette.Amethyst
    AiWorkloadClass.DAILY_SMOOTH -> ObsidianPalette.Emerald
    AiWorkloadClass.IDLE_BATTERY -> ObsidianPalette.Amber
    AiWorkloadClass.THERMAL_GUARD -> ObsidianPalette.Crimson
}

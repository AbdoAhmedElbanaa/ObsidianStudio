package com.abdoelbanaa.obsidianstudio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.ai.AiSubsystem
import com.abdoelbanaa.obsidianstudio.core.model.KernelProfile
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    vm: ObsidianViewModel,
    onOpenCpu: () -> Unit,
    onOpenGpu: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenThermal: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenAi: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenWakelock: () -> Unit = {}
) {
    val snap by vm.snapshot.collectAsState()
    val history by vm.history.collectAsState()
    val settings by vm.settings.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val aiLive by vm.aiLiveState.collectAsState()
    val aiCfg by vm.aiConfig.collectAsState()
    val rootDiag by vm.rootDiagnostics.collectAsState()
    val isAr = LocalIsArabic.current
    val context = androidx.compose.ui.platform.LocalContext.current

    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId }
    var showProfileSheet by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. OBSIDIAN HERO MISSION-CONTROL BANNER
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, ObsidianPalette.Amethyst.copy(alpha = 0.35f)),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    ObsidianPalette.AmethystDeep.copy(alpha = 0.32f),
                                    MaterialTheme.colorScheme.surfaceContainer,
                                    ObsidianPalette.Emerald.copy(alpha = 0.12f)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(ObsidianPalette.Amethyst.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    ObsidianIcons.ObsidianCrystal,
                                    contentDescription = null,
                                    tint = ObsidianPalette.Amethyst,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Obsidian Studio",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = snap.kernelVersion.ifBlank { "4.14.357-Obsidian" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianPalette.Amethyst
                                )
                            }
                            FilledTonalButton(
                                onClick = { showProfileSheet = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isAr) activeProfile?.nameAr ?: "البروفايل" else activeProfile?.nameEn ?: "Profile",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }

                        // Status pills row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPill(
                                text = if (snap.rootGranted) t("روت UID=0", "Root UID=0") else t("بدون روت", "No Root"),
                                color = if (snap.rootGranted) ObsidianPalette.Emerald else ObsidianPalette.Coral
                            )
                            if (snap.ksuActive) StatusPill("KazeSU", ObsidianPalette.Amethyst)
                            if (snap.susfsActive) StatusPill("SuSFS", ObsidianPalette.Cyan)
                            if (snap.nomountActive) StatusPill("NoMount", ObsidianPalette.Emerald)
                            if (snap.lpmDeepSleepSupported) {
                                StatusPill(
                                    text = if (snap.lpmDeepSleepEnabled) "LPM C3/C4" else "LPM OFF!",
                                    color = if (snap.lpmDeepSleepEnabled) ObsidianPalette.Emerald else ObsidianPalette.Coral
                                )
                            }
                            if (snap.adrenoIdlerSupported && snap.adrenoIdlerActive) {
                                StatusPill("Adreno Idler", ObsidianPalette.Emerald)
                            }
                            if (snap.wakelockBlockerSupported && snap.wakelockBlockerEnabled && snap.wakelockBlockedRulesCount > 0) {
                                StatusPill(
                                    text = "WL ${snap.wakelockBlockedRulesCount}r · ${snap.wakelockTotalBlockedEvents}×",
                                    color = ObsidianPalette.Amethyst
                                )
                            }
                            if (snap.chargingTruth.supported) {
                                when (snap.chargingTruth.mode) {
                                    2 -> StatusPill(t("شحن Turbo", "Turbo Chg"), ObsidianPalette.Coral)
                                    1 -> StatusPill(t("شحن سريع", "Fast Chg"), ObsidianPalette.Amber)
                                }
                                if (snap.chargingTruth.usbPresent && snap.chargingTruth.trueChargeEnabled) {
                                    StatusPill(
                                        text = if (snap.chargingTruth.stage == "STAGE2_TRUE_CV") t("تشبّع 4.45V", "True CV") else "True-Chg",
                                        color = ObsidianPalette.Cyan
                                    )
                                }
                            }
                            StatusPill(
                                text = t("سبات عميق ${"%.0f".format(snap.deepSleepPct)}%", "Deep Sleep ${"%.0f".format(snap.deepSleepPct)}%"),
                                color = ObsidianPalette.Cyan
                            )
                            StatusPill(
                                text = t("تشغيل ${fmtDurationMs(snap.uptimeMs, true)}", "Up ${fmtDurationMs(snap.uptimeMs, false)}"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!snap.rootGranted) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = ObsidianPalette.Coral.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, ObsidianPalette.Coral.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = t(
                                            "صلاحية الروت (UID=0) غير مفعّلة بعد — فعّل Obsidian Studio من قائمة Superuser في KazeSU Manager ثم اضغط إعادة الاتصال.",
                                            "Root (UID=0) not granted yet — enable Obsidian Studio in KazeSU Manager Superuser list, then tap Reconnect."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ObsidianPalette.Coral
                                    )
                                    if (rootDiag.lastError.isNotBlank()) {
                                        Text(
                                            text = rootDiag.lastError,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { vm.requestRootAgain() },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 6.dp)
                                        ) {
                                            Text(t("إعادة الاتصال (UID=0)", "Reconnect Root"), style = MaterialTheme.typography.labelMedium)
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                val pm = context.packageManager
                                                val mgrPkgs = listOf("com.kazesu.manager", "me.weishu.kernelsu", "com.rifsxd.ksunext", "com.topjohnwu.magisk")
                                                val launch = mgrPkgs.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) }
                                                if (launch != null) {
                                                    context.startActivity(launch)
                                                } else {
                                                    vm.notify("Open KazeSU Manager manually and grant Obsidian Studio root")
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text("KazeSU", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. LIVE OBSIDIAN AI v2.0 STATUS & ACTIVE SESSION STRIP
        item {
            val aiAccent = workloadColor(aiLive.winner)
            val activeSession = aiLive.activeSession
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onOpenAi() },
                shape = RoundedCornerShape(22.dp),
                color = aiAccent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, aiAccent.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(ObsidianIcons.AiBrain, contentDescription = null, tint = aiAccent, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Obsidian AI · ${if (isAr) aiLive.winner.titleAr else aiLive.winner.titleEn} (${aiLive.confidencePct}%)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = aiAccent
                            )
                            Text(
                                text = "${if (isAr) aiCfg.operatingMode.titleAr else aiCfg.operatingMode.titleEn} · " +
                                    if (aiLive.kernelLink.available) t("نواة AI متصلة", "Kernel AI Linked") else "MLP ${aiLive.inferenceMicros}µs",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (activeSession != null) {
                            FilledTonalButton(
                                onClick = { vm.restoreAiBaselineNow() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(t("استعادة", "Restore"), style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onOpenAiSettings,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(t("إعدادات AI", "AI Settings"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (activeSession != null || aiLive.nightCoolChargingActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (activeSession != null) {
                                StatusPill(
                                    text = "${t("نشط", "ACTIVE")}: ${if (isAr) activeSession.targetClass.titleAr else activeSession.targetClass.titleEn}",
                                    color = workloadColor(activeSession.targetClass)
                                )
                                for (k in activeSession.controlledSubsystems) {
                                    val sub = AiSubsystem.fromKey(k)
                                    if (sub != null) {
                                        StatusPill(if (isAr) sub.titleAr else sub.titleEn, aiAccent)
                                    }
                                }
                            }
                            if (aiLive.nightCoolChargingActive) {
                                StatusPill(t("شحن ليلي بارد 🌙", "Night Cool Chg 🌙"), ObsidianPalette.Cyan)
                            }
                        }
                    }
                }
            }
        }

        // 3. QUICK ACTIONS CAROUSEL
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionPill(t("تعزيز ألعاب", "Gaming Boost"), ObsidianIcons.Rocket, ObsidianPalette.Coral) {
                    vm.triggerGamingBoost()
                }
                QuickActionPill(t("تنظيف الكاش", "Drop Caches"), ObsidianIcons.Memory, ObsidianPalette.Cyan) {
                    vm.dropCaches()
                }
                QuickActionPill(t("ضغط ZRAM", "Compact ZRAM"), ObsidianIcons.Tune, ObsidianPalette.Amethyst) {
                    vm.compactZram()
                }
                QuickActionPill(
                    text = if (snap.chargingSuspended) t("استئناف الشحن", "Resume Charge") else t("تجاوز الشحن", "Bypass Charge"),
                    icon = ObsidianIcons.Bolt,
                    color = if (snap.chargingSuspended) ObsidianPalette.Amber else ObsidianPalette.Emerald
                ) {
                    vm.toggleChargeBypass(!snap.chargingSuspended)
                }
                QuickActionPill(t("Wakelock والسكون", "Wakelock Studio"), ObsidianIcons.Wakelock, ObsidianPalette.Cyan) {
                    onOpenWakelock()
                }
                QuickActionPill(t("تقرير فوري", "Quick Report"), ObsidianIcons.Report, ObsidianPalette.Emerald) {
                    vm.generateReport("snapshot", "Obsidian Live Audit Snapshot")
                }
            }
        }

        // 3. DUAL-CLUSTER CPU LIVE VISUALIZER
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("المعالج المركزي (SM6250 · 8 أنوية)", "CPU Telemetry (SM6250 · Octa-Core)"),
                    subtitle = "${t("حمل كلي", "Total Load")}: ${snap.cpuTotalLoadPct.toInt()}% · LITTLE ${snap.littleGov} | BIG ${snap.bigGov}",
                    icon = ObsidianIcons.Cpu,
                    accent = ObsidianPalette.Amethyst,
                    trailing = {
                        TextButton(onClick = onOpenCpu) { Text(t("تحكم", "Tune")) }
                    }
                )
                Spacer(Modifier.height(10.dp))

                // LITTLE Cluster
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("العنقود الصغير LITTLE (0–5)", "LITTLE Cluster (0–5)"),
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianPalette.Cyan
                    )
                    Text(
                        text = "${snap.littleGov} · ${fmtFreqMhz(snap.littleCurKhz)} / ${fmtFreqMhz(snap.littleMaxKhz)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                ClusterCoreBars(
                    cores = snap.cores.filter { it.clusterId == 0 },
                    accentColor = ObsidianPalette.Cyan
                )

                Spacer(Modifier.height(12.dp))

                // BIG Cluster
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("العنقود الكبير BIG (6–7)", "BIG Cluster (6–7)"),
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianPalette.Amethyst
                    )
                    Text(
                        text = "${snap.bigGov} · ${fmtFreqMhz(snap.bigCurKhz)} / ${fmtFreqMhz(snap.bigMaxKhz)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                ClusterCoreBars(
                    cores = snap.cores.filter { it.clusterId == 1 },
                    accentColor = ObsidianPalette.Amethyst
                )

                Spacer(Modifier.height(12.dp))
                LiveLineChart(
                    values = history.cpuLoads,
                    lineColor = ObsidianPalette.Amethyst,
                    minY = 0f,
                    maxY = 100f,
                    height = 90.dp,
                    unitSuffix = "%"
                )
            }
        }

        // 4. GPU + RAM/ZRAM + BATTERY GAUGES ROW
        item {
            ObsidianCard {
                SectionHeader(
                    title = t("المعالج الرسومي والذاكرة والبطارية", "GPU · Memory · Battery"),
                    subtitle = t("مقاييس فورية حيّة للعتاد", "Real-time hardware telemetry gauges"),
                    icon = ObsidianIcons.Dashboard,
                    accent = ObsidianPalette.Emerald
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val gpuProg = if (snap.gpuMaxFreqMhz > 0) snap.gpuBusyPct / 100f else 0f
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onOpenGpu() }
                    ) {
                        RadialGauge(
                            progress = gpuProg,
                            valueText = "${snap.gpuFreqMhz}",
                            label = "GPU MHz",
                            accentColor = ObsidianPalette.Coral
                        )
                        Text(
                            text = "${snap.gpuBusyPct.toInt()}% · ${fmtTemp(snap.gpuTempC)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val ramProg = if (snap.ramTotalMb > 0) snap.ramUsedMb.toFloat() / snap.ramTotalMb.toFloat() else 0f
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onOpenMemory() }
                    ) {
                        RadialGauge(
                            progress = ramProg,
                            valueText = "${(ramProg * 100).toInt()}%",
                            label = "RAM",
                            accentColor = ObsidianPalette.Cyan
                        )
                        Text(
                            text = "${snap.ramUsedMb}/${snap.ramTotalMb} MB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onOpenBattery() }
                    ) {
                        RadialGauge(
                            progress = snap.batteryPct / 100f,
                            valueText = "${snap.batteryPct}%",
                            label = fmtTemp(snap.batteryTempC),
                            accentColor = if (snap.batteryPct > 25) ObsidianPalette.Emerald else ObsidianPalette.Coral
                        )
                        Text(
                            text = String.format(Locale.US, "%+.1fW · %dmA", snap.batteryPowerW, snap.batteryCurrentMa),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 5. ZRAM, MGLRU & PSI PRESSURE STALL CARD
        item {
            ObsidianCard(modifier = Modifier.clickable { onOpenMemory() }) {
                SectionHeader(
                    title = t("ZRAM وMGLRU وضغط النظام (PSI)", "ZRAM, MGLRU & System Pressure (PSI)"),
                    subtitle = "${snap.zramAlgo.uppercase()} · ${snap.zramDiskMb} MB · ${t("نسبة الضغط", "Ratio")} ${String.format(Locale.US, "%.2fx", snap.zramRatio)}",
                    icon = ObsidianIcons.Memory,
                    accent = ObsidianPalette.Cyan,
                    trailing = {
                        StatusPill(
                            text = if (snap.mglruEnabled) "MGLRU ON" else "MGLRU OFF",
                            color = if (snap.mglruEnabled) ObsidianPalette.Emerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniKpiBox(
                        label = "PSI CPU",
                        value = "${String.format(Locale.US, "%.1f", snap.psiCpu.someAvg10)}%",
                        subValue = "avg60 ${String.format(Locale.US, "%.1f", snap.psiCpu.someAvg60)}%",
                        accent = if (snap.psiCpu.someAvg10 > 20f) ObsidianPalette.Coral else ObsidianPalette.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiBox(
                        label = "PSI MEM",
                        value = "${String.format(Locale.US, "%.1f", snap.psiMem.someAvg10)}%",
                        subValue = "full ${String.format(Locale.US, "%.1f", snap.psiMem.fullAvg10)}%",
                        accent = if (snap.psiMem.fullAvg10 > 5f) ObsidianPalette.Coral else ObsidianPalette.Cyan,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiBox(
                        label = "PSI I/O",
                        value = "${String.format(Locale.US, "%.1f", snap.psiIo.someAvg10)}%",
                        subValue = "full ${String.format(Locale.US, "%.1f", snap.psiIo.fullAvg10)}%",
                        accent = if (snap.psiIo.someAvg10 > 15f) ObsidianPalette.Amber else ObsidianPalette.Amethyst,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 6. THERMAL & LIVE POWER / NETWORK STRIP
        item {
            ObsidianCard(modifier = Modifier.clickable { onOpenThermal() }) {
                SectionHeader(
                    title = t("الحرارة والطاقة والشبكة الحية", "Thermal, Power & Network Monitor"),
                    subtitle = "${t("أعلى مستشعر", "Hottest")}: ${snap.hottestZoneName.ifBlank { "SoC" }} (${fmtTemp(snap.hottestTempC)})",
                    icon = ObsidianIcons.Thermal,
                    accent = if (snap.hottestTempC > 55f) ObsidianPalette.Coral else ObsidianPalette.Amber,
                    trailing = { TextButton(onClick = onOpenThermal) { Text(t("المستشعرات", "Sensors")) } }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniKpiBox(
                        label = t("أعلى حرارة", "Peak SoC"),
                        value = fmtTemp(snap.hottestTempC),
                        subValue = snap.hottestZoneName.take(14),
                        accent = if (snap.hottestTempC > 55f) ObsidianPalette.Coral else ObsidianPalette.Amber,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiBox(
                        label = t("التحميل ↓", "Net RX ↓"),
                        value = fmtRateKbps(snap.netRxKbps),
                        subValue = "TX ↑ ${fmtRateKbps(snap.netTxKbps)}",
                        accent = ObsidianPalette.Cyan,
                        modifier = Modifier.weight(1f)
                    )
                    MiniKpiBox(
                        label = t("صحة البطارية", "Bat Health"),
                        value = if (snap.batteryHealthPct > 0f) "${snap.batteryHealthPct.toInt()}%" else snap.batteryHealth,
                        subValue = "${snap.batteryCycles} ${t("دورة", "cycles")}",
                        accent = ObsidianPalette.Emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                LiveLineChart(
                    values = history.tempsC,
                    lineColor = ObsidianPalette.Amber,
                    minY = 20f,
                    maxY = 70f,
                    height = 80.dp,
                    unitSuffix = "°C"
                )
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }

    if (showProfileSheet) {
        ModalBottomSheet(onDismissRequest = { showProfileSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("التبديل السريع لبروفايل Obsidian", "Quick Switch Obsidian Profile"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = {
                        showProfileSheet = false
                        onOpenProfiles()
                    }) { Text(t("الكل", "Manage")) }
                }
                for (prof in profiles) {
                    val selected = prof.id == settings.activeProfileId
                    ProfileQuickRow(prof, selected, isAr) {
                        vm.applyProfile(prof)
                        showProfileSheet = false
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    text: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ProfileQuickRow(
    profile: KernelProfile,
    selected: Boolean,
    isAr: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) profile.nameAr else profile.nameEn,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (selected) {
                    StatusPill(t("نشط", "Active"), ObsidianPalette.Emerald)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isAr) profile.descriptionAr else profile.descriptionEn,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

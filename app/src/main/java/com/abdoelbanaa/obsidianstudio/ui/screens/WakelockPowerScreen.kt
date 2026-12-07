package com.abdoelbanaa.obsidianstudio.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdoelbanaa.obsidianstudio.core.ai.AiSubsystem
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.kernel.WakelockCatalog
import com.abdoelbanaa.obsidianstudio.core.model.*
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.*
import com.abdoelbanaa.obsidianstudio.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class WakelockSubTab(val titleAr: String, val titleEn: String) {
    MONITOR("المراقبة والحجب", "Monitor"),
    PRESETS("البروفايلات", "Presets"),
    KERNEL_POWER("طاقة الكيرنل", "Power"),
    ANDROID_APPS("أندرويد والتطبيقات", "Android")
}

private enum class WakelockFilterMode(val titleAr: String, val titleEn: String) {
    ALL("الكل", "All"),
    ACTIVE("نشط الآن", "Active"),
    BLOCKED("محجوب", "Blocked"),
    WIFI("Wi-Fi", "Wi-Fi"),
    CELLULAR("خلوي/IPA", "IPA/Cell"),
    BLUETOOTH("بلوتوث", "BT"),
    TIMERS("مؤقتات", "Timers"),
    POWER("شحن/طاقة", "Power"),
    SENSORS("مستشعرات", "Sensors"),
    USERSPACE("Userspace", "Userspace"),
    SYSTEM("النظام", "System")
}

private enum class WakelockSortMode(val titleAr: String, val titleEn: String) {
    PREVENT_SUSPEND("منع السكون", "Prevent Sleep"),
    TOTAL_TIME("المدة الكلية", "Total Time"),
    WAKEUPS("الإيقاظ", "Wakeups"),
    BLOCKED_HITS("الحجب", "Blocked"),
    NAME("أبجدي", "Name")
}

private enum class AppListFilter(val titleAr: String, val titleEn: String) {
    RESTRICTED("المقيّدة", "Restricted"),
    USER("المستخدم", "User"),
    SYSTEM("النظام", "System"),
    ALL("الكل", "All")
}

@Composable
fun WakelockPowerScreen(
    vm: ObsidianViewModel,
    onOpenBattery: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {}
) {
    val snap by vm.snapshot.collectAsState()
    val wl by vm.wakelockState.collectAsState()
    val cfg by vm.wakelockConfig.collectAsState()
    val aiLive by vm.aiLiveState.collectAsState()
    val aiCfg by vm.aiConfig.collectAsState()
    val customPresets by vm.customWakelockPresets.collectAsState()
    val baseline by vm.wakelockBaseline.collectAsState()
    val androidPower by vm.androidPowerState.collectAsState()
    val appEntries by vm.appPowerEntries.collectAsState()
    val busy by vm.wakelockBusy.collectAsState()
    val isAr = LocalIsArabic.current
    val context = LocalContext.current

    var subTab by remember { mutableStateOf(WakelockSubTab.MONITOR) }
    var autoRefreshLive by remember { mutableStateOf(false) }

    // Monitor tab state
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(WakelockFilterMode.ALL) }
    var sortMode by remember { mutableStateOf(WakelockSortMode.PREVENT_SUSPEND) }
    var hideZeroEntries by remember { mutableStateOf(true) }
    var expandedName by remember { mutableStateOf<String?>(null) }

    // Dialogs
    var showAddRuleDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showJsonDialog by remember { mutableStateOf(false) }
    var confirmDisableSafetyDialog by remember { mutableStateOf(false) }
    var confirmCautionBlockTarget by remember { mutableStateOf<Pair<String, WakelockRisk>?>(null) }
    var showDozeWhitelistDialog by remember { mutableStateOf(false) }
    var showDozeConstantsDialog by remember { mutableStateOf(false) }

    // Android Apps filter state
    var appQuery by remember { mutableStateOf("") }
    var appFilter by remember { mutableStateOf(AppListFilter.USER) }
    var expandedAppPkg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vm.refreshWakelockStudio()
    }

    LaunchedEffect(subTab) {
        if (subTab == WakelockSubTab.ANDROID_APPS) {
            if (!androidPower.loaded) vm.refreshAndroidPowerAndDoze()
            if (appEntries.isEmpty()) vm.loadAppPowerEntries()
        }
    }

    // Optional live refresh ONLY when user toggles it AND Monitor tab is on-screen (zero background drain)
    LaunchedEffect(autoRefreshLive, subTab) {
        if (autoRefreshLive && subTab == WakelockSubTab.MONITOR) {
            while (true) {
                delay(4000L)
                vm.refreshWakelockStudio()
            }
        }
    }

    val effectiveEntries = remember(wl.entries, baseline) {
        KernelParsers.computeWakelockDeltas(wl.entries, baseline)
    }

    val activeNowCount = remember(wl.entries) { wl.entries.count { it.isActiveNow } }
    val blockedActiveCount = remember(wl.entries) { wl.entries.count { it.blocked } }
    val allRules = remember(wl.defaultRules, wl.customRules) { (wl.defaultRules + wl.customRules).distinct() }
    val activeWifiDelayRules = remember(allRules, wl.blockerEnabled) {
        if (!wl.blockerEnabled) emptyList()
        else allRules.filter { WakelockCatalog.isWifiDataPathLock(it) }
    }

    val kernelSynced = remember(wl, cfg) {
        if (!cfg.hasCustomSaved || !wl.loaded || wl.backend == WakelockBlockerBackend.NONE) true
        else {
            val expected = KernelParsers.parseSemicolonRuleList(
                KernelParsers.formatSemicolonRuleList(cfg.blockedWakelocks, strictSafety = cfg.strictSafety)
            ).toSet()
            if (wl.backend == WakelockBlockerBackend.OBSIDIAN_V2) {
                wl.blockerEnabled == cfg.blockerEnabled &&
                    wl.strictSafety == cfg.strictSafety &&
                    wl.customRules.toSet() == expected
            } else {
                wl.customRules.toSet() == if (cfg.blockerEnabled) expected else emptySet()
            }
        }
    }

    val filteredEntries = remember(effectiveEntries, query, filterMode, sortMode, hideZeroEntries) {
        val q = query.trim().lowercase()
        val list = effectiveEntries.filter { e ->
            val meta = WakelockCatalog.describe(e.name, e.isUserspace)
            val passFilter = when (filterMode) {
                WakelockFilterMode.ALL -> true
                WakelockFilterMode.ACTIVE -> e.isActiveNow
                WakelockFilterMode.BLOCKED -> e.blocked || e.blockedCount > 0L
                WakelockFilterMode.WIFI -> meta.category == WakelockCategory.WIFI
                WakelockFilterMode.CELLULAR -> meta.category == WakelockCategory.CELLULAR_IPA
                WakelockFilterMode.BLUETOOTH -> meta.category == WakelockCategory.BLUETOOTH
                WakelockFilterMode.TIMERS -> meta.category == WakelockCategory.TIMERS
                WakelockFilterMode.POWER -> meta.category == WakelockCategory.POWER_CHARGING
                WakelockFilterMode.SENSORS -> meta.category == WakelockCategory.SENSORS
                WakelockFilterMode.USERSPACE -> e.isUserspace || meta.category == WakelockCategory.USERSPACE
                WakelockFilterMode.SYSTEM -> meta.category == WakelockCategory.SYSTEM
            }
            if (!passFilter) return@filter false
            if (hideZeroEntries && filterMode == WakelockFilterMode.ALL && q.isEmpty()) {
                if (e.totalTimeMs == 0L && e.preventSuspendTimeMs == 0L && !e.isActiveNow && !e.blocked && e.blockedCount == 0L && e.activeCount == 0L) {
                    return@filter false
                }
            }
            if (q.isEmpty()) true
            else e.name.lowercase().contains(q) ||
                meta.descAr.lowercase().contains(q) ||
                meta.descEn.lowercase().contains(q)
        }
        when (sortMode) {
            WakelockSortMode.PREVENT_SUSPEND -> list.sortedWith(
                compareByDescending<WakelockEntry> { it.isActiveNow }
                    .thenByDescending { it.preventSuspendTimeMs }
                    .thenByDescending { it.totalTimeMs }
            )
            WakelockSortMode.TOTAL_TIME -> list.sortedWith(
                compareByDescending<WakelockEntry> { it.totalTimeMs }
                    .thenByDescending { it.activeCount }
            )
            WakelockSortMode.WAKEUPS -> list.sortedWith(
                compareByDescending<WakelockEntry> { it.wakeupCount }
                    .thenByDescending { it.activeCount }
            )
            WakelockSortMode.BLOCKED_HITS -> list.sortedWith(
                compareByDescending<WakelockEntry> { it.blockedCount }
                    .thenByDescending { it.blocked }
                    .thenByDescending { it.preventSuspendTimeMs }
            )
            WakelockSortMode.NAME -> list.sortedBy { it.name.lowercase() }
        }
    }

    val maxBarRefMs = remember(filteredEntries, sortMode) {
        val peak = when (sortMode) {
            WakelockSortMode.PREVENT_SUSPEND -> filteredEntries.maxOfOrNull { maxOf(it.preventSuspendTimeMs, it.totalTimeMs) } ?: 1L
            else -> filteredEntries.maxOfOrNull { it.totalTimeMs } ?: 1L
        }
        peak.coerceAtLeast(1000L)
    }

    val filteredApps = remember(appEntries, appQuery, appFilter) {
        val q = appQuery.trim().lowercase()
        appEntries.filter { a ->
            val passFilter = when (appFilter) {
                AppListFilter.RESTRICTED -> a.isRestricted
                AppListFilter.USER -> !a.isSystem
                AppListFilter.SYSTEM -> a.isSystem
                AppListFilter.ALL -> true
            }
            if (!passFilter) return@filter false
            if (q.isEmpty()) true
            else a.appLabel.lowercase().contains(q) || a.packageName.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. HERO DEEP-SLEEP & WAKELOCK MISSION CONTROL BANNER
        item {
            val aiManagingWl = aiLive.activeSession?.controlledSubsystems?.let {
                AiSubsystem.WAKELOCK_POWER.key in it || AiSubsystem.GPU_IDLER.key in it
            } == true
            if (aiCfg.enabled && (aiManagingWl || aiCfg.lowBatteryWakelockBoost || aiCfg.nightWakelockBoost)) {
                val aiCol = if (aiManagingWl) ObsidianPalette.Emerald else ObsidianPalette.Amethyst
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onOpenAiSettings() },
                    shape = RoundedCornerShape(20.dp),
                    color = aiCol.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, aiCol.copy(alpha = 0.38f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(ObsidianIcons.AiBrain, contentDescription = null, tint = aiCol, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (aiManagingWl) {
                                    t("Obsidian AI يدير الطاقة مؤقتاً (حارس الانجراف متوقف بسلام)", "Obsidian AI Coordinating Power (Drift Guard Paused)")
                                } else {
                                    t("مترابط مع Obsidian AI v2.0 (strict_safety=1)", "Linked with Obsidian AI v2.0 (strict_safety=1)")
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = aiCol
                            )
                            Text(
                                text = t(
                                    "توفير البطارية: ${if (aiCfg.lowBatteryWakelockBoost) "ON" else "OFF"} · حماية ليلية: ${if (aiCfg.nightWakelockBoost) "ON" else "OFF"}",
                                    "Low-Bat Boost: ${if (aiCfg.lowBatteryWakelockBoost) "ON" else "OFF"} · Night Saver: ${if (aiCfg.nightWakelockBoost) "ON" else "OFF"}"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onOpenAiSettings) {
                            Text(t("إعدادات AI", "AI Sync"))
                        }
                    }
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, ObsidianPalette.Cyan.copy(alpha = 0.35f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    ObsidianPalette.AmethystDeep.copy(alpha = 0.28f),
                                    MaterialTheme.colorScheme.surfaceContainer,
                                    ObsidianPalette.Cyan.copy(alpha = 0.14f)
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(ObsidianPalette.Cyan.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    ObsidianIcons.Wakelock,
                                    contentDescription = null,
                                    tint = ObsidianPalette.Cyan,
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = t("استوديو Wakelock والطاقة", "Wakelock & Power Studio"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isAr) wl.backend.labelAr else wl.backend.labelEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when (wl.backend) {
                                        WakelockBlockerBackend.OBSIDIAN_V2 -> ObsidianPalette.Emerald
                                        WakelockBlockerBackend.BOEFFLA_CLASSIC -> ObsidianPalette.Cyan
                                        WakelockBlockerBackend.NONE -> ObsidianPalette.Amber
                                    }
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    vm.refreshWakelockStudio()
                                    if (subTab == WakelockSubTab.ANDROID_APPS) {
                                        vm.refreshAndroidPowerAndDoze()
                                        vm.loadAppPowerEntries()
                                    }
                                },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (busy) "…" else t("تحديث", "Refresh"),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        // Status pills
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                wl.backend == WakelockBlockerBackend.NONE ->
                                    StatusPill(t("وضع المراقبة + النظام", "Monitor + Android Mode"), ObsidianPalette.Amber)
                                wl.blockerEnabled ->
                                    StatusPill(t("الحجب نشط · ${wl.activeRulesCount} قاعدة", "Blocker ON · ${wl.activeRulesCount} rules"), ObsidianPalette.Emerald)
                                else ->
                                    StatusPill(t("الحجب متوقف", "Blocker Paused"), MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (wl.strictSafety) {
                                StatusPill(t("حماية حرجة ✓", "Strict Safety ✓"), ObsidianPalette.Cyan)
                            } else {
                                StatusPill(t("وضع خبير!", "Safety OFF!"), ObsidianPalette.Coral)
                            }
                            if (activeWifiDelayRules.isEmpty() && cfg.dozePresetId == "stock") {
                                Box(modifier = Modifier.clickable { vm.fixWifiAndWhatsappNow() }) {
                                    StatusPill(t("Wi-Fi/واتساب فوري ✓", "Instant Wi-Fi ✓"), ObsidianPalette.Emerald)
                                }
                            } else {
                                StatusPill(
                                    t("تنبيه: ${activeWifiDelayRules.size} قفل شبكة!", "Warning: ${activeWifiDelayRules.size} net lock(s)"),
                                    ObsidianPalette.Amber
                                )
                            }
                            if (cfg.hasCustomSaved) {
                                StatusPill(
                                    text = if (kernelSynced) t("متزامن ✓", "Synced ✓") else t("انجراف — اضغط تطبيق", "Drifted"),
                                    color = if (kernelSynced) ObsidianPalette.Emerald else ObsidianPalette.Amber
                                )
                            }
                            if (cfg.hasCustomSaved && cfg.applyOnBoot) {
                                StatusPill(t("عند الإقلاع", "Boot ON"), ObsidianPalette.Amethyst)
                            }
                            if (snap.chargingTruth.supported && snap.chargingTruth.usbPresent) {
                                StatusPill(
                                    text = t("شحن FastCharge محمي", "FastCharge Protected"),
                                    color = ObsidianPalette.Amber
                                )
                            }
                        }

                        // Hero KPIs
                        val awakeMs = (snap.uptimeMs - snap.deepSleepMs).coerceAtLeast(0L)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniKpiBox(
                                label = t("سبات عميق", "Deep Sleep"),
                                value = "${"%.1f".format(Locale.US, snap.deepSleepPct)}%",
                                subValue = fmtDurationMs(snap.deepSleepMs, isAr),
                                accent = if (snap.deepSleepPct >= 50f) ObsidianPalette.Emerald else ObsidianPalette.Amber,
                                modifier = Modifier.weight(1f)
                            )
                            MiniKpiBox(
                                label = t("مستيقظ", "Awake"),
                                value = fmtDurationMs(awakeMs, isAr),
                                subValue = "$activeNowCount ${t("نشط الآن", "active")}",
                                accent = if (activeNowCount > 8) ObsidianPalette.Coral else ObsidianPalette.Cyan,
                                modifier = Modifier.weight(1f)
                            )
                            val dispBlocked = if (baseline != null && wl.totalBlockedEvents >= baseline!!.totalBlockedEvents) {
                                wl.totalBlockedEvents - baseline!!.totalBlockedEvents
                            } else wl.totalBlockedEvents
                            MiniKpiBox(
                                label = if (baseline != null) t("محجوب (Δ)", "Blocked (Δ)") else t("إجمالي المحجوب", "Blocked"),
                                value = fmtCompactCount(dispBlocked),
                                subValue = "$blockedActiveCount/${wl.entries.size} ${t("مصدر", "src")}",
                                accent = ObsidianPalette.Amethyst,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            // Instant Wi-Fi & WhatsApp Network Protection Card (auto-surfaces if any data-path lock or aggressive Doze is active)
            if (activeWifiDelayRules.isNotEmpty() || cfg.dozePresetId != "stock") {
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianPalette.Amber.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, ObsidianPalette.Amber.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = t(
                                "تنبيه شبكة Wi-Fi وواتساب: توجد قواعد قد تؤخر استئناف الإنترنت!",
                                "Wi-Fi & WhatsApp Notice: Active rules may delay internet resume!"
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ObsidianPalette.Amber
                        )
                        Text(
                            text = if (activeWifiDelayRules.isNotEmpty()) {
                                t(
                                    "الأقفال المؤثرة على الشبكة: ${activeWifiDelayRules.joinToString(", ")}. اضغط للإصلاح الفوري مع إبقاء الحجب الآمن للبطارية واستثناء واتساب وتيليجرام.",
                                    "Network-path locks blocked: ${activeWifiDelayRules.joinToString(", ")}. Tap to unblock them while keeping safe battery blockers & whitelisting WhatsApp/Telegram."
                                )
                            } else {
                                t(
                                    "إعدادات Doze المشددة (${cfg.dozePresetId}) قد تقطع إنترنت واتساب عند الخروج منه. اضغط لاستعادة Doze المتوازن واستثناء تطبيقات المراسلة.",
                                    "Custom aggressive Doze (${cfg.dozePresetId}) may delay WhatsApp background internet. Tap to restore Stock Doze & whitelist messaging apps."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { vm.fixWifiAndWhatsappNow() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(t("إصلاح Wi-Fi والواتساب الآن (بضغطة واحدة)", "Fix Wi-Fi & WhatsApp Now (1-Tap)"))
                        }
                    }
                }
            }
        }

        // 2. 4-SEGMENT SUB-TAB BAR
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (tab in WakelockSubTab.entries) {
                        val selected = subTab == tab
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { subTab = tab },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isAr) tab.titleAr else tab.titleEn,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // =====================================================================
        // SUB-TAB 1: MONITOR & BLOCKER
        // =====================================================================
        if (subTab == WakelockSubTab.MONITOR) {
            // Wakeup reason & last suspend card
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("سبب آخر استيقاظ ومدة السكون", "Last Wakeup Reason & Sleep"),
                        subtitle = if (wl.wakeupReason.supported) {
                            "/sys/kernel/wakeup_reasons"
                        } else {
                            t("فعّل الكيرنل المحدّث (CONFIG_OBSIDIAN_WAKEUP_REASON) لعرض IRQ الاستيقاظ", "Flash updated Obsidian kernel to expose wakeup IRQ reasons")
                        },
                        icon = ObsidianIcons.Bolt,
                        accent = ObsidianPalette.Cyan,
                        trailing = {
                            if (wl.wakeupReason.supported && wl.wakeupReason.lastSleepDurationSec > 0.0) {
                                StatusPill(
                                    fmtSecShort(wl.wakeupReason.lastSleepDurationSec),
                                    ObsidianPalette.Emerald
                                )
                            }
                        }
                    )
                    if (wl.wakeupReason.supported) {
                        Spacer(Modifier.height(6.dp))
                        val reasonTxt = wl.wakeupReason.lastResumeReason.ifBlank {
                            t("لا يوجد سجل استيقاظ بعد — أغلق الشاشة لبضع ثوانٍ ثم اضغط تحديث.", "No suspend cycle logged yet — lock screen briefly, then refresh.")
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = reasonTxt,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (reasonTxt.startsWith("Abort", ignoreCase = true)) ObsidianPalette.Coral
                                    else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = t(
                                        "مدة آخر نوم: ${fmtSecShort(wl.wakeupReason.lastSleepDurationSec)} · زمن التعليق/الاستئناف: ${"%.3f".format(Locale.US, wl.wakeupReason.suspendOverheadSec)}s",
                                        "Last sleep: ${fmtSecShort(wl.wakeupReason.lastSleepDurationSec)} · Suspend overhead: ${"%.3f".format(Locale.US, wl.wakeupReason.suspendOverheadSec)}s"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Persisted Overnight Baseline Delta Card
            item {
                val base = baseline
                ObsidianCard(
                    borderColor = if (base != null) ObsidianPalette.Amethyst.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                ) {
                    SectionHeader(
                        title = t("اختبار السكون المرجعي (Baseline Delta)", "Sleep Test Baseline (Delta Mode)"),
                        subtitle = if (base != null) {
                            val ts = SimpleDateFormat("HH:mm · dd/MM", Locale.US).format(Date(base.capturedAtMs))
                            t("محفوظ بشكل دائم منذ $ts (يبقى حتى لو أُغلق التطبيق ليلاً!)", "Persisted since $ts (survives app eviction overnight!)")
                        } else {
                            t("احفظ نقطة مرجعية قبل قفل الشاشة لمعرفة الفروق Δ الدقيقة أثناء النوم", "Capture a reference point before locking screen to measure exact Δ wakeups")
                        },
                        icon = ObsidianIcons.Report,
                        accent = ObsidianPalette.Amethyst,
                        trailing = {
                            if (base != null) StatusPill("Δ ON", ObsidianPalette.Amethyst)
                        }
                    )
                    if (base != null) {
                        Spacer(Modifier.height(8.dp))
                        val nowElapsed = SystemClock.elapsedRealtime().coerceAtLeast(1L)
                        val nowSleep = (nowElapsed - SystemClock.uptimeMillis().coerceIn(0L, nowElapsed)).coerceAtLeast(0L)
                        val dElapsed = if (nowElapsed >= base.uptimeMs) nowElapsed - base.uptimeMs else nowElapsed
                        val dSleep = if (nowSleep >= base.deepSleepMs) nowSleep - base.deepSleepMs else nowSleep
                        val dSleepPct = if (dElapsed > 0L) (dSleep.toFloat() / dElapsed.toFloat() * 100f).coerceIn(0f, 100f) else 0f
                        val dBat = snap.batteryPct - base.batteryPct
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniKpiBox(
                                label = t("مدة الاختبار", "Elapsed"),
                                value = fmtMsPrecise(dElapsed),
                                accent = ObsidianPalette.Cyan,
                                modifier = Modifier.weight(1f)
                            )
                            MiniKpiBox(
                                label = t("سبات الاختبار", "Δ Sleep"),
                                value = "${"%.0f".format(Locale.US, dSleepPct)}%",
                                subValue = fmtMsPrecise(dSleep),
                                accent = if (dSleepPct >= 75f) ObsidianPalette.Emerald else ObsidianPalette.Amber,
                                modifier = Modifier.weight(1f)
                            )
                            MiniKpiBox(
                                label = t("فرق البطارية", "Δ Battery"),
                                value = "${if (dBat > 0) "+" else ""}$dBat%",
                                subValue = "${base.batteryPct}% → ${snap.batteryPct}%",
                                accent = if (dBat >= -2) ObsidianPalette.Emerald else ObsidianPalette.Coral,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (base.capturedWhileCharging || snap.chargingTruth.usbPresent) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = t(
                                    "تنبيه: الشاحن كان متصلاً — للحصول على قياس سكون دقيق افصل الشاحن وابدأ نقطة جديدة.",
                                    "Note: Charger detected — unplug USB and re-capture baseline for a pure standby measurement."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianPalette.Amber
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.captureWakelockBaseline() },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (base == null) t("بدء اختبار سكون (Δ)", "Capture Baseline") else t("تصفير المرجع", "Reset Baseline"))
                        }
                        if (base != null) {
                            FilledTonalButton(onClick = { vm.clearWakelockBaseline() }) {
                                Text(t("إجمالي الإقلاع", "Since Boot"))
                            }
                        }
                    }
                }
            }

            // Master Blocker Control Bar
            item {
                ObsidianCard(
                    borderColor = if (wl.backend != WakelockBlockerBackend.NONE && wl.blockerEnabled)
                        ObsidianPalette.Emerald.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                ) {
                    SectionHeader(
                        title = t("محرك حجب Wakelocks في الكيرنل", "Kernel Wakelock Blocker Engine"),
                        subtitle = if (wl.blockerVersion.isNotBlank()) "v${wl.blockerVersion} · RCU O(1) fast-path"
                        else KernelPaths.BOEFFLA_WL_DIR,
                        icon = ObsidianIcons.Shield,
                        accent = ObsidianPalette.Emerald
                    )
                    if (wl.backend == WakelockBlockerBackend.NONE) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = t(
                                "لم يتم اكتشاف /sys/class/misc/boeffla_wakelock_blocker — فلّش حزمة Obsidian-WakelockPro الجديدة لتفعيل الحجب العتادي (المراقبة وطاقة الكيرنل وDoze وAppOps تعمل بالكامل الآن).",
                                "Kernel blocker node not present — flash the updated Obsidian-WakelockPro kernel zip for hardware-level blocking (monitoring, power controls, Doze & AppOps work now)."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.Amber
                        )
                    }
                    ToggleSettingRow(
                        title = t("تفعيل محرك الحجب الشامل", "Enable Master Wakelock Blocker"),
                        subtitle = t("تعطيله يوقف جميع القواعد فوراً دون مسح قائمتك المحفوظة", "Pauses all rules instantly without clearing your saved blocklist"),
                        checked = wl.blockerEnabled,
                        onCheckedChange = { vm.setWakelockBlockerEnabled(it) }
                    )
                    ToggleSettingRow(
                        title = t("حماية المصادر الحرجة (strict_safety)", "Critical Safety Guard (strict_safety)"),
                        subtitle = t(
                            "يمنع حجب الشاشة، أزرار الطاقة، alarmtimer، وكامل منظومة الشحن FastChargePro (qcom-step-chg, smb5, smb1398, qg, usbpd)",
                            "Protects display, power keys, alarmtimer, and all FastChargePro / JEITA / USB-PD wakeup sources"
                        ),
                        checked = wl.strictSafety,
                        onCheckedChange = { wantEnable ->
                            if (!wantEnable) confirmDisableSafetyDialog = true
                            else vm.setWakelockStrictSafety(true)
                        }
                    )
                    ToggleSettingRow(
                        title = t("تحديث حي تلقائي (كل 4 ثوانٍ داخل الشاشة فقط)", "Live Auto-Refresh (4s while visible)"),
                        subtitle = t("يتوقف تلقائياً عند مغادرة التبويب أو إغلاق الشاشة — صفر استهلاك خلفية", "Stops immediately when leaving tab or turning screen off — zero drain"),
                        checked = autoRefreshLive,
                        onCheckedChange = { autoRefreshLive = it }
                    )
                    if (wl.backend == WakelockBlockerBackend.OBSIDIAN_V2) {
                        ToggleSettingRow(
                            title = t("تسجيل الحجب في dmesg (debug)", "Ratelimited dmesg Debug Logging"),
                            subtitle = "boeffla_wakelock_blocker/debug",
                            checked = wl.debugLogging,
                            onCheckedChange = { vm.setWakelockDebugLogging(it) }
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showAddRuleDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text(t("+ قاعدة / Wildcard", "+ Add Rule"), style = MaterialTheme.typography.labelMedium) }

                        if (wl.backend == WakelockBlockerBackend.OBSIDIAN_V2) {
                            AssistChip(
                                onClick = { vm.forceRelaxWakelock("*blocked*") },
                                label = { Text(t("تحرير المحجوب النشط", "Force Relax Blocked")) }
                            )
                            AssistChip(
                                onClick = { vm.resetWakelockBlockedStats() },
                                label = { Text(t("تصفير العدادات", "Reset Counters")) }
                            )
                        }
                        if (!kernelSynced && cfg.hasCustomSaved) {
                            Button(
                                onClick = { vm.saveAndApplyWakelockNow() },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) { Text(t("مزامنة الآن", "Sync Now"), style = MaterialTheme.typography.labelMedium) }
                        }
                    }

                    // Active rules chip preview (with tap-to-remove)
                    if (allRules.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = t("القواعد المحجوبة حالياً (${allRules.size}) — اضغط للإزالة:", "Active Rules (${allRules.size}) — tap to remove:"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (rule in allRules) {
                                InputChip(
                                    selected = true,
                                    onClick = { vm.removeWakelockRule(rule) },
                                    label = { Text("$rule ×", fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                                )
                            }
                        }
                    }
                    if (wl.rejectedCriticalCount > 0) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = t(
                                "تم رفض ${wl.rejectedCriticalCount} قاعدة حرجة تلقائياً بواسطة strict_safety.",
                                "${wl.rejectedCriticalCount} critical rule(s) auto-rejected by strict_safety."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianPalette.Cyan
                        )
                    }
                }
            }

            // Active Userspace /sys/power/wake_lock inspector
            if (wl.activeUserspaceLocks.isNotEmpty()) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("أقفال Userspace النشطة (/sys/power/wake_lock)", "Active Userspace Locks"),
                            subtitle = t("اضغط على أي قفل عالق لتحريره عبر wake_unlock", "Tap a stuck lock to release via /sys/power/wake_unlock"),
                            icon = ObsidianIcons.Terminal,
                            accent = ObsidianPalette.Amber
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (lockName in wl.activeUserspaceLocks) {
                                AssistChip(
                                    onClick = { vm.unlockUserspaceWakelock(lockName) },
                                    label = { Text("$lockName · ${t("تحرير", "Unlock")}", fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // Search, Category Filter & Sort bar
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        placeholder = {
                            Text(t("ابحث باسم Wakelock أو وصفه (wlan, ipa, timerfd...)", "Search wakelock name or description (wlan, ipa, timerfd...)"))
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (fm in WakelockFilterMode.entries) {
                            FilterChip(
                                selected = filterMode == fm,
                                onClick = { filterMode = fm },
                                label = { Text(if (isAr) fm.titleAr else fm.titleEn, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            t("الترتيب:", "Sort:"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        for (sm in WakelockSortMode.entries) {
                            FilterChip(
                                selected = sortMode == sm,
                                onClick = { sortMode = sm },
                                label = { Text(if (isAr) sm.titleAr else sm.titleEn, fontSize = 11.sp) }
                            )
                        }
                        FilterChip(
                            selected = !hideZeroEntries,
                            onClick = { hideZeroEntries = !hideZeroEntries },
                            label = { Text(t("إظهار الصفرية", "Show 0ms"), fontSize = 11.sp) }
                        )
                    }
                    Text(
                        text = t(
                            "عرض ${filteredEntries.size} من ${wl.entries.size} مصدر · المصدر: ${wl.dataSource.ifBlank { "—" }}",
                            "Showing ${filteredEntries.size} of ${wl.entries.size} sources · via ${wl.dataSource.ifBlank { "—" }}"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (filteredEntries.isEmpty()) {
                item {
                    ObsidianCard {
                        Text(
                            text = if (!snap.rootGranted)
                                t("صلاحية الروت (UID=0) مطلوبة لقراءة مصادر الاستيقاظ والتحكم بها.", "Root (UID=0) required to inspect and control wakeup sources.")
                            else
                                t("لا توجد مصادر مطابقة للفلتر أو البحث الحالي.", "No wakeup sources match the current filter/search."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                itemsIndexed(filteredEntries, key = { idx, entry -> "wl_${idx}_${entry.name}" }) { _, entry ->
                    WakelockSourceRowCard(
                        entry = entry,
                        maxBarRefMs = maxBarRefMs,
                        strictSafety = wl.strictSafety,
                        canForceRelax = wl.backend == WakelockBlockerBackend.OBSIDIAN_V2,
                        expanded = expandedName == entry.name,
                        isAr = isAr,
                        isDelta = baseline != null,
                        onToggleExpand = { expandedName = if (expandedName == entry.name) null else entry.name },
                        onToggleBlock = { wantBlock, risk ->
                            if (wantBlock && !wl.strictSafety && (risk == WakelockRisk.CRITICAL || risk == WakelockRisk.CAUTION)) {
                                confirmCautionBlockTarget = entry.name to risk
                            } else if (wantBlock && risk == WakelockRisk.CAUTION) {
                                confirmCautionBlockTarget = entry.name to risk
                            } else {
                                vm.toggleWakelockBlocked(entry.name, wantBlock)
                            }
                        },
                        onForceRelax = { vm.forceRelaxWakelock(entry.name) },
                        onUnlockUserspace = { vm.unlockUserspaceWakelock(entry.name) }
                    )
                }
            }
        }

        // =====================================================================
        // SUB-TAB 2: PRESETS & PERSISTENCE
        // =====================================================================
        if (subTab == WakelockSubTab.PRESETS) {
            item {
                ObsidianCard(borderColor = ObsidianPalette.Amethyst.copy(alpha = 0.45f)) {
                    SectionHeader(
                        title = t("الحفظ الدائم والاستعادة التلقائية", "Persistence, Boot Restore & Backup"),
                        subtitle = t("يعمل بتوافق كامل بعد FastChargePro عند إعادة التشغيل", "Restores safely right after FastChargePro on every reboot"),
                        icon = ObsidianIcons.Shield,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))
                    ToggleSettingRow(
                        title = t("تطبيق تلقائي عند إعادة التشغيل", "Apply Wakelock & Power on Boot"),
                        subtitle = t("يعيد تطبيق قائمة الحجب وطاقة الكيرنل وDoze وقواعد AppOps المحفوظة تلقائياً", "Independently restores blocklist, kernel power knobs, Doze & saved AppOps rules"),
                        checked = cfg.applyOnBoot,
                        onCheckedChange = { vm.updateWakelockPersistenceFlags(applyOnBoot = it) }
                    )
                    ToggleSettingRow(
                        title = t("حارس الانجراف أثناء تشغيل الشاشة (Drift Guard)", "Screen-On Drift Auto-Restore"),
                        subtitle = t("يفحص التطابق كل 60 ثانية والشاشة مفتوحة فقط — صفر استيقاظ في السكون", "Checks sync every 60s only while screen is ON — zero standby wakeups"),
                        checked = cfg.autoReapplyOnDrift,
                        onCheckedChange = { vm.updateWakelockPersistenceFlags(autoReapplyOnDrift = it) }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.saveAndApplyWakelockNow() },
                            enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(t("حفظ وتطبيق الآن", "Save & Apply"))
                        }
                        FilledTonalButton(onClick = { showSavePresetDialog = true }) {
                            Text(t("+ بروفايل", "+ Preset"))
                        }
                        FilledTonalButton(onClick = { showJsonDialog = true }) {
                            Text("JSON")
                        }
                    }
                }
            }

            item {
                Text(
                    text = t("البروفايلات الاحترافية المدمجة (آمنة 100% لـ FastChargePro)", "Built-In SM6250 Presets (100% FastChargePro-Safe)"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            itemsIndexed(WakelockPowerPreset.BUILT_IN, key = { idx, preset -> "wl_bi_${idx}_${preset.id}" }) { _, preset ->
                WakelockPresetCard(
                    preset = preset,
                    selected = cfg.activePresetId == preset.id,
                    busy = busy,
                    isAr = isAr,
                    onApply = { vm.applyWakelockPreset(preset) },
                    onDelete = null
                )
            }

            if (customPresets.isNotEmpty()) {
                item {
                    Text(
                        text = t("بروفايلاتك المحفوظة (${customPresets.size})", "Your Custom Presets (${customPresets.size})"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                itemsIndexed(customPresets, key = { idx, preset -> "wl_cu_${idx}_${preset.id}" }) { _, preset ->
                    WakelockPresetCard(
                        preset = preset,
                        selected = cfg.activePresetId == preset.id,
                        busy = busy,
                        isAr = isAr,
                        onApply = { vm.applyWakelockPreset(preset) },
                        onDelete = { vm.deleteCustomWakelockPreset(preset.id) }
                    )
                }
            }
        }

        // =====================================================================
        // SUB-TAB 3: KERNEL POWER & DEEP SLEEP CONTROLS
        // =====================================================================
        if (subTab == WakelockSubTab.KERNEL_POWER) {
            val pc = wl.powerControls

            // FastChargePro Read-Only Synergy Strip (no duplicate conflicting toggles!)
            if (snap.chargingTruth.supported) {
                item {
                    val ct = snap.chargingTruth
                    val modeLabel = when (ct.mode) {
                        2 -> t("شحن Turbo", "Max Turbo")
                        1 -> t("شحن سريع", "Fast Charge")
                        else -> t("افتراضي", "Stock")
                    }
                    ObsidianCard(borderColor = ObsidianPalette.Amber.copy(alpha = 0.4f)) {
                        SectionHeader(
                            title = "Obsidian FastChargePro · $modeLabel",
                            subtitle = t(
                                "الحماية: ${ct.guardState} · المرحلة: ${ct.stage} · كافة Wakelocks الشحن محمية بـ strict_safety",
                                "Guard: ${ct.guardState} · Stage: ${ct.stage} · All charging wakelocks protected by strict_safety"
                            ),
                            icon = ObsidianIcons.Battery,
                            accent = ObsidianPalette.Amber,
                            trailing = {
                                TextButton(onClick = onOpenBattery) {
                                    Text(t("إدارة الشحن", "Charging"))
                                }
                            }
                        )
                    }
                }
            }

            // QTI LPM C3/C4/D4 & CPUIdle Residency
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("السكون العميق للمعالج (QTI LPM C3/C4/D4)", "CPU Deep Idle (QTI LPM C3/C4/D4)"),
                        subtitle = "/sys/module/lpm_levels/parameters/sleep_disabled",
                        icon = ObsidianIcons.Leaf,
                        accent = ObsidianPalette.Emerald,
                        trailing = {
                            if (pc.lpmSupported) {
                                StatusPill(
                                    text = if (pc.lpmDeepSleepEnabled) t("نشط", "ON") else "OFF!",
                                    color = if (pc.lpmDeepSleepEnabled) ObsidianPalette.Emerald else ObsidianPalette.Coral
                                )
                            }
                        }
                    )
                    if (pc.lpmSupported) {
                        ToggleSettingRow(
                            title = t("تفعيل LPM Deep Sleep (C3 pc / C4 rail-pc / D4)", "Enable QTI LPM Deep Sleep"),
                            subtitle = t("ضروري للغاية لخفض استنزاف السكون إلى <0.4%/ساعة على SM6250", "Essential for sub-0.4%/hr standby drain on SM6250"),
                            checked = pc.lpmDeepSleepEnabled,
                            onCheckedChange = { en ->
                                vm.updateKernelPowerBool(
                                    path = KernelPaths.LPM_SLEEP_DISABLED,
                                    enabled = !en, // sleep_disabled: N=enabled, Y=disabled
                                    kernelFormatYN = true,
                                    label = "LPM sleep_disabled"
                                ) { it.copy(lpmDeepSleepEnabled = en) }
                            }
                        )
                    }
                    if (pc.cpuidleStates.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        val totalUs = pc.cpuidleStates.sumOf { it.timeUs }.coerceAtLeast(1L)
                        Text(
                            t("توزيع إقامة حالات خمول CPU0 (Residency):", "CPU0 Idle C-State Residency:"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (st in pc.cpuidleStates) {
                                val pct = (st.timeUs.toFloat() / totalUs.toFloat() * 100f).coerceIn(0f, 100f)
                                val avgUs = if (st.usageCount > 0L) st.timeUs / st.usageCount else 0L
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            text = "${st.name.uppercase()} · ${st.desc}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${"%.1f".format(Locale.US, pct)}% · ${fmtMsPrecise(st.timeUs / 1000L)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ObsidianPalette.Cyan
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { pct / 100f },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                                        color = if (st.index >= 2) ObsidianPalette.Emerald else ObsidianPalette.Amber
                                    )
                                    Text(
                                        text = "${fmtCompactCount(st.usageCount)} ${t("دخول", "entries")} · ${t("متوسط", "avg")} ${avgUs}µs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Suspend, PM Engine & Workqueue Power-Efficient
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("محرك التعليق والطاقة في الكيرنل (/sys/power)", "Kernel Suspend & Workqueue Engine"),
                        subtitle = t("تحكم مباشر بآليات النوم والتجميد وطوابير العمل الموفّرة للطاقة", "Direct tuning for suspend modes, process freezer & power-efficient workqueues"),
                        icon = ObsidianIcons.Tune,
                        accent = ObsidianPalette.Cyan
                    )
                    Spacer(Modifier.height(6.dp))
                    if (pc.wqPowerEfficientSupported) {
                        ToggleSettingRow(
                            title = t("طوابير العمل الموفّرة (workqueue.power_efficient)", "Power-Efficient Workqueues"),
                            subtitle = if (pc.wqPowerEfficientWritable) {
                                t("يُطبّق حياً على طوابير WQ_POWER_EFFICIENT الجديدة (مفعّل افتراضياً عند الإقلاع)", "Live writable (0644) for newly created WQ_POWER_EFFICIENT queues (ON at boot)")
                            } else {
                                t("للقراءة فقط في الكيرنل الحالي — حدّث الكيرنل لفتحه (0644)", "Read-only on current kernel — flash updated kernel for live toggle (0644)")
                            },
                            checked = pc.wqPowerEfficient,
                            enabled = pc.wqPowerEfficientWritable,
                            onCheckedChange = { en ->
                                vm.updateKernelPowerBool(
                                    path = KernelPaths.WQ_POWER_EFFICIENT,
                                    enabled = en,
                                    kernelFormatYN = true,
                                    label = "workqueue.power_efficient"
                                ) { it.copy(wqPowerEfficient = en) }
                            }
                        )
                    }
                    if (pc.memSleepSupported && pc.memSleepAvailable.isNotEmpty()) {
                        ChipSelectorRow(
                            title = "${t("وضع السكون (mem_sleep)", "Suspend Mode (mem_sleep)")}: ${pc.memSleepActive}",
                            options = pc.memSleepAvailable,
                            selected = pc.memSleepActive,
                            labelTransform = { mode ->
                                when (mode) {
                                    "deep" -> "deep (${if (isAr) "سكون كامل" else "Suspend-to-RAM"})"
                                    "s2idle" -> "s2idle (${if (isAr) "خمول خفيف" else "Freeze"})"
                                    else -> mode
                                }
                            },
                            onSelect = { mode ->
                                vm.updateKernelPowerValue(KernelPaths.SYS_POWER_MEM_SLEEP, mode, "mem_sleep") {
                                    it.copy(memSleepMode = mode)
                                }
                            }
                        )
                    }
                    if (pc.pmAsyncSupported) {
                        ToggleSettingRow(
                            title = t("تعليق واستئناف متزامن سريع (pm_async)", "Async Device Suspend/Resume"),
                            subtitle = t("يسرّع الدخول والخروج من السكون بتشغيل تعليق التعريفات بالتوازي", "Parallelizes driver suspend/resume callbacks for faster sleep entry"),
                            checked = pc.pmAsyncEnabled,
                            onCheckedChange = { en ->
                                vm.updateKernelPowerBool(
                                    path = KernelPaths.SYS_POWER_PM_ASYNC,
                                    enabled = en,
                                    kernelFormatYN = false,
                                    label = "pm_async"
                                ) { it.copy(pmAsyncEnabled = en) }
                            }
                        )
                    }
                    if (pc.pmFreezeTimeoutSupported) {
                        ChipSelectorRow(
                            title = "${t("مهلة تجميد العمليات (pm_freeze_timeout)", "Process Freeze Timeout")}: ${pc.pmFreezeTimeoutMs / 1000}s",
                            options = listOf("5000", "10000", "15000", "20000"),
                            selected = pc.pmFreezeTimeoutMs.toString(),
                            labelTransform = { "${it.toInt() / 1000}s" },
                            onSelect = { v ->
                                val ms = v.toIntOrNull() ?: 20000
                                vm.updateKernelPowerValue(KernelPaths.SYS_POWER_FREEZE_TIMEOUT, ms.toString(), "pm_freeze_timeout") {
                                    it.copy(pmFreezeTimeoutMs = ms)
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniKpiBox(
                            label = "autosleep",
                            value = pc.autosleepState.ifBlank { "off" },
                            accent = ObsidianPalette.Amethyst,
                            modifier = Modifier.weight(1f)
                        )
                        MiniKpiBox(
                            label = "wakeup_count",
                            value = fmtCompactCount(pc.wakeupCount),
                            accent = ObsidianPalette.Cyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Unified Standby Power Levers (Adreno Idler, GPU Idle, VM Batching, Printk)
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("توفير السكون الموحد (GPU & VM & Log)", "Unified Standby Power Knobs"),
                        subtitle = t("متزامنة مباشرة مع إعدادات BatteryPro V2 في النواة", "Directly synced with Obsidian BatteryPro V2 kernel subsystems"),
                        icon = ObsidianIcons.Bolt,
                        accent = ObsidianPalette.Amethyst
                    )
                    Spacer(Modifier.height(6.dp))
                    if (pc.adrenoIdlerSupported) {
                        ToggleSettingRow(
                            title = t("محرك Adreno Idler لتوفير GPU", "Adreno Idler (GPU Power Saver)"),
                            subtitle = "adreno_idler_active",
                            checked = pc.adrenoIdlerActive,
                            onCheckedChange = { en ->
                                vm.updateKernelPowerBool(
                                    path = KernelPaths.ADRENO_IDLER_ACTIVE,
                                    enabled = en,
                                    kernelFormatYN = true,
                                    label = "Adreno Idler"
                                ) { it.copy(adrenoIdlerActive = en) }
                            }
                        )
                    }
                    ChipSelectorRow(
                        title = "${t("مهلة سكون GPU (idle_timer)", "KGSL GPU Idle Timer")}: ${pc.gpuIdleTimerMs} ms",
                        options = listOf("32", "40", "48", "64", "80"),
                        selected = pc.gpuIdleTimerMs.toString(),
                        labelTransform = { "$it ms" },
                        onSelect = { v ->
                            val ms = v.toIntOrNull() ?: 48
                            vm.updateKernelPowerValue("${KernelPaths.KGSL_ROOT}/idle_timer", ms.toString(), "GPU idle_timer") {
                                it.copy(gpuIdleTimerMs = ms)
                            }
                        }
                    )
                    ChipSelectorRow(
                        title = "${t("فاصل إحصائيات الذاكرة (vm/stat_interval)", "VM Stat Interval")}: ${pc.vmStatInterval}s",
                        options = listOf("1", "10", "20", "30", "60"),
                        selected = pc.vmStatInterval.toString(),
                        labelTransform = { "${it}s" },
                        onSelect = { v ->
                            val sec = v.toIntOrNull() ?: 30
                            vm.updateKernelPowerValue(KernelPaths.VM_STAT_INTERVAL, sec.toString(), "vm.stat_interval") {
                                it.copy(vmStatInterval = sec)
                            }
                        }
                    )
                    ChipSelectorRow(
                        title = "${t("تجميع كتابة الذاكرة (dirty_writeback)", "VM Dirty Writeback Batch")}: ${pc.vmDirtyWriteback / 100}s",
                        options = listOf("500", "1000", "1500", "2000", "3000"),
                        selected = pc.vmDirtyWriteback.toString(),
                        labelTransform = { "${it.toInt() / 100}s" },
                        onSelect = { v ->
                            val cs = v.toIntOrNull() ?: 1500
                            vm.updateKernelPowerValue(KernelPaths.VM_DIRTY_WRITEBACK, cs.toString(), "vm.dirty_writeback") {
                                it.copy(vmDirtyWriteback = cs)
                            }
                        }
                    )
                    if (pc.printkLevel.isNotBlank()) {
                        val isQuiet = pc.printkLevel.startsWith("0") || pc.printkLevel.startsWith("1")
                        ToggleSettingRow(
                            title = t("تهدئة سجل الكيرنل printk (0 0 0 0)", "Quiet Kernel Console (printk 0)"),
                            subtitle = "${t("الحالي", "Current")}: ${pc.printkLevel}",
                            checked = isQuiet,
                            onCheckedChange = { quiet ->
                                val valStr = if (quiet) "0 0 0 0" else "4 4 1 7"
                                vm.writeKernelNode(KernelPaths.PRINTK, valStr, "kernel.printk") {
                                    vm.refreshWakelockStudio()
                                }
                            }
                        )
                    }
                }
            }
        }

        // =====================================================================
        // SUB-TAB 4: ANDROID DOZE, PARTIAL WAKELOCKS, ALARMS & APPOPS
        // =====================================================================
        if (subTab == WakelockSubTab.ANDROID_APPS) {
            val dz = androidPower.doze

            // Android Doze / DeviceIdle Studio
            item {
                ObsidianCard(borderColor = ObsidianPalette.Emerald.copy(alpha = 0.4f)) {
                    SectionHeader(
                        title = t("محرك السبات في أندرويد (Doze / DeviceIdle)", "Android Doze / DeviceIdle Studio"),
                        subtitle = t("تحكم مباشر بدخول السبات العميق وتوقيتات device_idle_constants والقائمة البيضاء", "Live Deep/Light Doze states, force-idle controls, timings & whitelist"),
                        icon = ObsidianIcons.Wakelock,
                        accent = ObsidianPalette.Emerald,
                        trailing = {
                            TextButton(onClick = { vm.refreshAndroidPowerAndDoze() }) {
                                Text(t("فحص", "Scan"))
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniKpiBox(
                            label = "Deep Doze",
                            value = dz.deepState,
                            subValue = if (dz.deepEnabled) "ENABLED" else "DISABLED",
                            accent = if (dz.deepState.contains("IDLE")) ObsidianPalette.Emerald else ObsidianPalette.Cyan,
                            modifier = Modifier.weight(1f)
                        )
                        MiniKpiBox(
                            label = "Light Doze",
                            value = dz.lightState,
                            subValue = if (dz.lightEnabled) "ENABLED" else "DISABLED",
                            accent = ObsidianPalette.Amethyst,
                            modifier = Modifier.weight(1f)
                        )
                        MiniKpiBox(
                            label = t("مستثناة", "Whitelist"),
                            value = "${dz.whitelistedPackages.size}",
                            subValue = t("تطبيق", "user apps"),
                            accent = ObsidianPalette.Amber,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { vm.runDozeAction("force-idle deep") },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text(t("إجبار Deep Doze", "Force Deep"), style = MaterialTheme.typography.labelMedium) }
                        FilledTonalButton(
                            onClick = { vm.runDozeAction("force-idle light") },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text(t("إجبار Light", "Force Light"), style = MaterialTheme.typography.labelMedium) }
                        AssistChip(onClick = { vm.runDozeAction("step deep") }, label = { Text(t("خطوة", "Step")) })
                        AssistChip(onClick = { vm.runDozeAction("unforce") }, label = { Text(t("إلغاء الإجبار", "Unforce")) })
                        AssistChip(
                            onClick = { vm.runDozeAction(if (dz.deepEnabled) "disable all" else "enable all") },
                            label = { Text(if (dz.deepEnabled) t("تعطيل Doze", "Disable") else t("تفعيل Doze", "Enable")) }
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        t("بروفايلات توقيت Doze (device_idle_constants):", "Doze Timing Presets (device_idle_constants):"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (dp in DozePreset.BUILT_IN) {
                            val sel = cfg.dozePresetId == dp.id
                            FilterChip(
                                selected = sel,
                                onClick = {
                                    vm.applyDozePreset(dp.id, dp.constants)
                                },
                                label = { Text(if (isAr) dp.nameAr else dp.nameEn, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showDozeConstantsDialog = true }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                t("تعديل device_idle_constants يدوياً", "Edit Custom device_idle_constants"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                dz.deviceIdleConstants.ifBlank { t("افتراضي النظام (AOSP Stock)", "System Default (AOSP Stock)") },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = if (dz.deviceIdleConstants.isBlank()) "Stock" else t("مخصص", "Custom"),
                            color = if (dz.deviceIdleConstants.isBlank()) ObsidianPalette.Cyan else ObsidianPalette.Emerald
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            t("القائمة البيضاء للمستخدم (${dz.whitelistedPackages.size})", "User Doze Whitelist (${dz.whitelistedPackages.size})"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { showDozeWhitelistDialog = true }) {
                            Text(t("+ إضافة تطبيق", "+ Add App"))
                        }
                    }
                    if (dz.whitelistedPackages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (pkg in dz.whitelistedPackages) {
                                InputChip(
                                    selected = false,
                                    onClick = { vm.toggleDozeWhitelist(pkg, add = false) },
                                    label = { Text("$pkg ×", fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // Active Android Partial Wakelocks (dumpsys power)
            item {
                ObsidianCard {
                    SectionHeader(
                        title = t("أقفال أندرويد النشطة الآن (Partial Wakelocks)", "Live Android Partial Wakelocks"),
                        subtitle = t("تكشف التطبيق الحقيقي داخل PowerManagerService.WakeLocks", "Reveals the exact app holding PowerManagerService.WakeLocks"),
                        icon = ObsidianIcons.Cpu,
                        accent = ObsidianPalette.Coral,
                        trailing = {
                            StatusPill("${androidPower.partialWakelocks.size}", ObsidianPalette.Coral)
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    if (androidPower.partialWakelocks.isEmpty()) {
                        Text(
                            t("لا توجد أقفال Partial Wakelocks نشطة لحظة الفحص (ممتاز للسكون!).", "No active Partial Wakelocks captured right now (great for standby!)."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        for (pw in androidPower.partialWakelocks.take(20)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(pw.tag, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${pw.type.removeSuffix("_WAKE_LOCK")} · ${pw.packageName.ifBlank { "uid=${pw.uid}" }} · pid=${pw.pid}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (pw.durationText.isNotBlank()) {
                                    StatusPill(pw.durationText, ObsidianPalette.Amber)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        }
                    }
                }
            }

            // Top Alarm Wakeups (dumpsys alarm)
            if (androidPower.topAlarms.isNotEmpty()) {
                item {
                    ObsidianCard {
                        SectionHeader(
                            title = t("أكثر التطبيقات إيقاظاً عبر المنبهات (Alarms)", "Top Alarm Wakeup Packages"),
                            subtitle = "dumpsys alarm",
                            icon = ObsidianIcons.Bolt,
                            accent = ObsidianPalette.Amber
                        )
                        Spacer(Modifier.height(6.dp))
                        for (al in androidPower.topAlarms.take(12)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(al.packageName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (al.runningTimeText.isNotBlank()) {
                                        Text(al.runningTimeText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                StatusPill("${al.wakeups}×", ObsidianPalette.Amber)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        }
                    }
                }
            }

            // Per-App AppOps & Standby Bucket Manager Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(
                        title = t("حارس Wakelock والخلفية لكل تطبيق (AppOps)", "Per-App Wakelock & Background Guard"),
                        subtitle = t("تقييد WAKE_LOCK وRUN_IN_BACKGROUND وStandby Bucket وحفظها عند الإقلاع", "Restrict WAKE_LOCK, RUN_IN_BACKGROUND & Standby Bucket with boot restore"),
                        icon = ObsidianIcons.Profiles,
                        accent = ObsidianPalette.Amethyst,
                        trailing = {
                            TextButton(onClick = { vm.loadAppPowerEntries() }) {
                                Text(t("تحديث", "Reload"))
                            }
                        }
                    )
                    OutlinedTextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        placeholder = { Text(t("ابحث باسم التطبيق أو الحزمة...", "Search app name or package...")) }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (af in AppListFilter.entries) {
                            FilterChip(
                                selected = appFilter == af,
                                onClick = { appFilter = af },
                                label = {
                                    val countSuffix = if (af == AppListFilter.RESTRICTED) " (${appEntries.count { it.isRestricted }})" else ""
                                    Text("${if (isAr) af.titleAr else af.titleEn}$countSuffix", fontSize = 11.sp)
                                }
                            )
                        }
                    }
                }
            }

            if (filteredApps.isEmpty()) {
                item {
                    ObsidianCard {
                        Text(
                            text = t("لا توجد تطبيقات في هذا القسم حالياً.", "No apps match the current filter."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                itemsIndexed(filteredApps.take(80), key = { idx, appRule -> "wl_app_${idx}_${appRule.packageName}" }) { _, appRule ->
                    AppPowerRuleCard(
                        rule = appRule,
                        expanded = expandedAppPkg == appRule.packageName,
                        isAr = isAr,
                        onToggleExpand = {
                            expandedAppPkg = if (expandedAppPkg == appRule.packageName) null else appRule.packageName
                        },
                        onUpdate = { vm.updateAppPowerRule(it) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }

    // --- Dialogs ---

    if (showAddRuleDialog) {
        var draft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = { Text(t("إضافة قاعدة حجب Wakelock", "Add Wakelock Blocker Rule"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t(
                            "أدخل الاسم الدقيق للمصدر أو بادئة منتهية بـ * (3 أحرف على الأقل مثل wlan_wow* أو IPA_RM*).",
                            "Enter an exact wakeup source name or prefix wildcard ending with * (min 3 chars, e.g. wlan_wow* or IPA_RM*)."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text(t("الاسم أو النمط", "Name or Pattern")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addCustomWakelockRule(draft)
                    showAddRuleDialog = false
                }) { Text(t("إضافة وحجب", "Add & Block")) }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) { Text(t("إلغاء", "Cancel")) }
            }
        )
    }

    if (showSavePresetDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text(t("حفظ الإعدادات كبروفايل مخصص", "Save Custom Wakelock Preset"), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(t("اسم البروفايل", "Preset Name")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveCurrentWakelockAsPreset(name)
                    showSavePresetDialog = false
                }) { Text(t("حفظ", "Save")) }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text(t("إلغاء", "Cancel")) }
            }
        )
    }

    if (showJsonDialog) {
        var jsonText by remember { mutableStateOf(vm.exportWakelockConfigJson()) }
        AlertDialog(
            onDismissRequest = { showJsonDialog = false },
            title = { Text(t("تصدير / استيراد JSON", "Export / Import Wakelock JSON"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t("انسخ JSON للنسخ الاحتياطي أو الصق إعدادات محفوظة ثم اضغط استيراد.", "Copy JSON to back up, or paste saved JSON and tap Import."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 260.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("obsidian_wakelock_config", jsonText))
                        vm.notify("Copied Wakelock JSON to clipboard")
                    }) { Text(t("نسخ", "Copy")) }
                    Button(onClick = {
                        vm.importWakelockConfigJson(jsonText)
                        showJsonDialog = false
                    }) { Text(t("استيراد", "Import")) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showJsonDialog = false }) { Text(t("إغلاق", "Close")) }
            }
        )
    }

    if (confirmDisableSafetyDialog) {
        AlertDialog(
            onDismissRequest = { confirmDisableSafetyDialog = false },
            title = { Text(t("تحذير: تعطيل الحماية الحرجة", "Warning: Disable Strict Safety?"), fontWeight = FontWeight.Bold, color = ObsidianPalette.Coral) },
            text = {
                Text(
                    t(
                        "تعطيل strict_safety يسمح بحجب مصادر حرجة مثل الشاشة وأزرار الطاقة والمنبه ومصادر الشحن السريع والحماية الحرارية (obsidian_chg / qcom-step-chg / usbpd). يُنصح بشدة بإبقائها مفعّلة!",
                        "Disabling strict_safety allows blocking critical locks including display, power key, alarms, and FastChargePro thermal/charging guards (qcom-step-chg, smb5, usbpd). Strongly recommended to keep ON!"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianPalette.Crimson),
                    onClick = {
                        vm.setWakelockStrictSafety(false)
                        confirmDisableSafetyDialog = false
                    }
                ) { Text(t("تعطيل على مسؤوليتي", "Disable Anyway")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisableSafetyDialog = false }) { Text(t("إبقاء الحماية", "Keep Protected")) }
            }
        )
    }

    confirmCautionBlockTarget?.let { (targetName, risk) ->
        AlertDialog(
            onDismissRequest = { confirmCautionBlockTarget = null },
            title = { Text(t("تأكيد حجب مصدر ${if (risk == WakelockRisk.CRITICAL) "حرج" else "بحذر"}", "Confirm ${risk.titleEn} Block"), fontWeight = FontWeight.Bold) },
            text = {
                val meta = WakelockCatalog.describe(targetName)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(targetName, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ObsidianPalette.Coral)
                    Text(if (isAr) meta.descAr else meta.descEn, style = MaterialTheme.typography.bodySmall)
                    val rec = if (isAr) meta.recommendationAr else meta.recommendationEn
                    if (rec.isNotBlank()) {
                        Text(rec, style = MaterialTheme.typography.bodySmall, color = ObsidianPalette.Amber)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.toggleWakelockBlocked(targetName, true)
                    confirmCautionBlockTarget = null
                }) { Text(t("حجب", "Block")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmCautionBlockTarget = null }) { Text(t("إلغاء", "Cancel")) }
            }
        )
    }

    if (showDozeConstantsDialog) {
        var constDraft by remember(androidPower.doze.deviceIdleConstants) {
            mutableStateOf(androidPower.doze.deviceIdleConstants)
        }
        AlertDialog(
            onDismissRequest = { showDozeConstantsDialog = false },
            title = { Text("device_idle_constants", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t(
                            "أدخل أزواج key=ms مفصولة بفاصلة، أو اتركه فارغاً لاستعادة افتراضي أندرويد.",
                            "Enter comma-separated key=ms pairs, or clear to restore stock AOSP Doze."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = constDraft,
                        onValueChange = { constDraft = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 220.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = { Text("inactive_to=300000,sensing_to=0,locating_to=0") }
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = {
                        vm.applyDozePreset("stock", "")
                        showDozeConstantsDialog = false
                    }) { Text(t("افتراضي", "Stock")) }
                    Button(onClick = {
                        val trimmed = constDraft.trim()
                        vm.applyDozePreset(if (trimmed.isEmpty()) "stock" else "custom", trimmed)
                        showDozeConstantsDialog = false
                    }) { Text(t("تطبيق", "Apply")) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDozeConstantsDialog = false }) { Text(t("إلغاء", "Cancel")) }
            }
        )
    }

    if (showDozeWhitelistDialog) {
        var pkgDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showDozeWhitelistDialog = false },
            title = { Text(t("إضافة تطبيق لقائمة Doze البيضاء", "Whitelist App from Doze"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t("يُستثنى التطبيق من قيود السبات العميق (مثلاً تطبيق مراسلة أو منبه مهم).", "Exempts package from Deep Doze restrictions (e.g. critical messaging/alarm app)."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pkgDraft,
                        onValueChange = { pkgDraft = it },
                        singleLine = true,
                        label = { Text("com.example.app") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (pkgDraft.isNotBlank()) vm.toggleDozeWhitelist(pkgDraft.trim(), add = true)
                    showDozeWhitelistDialog = false
                }) { Text(t("إضافة", "Add")) }
            },
            dismissButton = {
                TextButton(onClick = { showDozeWhitelistDialog = false }) { Text(t("إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun WakelockSourceRowCard(
    entry: WakelockEntry,
    maxBarRefMs: Long,
    strictSafety: Boolean,
    canForceRelax: Boolean,
    expanded: Boolean,
    isAr: Boolean,
    isDelta: Boolean,
    onToggleExpand: () -> Unit,
    onToggleBlock: (Boolean, WakelockRisk) -> Unit,
    onForceRelax: () -> Unit,
    onUnlockUserspace: () -> Unit
) {
    val meta = remember(entry.name, entry.isUserspace) { WakelockCatalog.describe(entry.name, entry.isUserspace) }
    val isProtected = strictSafety && WakelockCatalog.isKernelProtectedCritical(entry.name)
    val riskColor = when (meta.risk) {
        WakelockRisk.SAFE -> ObsidianPalette.Emerald
        WakelockRisk.MODERATE -> ObsidianPalette.Amber
        WakelockRisk.CAUTION -> ObsidianPalette.Coral
        WakelockRisk.CRITICAL -> ObsidianPalette.Crimson
    }
    val barValueMs = maxOf(entry.preventSuspendTimeMs, entry.totalTimeMs)
    val barProgress = (barValueMs.toFloat() / maxBarRefMs.toFloat()).coerceIn(0f, 1f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onToggleExpand),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            when {
                entry.blocked -> ObsidianPalette.Amethyst.copy(alpha = 0.5f)
                entry.isActiveNow -> ObsidianPalette.Coral.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.isActiveNow) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(ObsidianPalette.Coral)
                    )
                    Spacer(Modifier.width(7.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = if (expanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusPill(if (isAr) meta.category.titleAr else meta.category.titleEn, ObsidianPalette.Cyan)
                        StatusPill(if (isAr) meta.risk.titleAr else meta.risk.titleEn, riskColor)
                        if (entry.blocked) {
                            StatusPill(
                                text = if (entry.blockedCount > 0) "${t("محجوب", "Blocked")} ${fmtCompactCount(entry.blockedCount)}×" else t("محجوب", "Blocked"),
                                color = ObsidianPalette.Amethyst
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = entry.blocked,
                    enabled = !isProtected && entry.name != "deleted",
                    onCheckedChange = { onToggleBlock(it, meta.risk) }
                )
            }

            // Metrics strip
            val prefix = if (isDelta) "Δ " else ""
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "${prefix}${t("منع نوم", "PrevSleep")}: ${fmtMsPrecise(entry.preventSuspendTimeMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (entry.preventSuspendTimeMs > 60_000L) ObsidianPalette.Coral else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${prefix}${t("الكل", "Total")}: ${fmtMsPrecise(entry.totalTimeMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${prefix}${fmtCompactCount(entry.activeCount)} / ${fmtCompactCount(entry.wakeupCount)}w",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianPalette.Cyan
                )
            }

            LinearProgressIndicator(
                progress = { barProgress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(3.dp)),
                color = when {
                    entry.blocked -> ObsidianPalette.Amethyst
                    entry.preventSuspendTimeMs > 120_000L -> ObsidianPalette.Coral
                    else -> ObsidianPalette.Cyan
                }
            )

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    Text(
                        text = if (isAr) meta.descAr else meta.descEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val rec = if (isAr) meta.recommendationAr else meta.recommendationEn
                    if (rec.isNotBlank()) {
                        Text(
                            text = rec,
                            style = MaterialTheme.typography.labelSmall,
                            color = riskColor
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "active_count=${entry.activeCount} · event_count=${entry.eventCount} · wakeup_count=${entry.wakeupCount} · expire_count=${entry.expireCount}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "active_now=${fmtMsPrecise(entry.activeTimeMs)} · max_hold=${fmtMsPrecise(entry.maxTimeMs)} · blocked_hits=${entry.blockedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (entry.isActiveNow && canForceRelax && !isProtected) {
                            FilledTonalButton(
                                onClick = onForceRelax,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(t("تحرير فوري (Force Relax)", "Force Relax"), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (entry.isUserspace) {
                            FilledTonalButton(
                                onClick = onUnlockUserspace,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("wake_unlock", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WakelockPresetCard(
    preset: WakelockPowerPreset,
    selected: Boolean,
    busy: Boolean,
    isAr: Boolean,
    onApply: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (selected) ObsidianPalette.Amethyst else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) preset.nameAr else preset.nameEn,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isAr) preset.descAr else preset.descEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    StatusPill(t("نشط", "Active"), ObsidianPalette.Emerald)
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill(
                    text = if (preset.blockerEnabled) "${preset.blockedWakelocks.size} ${t("قاعدة", "rules")}" else t("بدون حجب", "No Block"),
                    color = if (preset.blockerEnabled) ObsidianPalette.Amethyst else MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusPill("Doze: ${preset.dozePresetId}", ObsidianPalette.Cyan)
                StatusPill("GPU ${preset.gpuIdleTimerMs}ms", ObsidianPalette.Emerald)
                StatusPill("VM ${preset.vmStatInterval}s/${preset.vmDirtyWriteback / 100}s", ObsidianPalette.Amber)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onApply,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (selected) t("إعادة التطبيق", "Re-Apply") else t("تطبيق البروفايل", "Apply Preset"))
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(t("حذف", "Delete"), color = ObsidianPalette.Coral)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppPowerRuleCard(
    rule: AppPowerRule,
    expanded: Boolean,
    isAr: Boolean,
    onToggleExpand: () -> Unit,
    onUpdate: (AppPowerRule) -> Unit
) {
    val isCrit = WakelockCatalog.isCriticalSystemPackage(rule.packageName)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onToggleExpand),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            when {
                rule.isRestricted -> ObsidianPalette.Amber.copy(alpha = 0.5f)
                isCrit -> ObsidianPalette.Coral.copy(alpha = 0.35f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            }
        )
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = rule.appLabel.ifBlank { rule.packageName },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = rule.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                when {
                    isCrit -> StatusPill(t("حرج", "Critical"), ObsidianPalette.Coral)
                    !rule.wakeLockAllowed -> StatusPill("WL OFF", ObsidianPalette.Amber)
                    rule.isRestricted -> StatusPill(t("مقيّد", "Limited"), ObsidianPalette.Cyan)
                    else -> StatusPill(t("مسموح", "Normal"), ObsidianPalette.Emerald)
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    if (isCrit) {
                        Text(
                            text = t(
                                "تحذير: حزمة نظام أساسية — تقييدها قد يؤثر على المكالمات أو المنبه أو واجهة النظام.",
                                "Warning: Core system package — restricting may break calls, alarms, or SystemUI."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianPalette.Coral
                        )
                    }
                    ToggleSettingRow(
                        title = t("السماح بـ WAKE_LOCK", "Allow WAKE_LOCK"),
                        subtitle = "appops WAKE_LOCK (${if (rule.wakeLockAllowed) "allow" else "ignore"})",
                        checked = rule.wakeLockAllowed,
                        onCheckedChange = { onUpdate(rule.copy(wakeLockAllowed = it)) }
                    )
                    ToggleSettingRow(
                        title = t("السماح بالعمل بالخلفية", "Allow RUN_IN_BACKGROUND"),
                        subtitle = "appops RUN_IN_BACKGROUND",
                        checked = rule.runInBgAllowed,
                        onCheckedChange = { onUpdate(rule.copy(runInBgAllowed = it)) }
                    )
                    ToggleSettingRow(
                        title = t("السماح بأي نشاط خلفي", "Allow RUN_ANY_IN_BACKGROUND"),
                        subtitle = "appops RUN_ANY_IN_BACKGROUND",
                        checked = rule.runAnyInBgAllowed,
                        onCheckedChange = { onUpdate(rule.copy(runAnyInBgAllowed = it)) }
                    )
                    ChipSelectorRow(
                        title = t("فئة السكون (App Standby Bucket)", "App Standby Bucket"),
                        options = listOf("active", "working_set", "frequent", "rare", "restricted"),
                        selected = rule.standbyBucket,
                        onSelect = { b -> onUpdate(rule.copy(standbyBucket = b)) }
                    )
                }
            }
        }
    }
}

private fun fmtMsPrecise(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    if (safe < 1000L) return "${safe}ms"
    val totalSec = safe / 1000L
    if (totalSec < 60L) return "${totalSec}s"
    val mins = totalSec / 60L
    val remSec = totalSec % 60L
    if (mins < 60L) return "${mins}m ${remSec}s"
    val hrs = mins / 60L
    val remMin = mins % 60L
    return "${hrs}h ${remMin}m"
}

private fun fmtSecShort(sec: Double): String = fmtMsPrecise((sec * 1000.0).roundToInt().toLong())

private fun fmtCompactCount(n: Long): String = when {
    n >= 1_000_000L -> String.format(Locale.US, "%.1fM", n / 1_000_000f)
    n >= 10_000L -> String.format(Locale.US, "%.1fk", n / 1000f)
    else -> n.toString()
}

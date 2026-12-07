package com.abdoelbanaa.obsidianstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdoelbanaa.obsidianstudio.ui.ObsidianViewModel
import com.abdoelbanaa.obsidianstudio.ui.components.ObsidianIcons
import com.abdoelbanaa.obsidianstudio.ui.screens.*
import com.abdoelbanaa.obsidianstudio.ui.theme.LocalIsArabic
import com.abdoelbanaa.obsidianstudio.ui.theme.ObsidianStudioTheme

private enum class MainTab(
    val titleAr: String,
    val titleEn: String,
    val icon: ImageVector
) {
    DASHBOARD("القيادة", "Dashboard", ObsidianIcons.Dashboard),
    OBSIDIAN_AI("الذكاء AI", "Obsidian AI", ObsidianIcons.AiBrain),
    TUNING("التحكم", "Tuning", ObsidianIcons.Tune),
    BATTERY("البطارية", "Battery", ObsidianIcons.Battery),
    REPORTS("التقارير", "Reports", ObsidianIcons.Report)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: ObsidianViewModel = viewModel()
            val settings by vm.settings.collectAsState()

            ObsidianStudioTheme(
                themeMode = settings.themeMode,
                language = settings.language
            ) {
                ObsidianStudioApp(vm)
            }
        }
    }
}

@Composable
private fun ObsidianStudioApp(vm: ObsidianViewModel) {
    var activeTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var tuningSection by remember { mutableStateOf(TuningSection.HUB) }
    var aiSubTab by remember { mutableStateOf(AiTabMode.LIVE_AI) }
    var aiSettingsOpen by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val isAr = LocalIsArabic.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.onAppStarted()
                Lifecycle.Event.ON_RESUME -> vm.onAppResumed()
                Lifecycle.Event.ON_STOP -> vm.onAppStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.onAppStopped()
        }
    }

    LaunchedEffect(Unit) {
        vm.toast.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    BackHandler(enabled = (activeTab == MainTab.TUNING && tuningSection != TuningSection.HUB) || (activeTab == MainTab.OBSIDIAN_AI && aiSettingsOpen)) {
        if (activeTab == MainTab.OBSIDIAN_AI && aiSettingsOpen) {
            aiSettingsOpen = false
        } else if (activeTab == MainTab.TUNING && tuningSection != TuningSection.HUB) {
            tuningSection = TuningSection.HUB
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(tonalElevation = 3.dp) {
                for (tab in MainTab.entries) {
                    val selected = activeTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (tab == MainTab.TUNING && activeTab == MainTab.TUNING) {
                                tuningSection = TuningSection.HUB
                            }
                            if (tab == MainTab.OBSIDIAN_AI && activeTab == MainTab.OBSIDIAN_AI) {
                                aiSettingsOpen = false
                            }
                            activeTab = tab
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = {
                            Text(
                                text = if (isAr) tab.titleAr else tab.titleEn,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (activeTab) {
                MainTab.DASHBOARD -> DashboardScreen(
                    vm = vm,
                    onOpenCpu = { tuningSection = TuningSection.CPU_GOVERNORS; activeTab = MainTab.TUNING },
                    onOpenGpu = { tuningSection = TuningSection.GPU_DEVFREQ; activeTab = MainTab.TUNING },
                    onOpenMemory = { tuningSection = TuningSection.MEMORY_ZRAM; activeTab = MainTab.TUNING },
                    onOpenBattery = { activeTab = MainTab.BATTERY },
                    onOpenThermal = { tuningSection = TuningSection.THERMAL; activeTab = MainTab.TUNING },
                    onOpenProfiles = { aiSubTab = AiTabMode.PROFILES; aiSettingsOpen = false; activeTab = MainTab.OBSIDIAN_AI },
                    onOpenAi = { aiSubTab = AiTabMode.LIVE_AI; aiSettingsOpen = false; activeTab = MainTab.OBSIDIAN_AI },
                    onOpenAiSettings = { aiSubTab = AiTabMode.LIVE_AI; aiSettingsOpen = true; activeTab = MainTab.OBSIDIAN_AI }
                )
                MainTab.OBSIDIAN_AI -> ObsidianAiScreen(
                    vm = vm,
                    initialSubTab = aiSubTab,
                    openSettings = aiSettingsOpen,
                    onOpenSettingsChange = { aiSettingsOpen = it }
                )
                MainTab.TUNING -> TuningHubScreen(
                    vm = vm,
                    activeSection = tuningSection,
                    onSelectSection = { tuningSection = it }
                )
                MainTab.BATTERY -> BatteryLabScreen(vm = vm)
                MainTab.REPORTS -> ReportsToolsScreen(vm = vm)
            }
        }
    }
}

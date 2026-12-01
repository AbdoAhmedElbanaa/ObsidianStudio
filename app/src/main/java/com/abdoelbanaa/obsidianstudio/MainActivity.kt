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
    TUNING("التحكم", "Tuning", ObsidianIcons.Tune),
    BATTERY("البطارية", "Battery", ObsidianIcons.Battery),
    PROFILES("البروفايلات", "Profiles", ObsidianIcons.Profiles),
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
    val snackbarHostState = remember { SnackbarHostState() }
    val isAr = LocalIsArabic.current

    LaunchedEffect(Unit) {
        vm.toast.collect { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    BackHandler(enabled = activeTab == MainTab.TUNING && tuningSection != TuningSection.HUB) {
        tuningSection = TuningSection.HUB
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
                    onOpenProfiles = { activeTab = MainTab.PROFILES }
                )
                MainTab.TUNING -> TuningHubScreen(
                    vm = vm,
                    activeSection = tuningSection,
                    onSelectSection = { tuningSection = it }
                )
                MainTab.BATTERY -> BatteryLabScreen(vm = vm)
                MainTab.PROFILES -> ProfilesScreen(vm = vm)
                MainTab.REPORTS -> ReportsToolsScreen(vm = vm)
            }
        }
    }
}

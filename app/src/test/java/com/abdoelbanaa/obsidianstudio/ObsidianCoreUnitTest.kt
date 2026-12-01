package com.abdoelbanaa.obsidianstudio

import com.abdoelbanaa.obsidianstudio.core.analytics.BatteryAnalyticsEngine
import com.abdoelbanaa.obsidianstudio.core.kernel.GovernorMetadata
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.model.KernelProfile
import com.abdoelbanaa.obsidianstudio.core.model.TelemetrySample
import com.abdoelbanaa.obsidianstudio.core.model.ThermalZoneInfo
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ObsidianCoreUnitTest {

    @Test
    fun parseProcStat_andComputeLoadPct() {
        val t1 = KernelParsers.parseProcStat(
            listOf(
                "cpu  1000 0 500 8500 0 0 0 0 0 0",
                "cpu0 200 0 100 1700 0 0 0 0 0 0"
            )
        )
        val t2 = KernelParsers.parseProcStat(
            listOf(
                "cpu  1400 0 600 9000 0 0 0 0 0 0",
                "cpu0 350 0 150 1800 0 0 0 0 0 0"
            )
        )
        // total delta = 1000, idle delta = 500 -> 50%
        assertEquals(50f, KernelParsers.computeCpuLoadPct(t1[-1], t2[-1]), 0.1f)
        // cpu0 delta = 300, idle delta = 100 -> 66.67%
        assertEquals(66.67f, KernelParsers.computeCpuLoadPct(t1[0], t2[0]), 0.2f)
    }

    @Test
    fun parseZramAndBracketedList() {
        val mm = KernelParsers.parseZramMmStat("1073741824 357913941 380000000 0 400000000 12345 0 0")
        assertEquals(1024f, mm.origMb, 0.5f)
        assertEquals(3.0f, mm.ratio, 0.05f)
        assertEquals(12345L, mm.samePages)

        val (active, all) = KernelParsers.parseBracketedList("lz4 [lz4kd] lz4hc")
        assertEquals("lz4kd", active)
        assertEquals(listOf("lz4", "lz4kd", "lz4hc"), all)
    }

    @Test
    fun parsePsiAndThermalAndBatteryMath() {
        val psi = KernelParsers.parsePsi(
            listOf(
                "some avg10=12.50 avg60=8.25 avg300=4.00 total=100",
                "full avg10=2.10 avg60=1.05 avg300=0.50 total=20"
            )
        )
        assertEquals(12.50f, psi.someAvg10, 0.01f)
        assertEquals(2.10f, psi.fullAvg10, 0.01f)

        assertEquals(41.5f, KernelParsers.normalizeThermalTempC(41500L), 0.01f)
        assertEquals(36.2f, KernelParsers.normalizeThermalTempC(362L), 0.01f)
        assertEquals(4200, KernelParsers.normalizeVoltageMv(4200000L))
        assertEquals(2500, KernelParsers.normalizeCurrentMa(-2500000L, "Charging"))
        assertEquals(-450, KernelParsers.normalizeCurrentMa(450000L, "Discharging"))
        assertEquals(10.5f, KernelParsers.computePowerWatts(4200, 2500), 0.01f)
    }

    @Test
    fun all14GovernorsAndCustomParamsCovered() {
        val expectedGovs = listOf(
            "gaming", "devkit", "schedhorizon", "pixutil", "schedsave",
            "elementalx", "alucard", "schedutil", "interactive",
            "ondemand", "conservative", "performance", "powersave", "userspace"
        )
        for (g in expectedGovs) {
            val info = GovernorMetadata.governors[g]
            assertNotNull("Missing metadata for governor $g", info)
            assertTrue(info!!.titleAr.isNotBlank())
            assertTrue(info.summaryAr.isNotBlank())
        }

        val expectedParams = listOf(
            "frame_hold_us", "floor_freq", "boost", "sustained_freq", "ema_alpha",
            "efficient_freq", "up_delay", "rt_freq_boost", "soft_max_freq",
            "overload_threshold", "gboost", "active_floor_freq", "freq_responsiveness",
            "pump_inc_step"
        )
        for (p in expectedParams) {
            assertNotNull("Missing param metadata for $p", GovernorMetadata.params[p])
        }
    }

    @Test
    fun batteryAnalyticsAndProfileJsonRoundtrip() {
        val base = 1_700_000_000_000L
        val samples = listOf(
            TelemetrySample(1, base, 90, -500, 4100, 34f, 30f, 10f, 40f, screenOn = true, charging = false),
            TelemetrySample(2, base + 600_000L, 88, -600, 4080, 36f, 45f, 20f, 45f, screenOn = true, charging = false),
            TelemetrySample(3, base + 1_200_000L, 87, -80, 4070, 32f, 5f, 0f, 34f, screenOn = false, charging = false)
        )
        val sum = BatteryAnalyticsEngine.computeSummary(samples, 65f, emptyList())
        assertEquals(10, sum.sotMinutes)
        assertEquals(10, sum.screenOffMinutes)
        assertEquals(36f, sum.peakTempC, 0.01f)
        assertTrue(sum.activeDrainPctPerHr > 0f)

        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val profile = KernelProfile(
            id = "test_p",
            nameEn = "Test",
            nameAr = "اختبار",
            descriptionEn = "Desc",
            descriptionAr = "وصف",
            category = "custom",
            knobs = mapOf("/sys/devices/system/cpu/cpufreq/policy0/scaling_governor" to "gaming")
        )
        val decoded = json.decodeFromString<KernelProfile>(json.encodeToString(profile))
        assertEquals(profile, decoded)
    }

    @Test
    fun thermalZoneFiltering_blocksVirtualBclSensors_andResolvesGpuAndSkin() {
        assertFalse(KernelParsers.isRealTemperatureZone("pm6150-ibat-lvl0", 78.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("pm6150-vbat-lvl0", 42.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("bcl-lvl1", 55.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("socd", 80.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("cpu-1-0-usr", 0.0f))
        assertTrue(KernelParsers.isRealTemperatureZone("quiet-therm-usr", 36.4f))
        assertTrue(KernelParsers.isRealTemperatureZone("gpuss-0-usr", 43.2f))
        assertTrue(KernelParsers.isRealTemperatureZone("cpu-1-0-usr", 52.0f))

        val zones = listOf(
            ThermalZoneInfo(12, "/sys/class/thermal/thermal_zone12", "cpu-1-0-usr", 54.5f),
            ThermalZoneInfo(21, "/sys/class/thermal/thermal_zone21", "gpuss-0-usr", 44.1f),
            ThermalZoneInfo(40, "/sys/class/thermal/thermal_zone40", "quiet-therm-usr", 36.2f)
        )
        assertEquals(44.1f, KernelParsers.extractGpuTempC(0f, zones), 0.01f)
        assertEquals(48.0f, KernelParsers.extractGpuTempC(48.0f, zones), 0.01f)
        assertEquals(36.2f, KernelParsers.extractSkinTempC(zones, 34.8f), 0.01f)

        // Verify Charge Bypass prefers true hardware BYPASS_VOTER node before input_suspend
        assertEquals(
            "${KernelPaths.BATTERY_ROOT}/battery_charging_enabled",
            KernelPaths.BYPASS_CHARGE_NODES.first()
        )
        assertEquals("input_suspend", KernelPaths.BYPASS_CHARGE_NODES.last().substringAfterLast('/'))
        assertEquals("'hello'\\''world'", RootShell.shellQuote("hello'world"))
        val utilMeta = GovernorMetadata.paramMetaFor("util_margin")
        assertTrue(utilMeta.minValue in 80..100 && utilMeta.maxValue == 200L)
    }
}

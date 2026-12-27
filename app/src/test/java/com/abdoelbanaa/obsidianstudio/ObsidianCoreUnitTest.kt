package com.abdoelbanaa.obsidianstudio

import com.abdoelbanaa.obsidianstudio.core.analytics.BatteryAnalyticsEngine
import com.abdoelbanaa.obsidianstudio.core.kernel.GovernorMetadata
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.model.DisplayConfig
import com.abdoelbanaa.obsidianstudio.core.model.FastChargeConfig
import com.abdoelbanaa.obsidianstudio.core.model.KernelProfile
import com.abdoelbanaa.obsidianstudio.core.model.SystemVibrationState
import com.abdoelbanaa.obsidianstudio.core.model.TelemetrySample
import com.abdoelbanaa.obsidianstudio.core.model.ThermalZoneInfo
import com.abdoelbanaa.obsidianstudio.core.model.VibrationConfig
import com.abdoelbanaa.obsidianstudio.core.model.VibrationPreset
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

    @Test
    fun aw8624Parsers_clamping_pathPriority_andConfigPersistenceRoundtrip() {
        // Hex/dec parsing matching aw8624_gain_show / aw8624_ulevel_show
        assertEquals(128, KernelParsers.parseHexOrDecInt("0x80"))
        assertEquals(255, KernelParsers.parseHexOrDecInt("0xff"))
        assertEquals(96, KernelParsers.parseHexOrDecInt("96"))
        assertEquals(1, KernelParsers.parseAw8624KeyValueInt("ram_vbat_comp=1"))
        assertEquals(0, KernelParsers.parseAw8624KeyValueInt("activate_mode=0"))
        assertEquals(3, KernelParsers.parseAw8624KeyValueInt("aw8624 cont break num = 3"))
        assertEquals(32, KernelParsers.parseAw8624KeyValueInt("prctmode=32"))

        // Multi-line cont_drv parser
        val (lvl, ov) = KernelParsers.parseAw8624ContDrv(
            listOf(
                "aw8624 cont drv level = 112",
                "aw8624 cont drv level overdrive= 120"
            )
        )
        assertEquals(112, lvl)
        assertEquals(120, ov)

        // On-demand diagnostic parsers
        assertEquals(10.43f, KernelParsers.parseAw8624LraOhm("r_lra=10430mohm") ?: 0f, 0.01f)
        assertEquals(4120, KernelParsers.parseAw8624VbatMv("vbat=4120mV"))
        assertEquals(205.0f, KernelParsers.parseAw8624F0Hz("2050") ?: 0f, 0.05f)
        assertEquals(204.6f, KernelParsers.parseAw8624F0Hz("aw8624 cont f0 = 2046") ?: 0f, 0.05f)
        assertEquals(2, KernelParsers.parseAw8624RecoverAttempts("0 2"))

        // Clamping guarantees ulevel never exceeds AW8624 -ERANGE ceiling (128)
        assertEquals(128, KernelParsers.clampUlevel(255))
        assertEquals(0, KernelParsers.clampUlevel(-5))
        assertEquals(255, KernelParsers.clampGain(400))
        assertEquals(7, KernelParsers.clampBrakeCycles(12))
        assertEquals(20, KernelParsers.clampContDrv(5))
        assertEquals(127, KernelParsers.clampContDrv(200))
        assertEquals(100, KernelParsers.ulevelToPercent(128))
        assertEquals(128, KernelParsers.percentToUlevel(100))
        assertEquals(64, KernelParsers.percentToUlevel(50))
        assertEquals(100, KernelParsers.gainToPercent(128))
        assertEquals(128, KernelParsers.percentToGain(100))

        // AW8624 driver glob must take priority ahead of generic /sys/class/leds/vibrator
        assertTrue(KernelPaths.HAPTIC_CANDIDATES.first().contains("aw8624_haptic"))
        assertEquals("/sys/class/leds/vibrator", KernelPaths.HAPTIC_CANDIDATES.last())

        // Built-in presets stay strictly within AW8624 hardware limits
        assertTrue(VibrationPreset.BUILT_IN.size >= 6)
        for (p in VibrationPreset.BUILT_IN) {
            assertTrue("Preset ${p.id} ulevel out of range", p.ulevel in 0..128)
            assertTrue("Preset ${p.id} gain out of range", p.gain in 0..255)
            assertTrue("Preset ${p.id} brake out of range", p.contNumBrk in 0..7)
            assertTrue("Preset ${p.id} contDrvLvl out of range", p.contDrvLvl in 20..127)
            assertTrue("Preset ${p.id} contDrvLvlOv out of range", p.contDrvLvlOv in 20..127)
        }

        // JSON persistence roundtrip for VibrationConfig & DisplayConfig
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val vibCfg = VibrationConfig(
            hasCustomSaved = true,
            savedAtMs = 1_760_000_000_000L,
            applyOnBoot = true,
            autoReapplyOnDrift = true,
            activePresetId = "crisp_snappy",
            ulevel = 115,
            gain = 148,
            ramVbatComp = true,
            contDrvLvl = 110,
            contDrvLvlOv = 115,
            contNumBrk = 6,
            motorProtectEnabled = false,
            waveformIndex = 2,
            activateMode = 0,
            system = SystemVibrationState(true, true, true, 3, 2, 3, 2, 1, 2)
        )
        assertEquals(vibCfg, json.decodeFromString<VibrationConfig>(json.encodeToString(vibCfg)))

        val dispCfg = DisplayConfig(
            hasCustomSaved = true,
            savedAtMs = 1_760_000_000_000L,
            applyOnBoot = false,
            kcalRed = 250,
            kcalGreen = 248,
            kcalBlue = 240,
            kcalSat = 265
        )
        assertEquals(dispCfg, json.decodeFromString<DisplayConfig>(json.encodeToString(dispCfg)))
    }

    @Test
    fun batteryProV2_parsersPathsAndIdleStatesWorkCorrectly() {
        // Kernel module_param bool parsing (Y/N/1/0)
        assertTrue(KernelParsers.parseKernelBool("Y", false))
        assertTrue(KernelParsers.parseKernelBool("1", false))
        assertFalse(KernelParsers.parseKernelBool("N", true))
        assertFalse(KernelParsers.parseKernelBool("0", true))
        assertTrue(KernelParsers.parseKernelBool("", true))

        // CPU0 cpuidle C-state parsing
        val states = KernelParsers.parseCpuIdleStates(
            listOf(
                "2|c3|Standalone Power Collapse|4500|120000000",
                "0|wfi|Clock Gating|90000|8000000",
                "1|c2|Retention|1200|15000000"
            )
        )
        assertEquals(3, states.size)
        assertEquals(0, states[0].index)
        assertEquals("c3", states[2].name)
        assertEquals(4500L, states[2].usageCount)
        assertEquals(120000000L, states[2].timeUs)

        // Verify BatteryPro V2 sysfs paths
        assertEquals("/sys/module/lpm_levels/parameters/sleep_disabled", KernelPaths.LPM_SLEEP_DISABLED)
        assertEquals("/sys/module/adreno_idler/parameters/adreno_idler_active", KernelPaths.ADRENO_IDLER_ACTIVE)
        assertEquals("/proc/sys/vm/stat_interval", KernelPaths.VM_STAT_INTERVAL)
        assertEquals("/proc/sys/vm/dirty_writeback_centisecs", KernelPaths.VM_DIRTY_WRITEBACK)
        assertEquals("/sys/block/sda/queue/scheduler", KernelPaths.SDA_SCHEDULER)
    }

    @Test
    fun fastChargePro_chargingTruthParserClampingAndConfigRoundtrip() {
        // Unsupported kernel returns supported=false cleanly
        assertFalse(KernelParsers.parseChargingTruthStatus(emptyList()).supported)
        assertFalse(KernelParsers.parseChargingTruthStatus(listOf("unrelated=1")).supported)

        // Full Max Turbo Stage 1 bulk 33W PPS parse
        val turbo = KernelParsers.parseChargingTruthStatus(
            listOf(
                "mode=2",
                "true_chg=1",
                "usb_fc=1",
                "custom_fcc_ma=0",
                "soft_temp_c=48",
                "crit_temp_c=49",
                "usb_present=1",
                "guard_state=OK",
                "stage=STAGE1_BULK",
                "board_max_fcc_ma=5900",
                "eff_fcc_ma=5900",
                "fcc_voter=BATT_PROFILE_VOTER",
                "eff_icl_ma=3000",
                "icl_voter=PD_VOTER",
                "eff_fv_mv=4480",
                "fv_voter=BATT_PROFILE_VOTER",
                "cp_en=1",
                "cp_voter=NONE",
                "vbus_mv=9600",
                "ibus_ma=2800",
                "vbat_mv=4180",
                "ibat_ma=-5400",
                "raw_soc=62",
                "msoc=62",
                "cc_soc=61",
                "iterm_ma=220",
                "real_type=USB_PD",
                "pd_verifed=0",
                "ffc_active=1"
            )
        )
        assertTrue(turbo.supported)
        assertEquals(2, turbo.mode)
        assertTrue(turbo.trueChargeEnabled)
        assertTrue(turbo.usbFastCharge)
        assertEquals(48, turbo.softTempC)
        assertEquals(49, turbo.critTempC)
        assertEquals("OK", turbo.guardState)
        assertEquals("STAGE1_BULK", turbo.stage)
        assertEquals(5900, turbo.effFccMa)
        assertEquals("BATT_PROFILE_VOTER", turbo.fccVoter)
        assertTrue(turbo.cpEnabled)
        assertEquals(26.88f, turbo.inputPowerW, 0.05f)
        assertEquals(62, turbo.rawSoc)
        assertEquals(61, turbo.ccSoc)
        assertEquals(220, turbo.itermMa)
        assertEquals("USB_PD", turbo.realType)
        assertFalse(turbo.pdVerified)
        assertTrue(turbo.ffcActive)

        // Stage 2 True-CV saturation & safety clamping on out-of-range inputs
        val cv = KernelParsers.parseChargingTruthStatus(
            listOf(
                "mode=99",
                "true_chg=1",
                "soft_temp_c=60",
                "crit_temp_c=80",
                "guard_state=SOFT_THERM",
                "stage=STAGE2_TRUE_CV",
                "eff_fv_mv=4450",
                "fv_voter=OBSIDIAN_TRUE_CV_VOTER",
                "cp_en=0",
                "iterm_ma=-220"
            )
        )
        assertTrue(cv.supported)
        assertEquals(2, cv.mode)
        assertEquals(48, cv.softTempC)
        assertEquals(50, cv.critTempC)
        assertEquals("SOFT_THERM", cv.guardState)
        assertEquals("STAGE2_TRUE_CV", cv.stage)
        assertEquals(4450, cv.effFvMv)
        assertFalse(cv.cpEnabled)
        assertEquals(220, cv.itermMa)

        // Obsidian v5 OV_CLAMP, charge_done, BMS SOH/ESR, and PMIC reset reason
        val v5 = KernelParsers.parseChargingTruthStatus(
            listOf(
                "mode=0",
                "true_chg=1",
                "guard_state=OV_CLAMP",
                "stage=STAGE2_TRUE_CV",
                "charge_done=1",
                "bms_soh=75",
                "bms_res_uohm=173000",
                "pon_reason=0x01: Hard Reset",
                "poff_reason=0x0002: PS_HOLD",
                "boot_type=cold"
            )
        )
        assertEquals(45, v5.softTempC)
        assertEquals(47, v5.critTempC)
        assertEquals("OV_CLAMP", v5.guardState)
        assertTrue(v5.chargeDone)
        assertEquals(75, v5.bmsSohPct)
        assertEquals(173, v5.bmsResistanceMohm)
        assertEquals("0x01: Hard Reset", v5.ponReason)
        assertEquals("0x0002: PS_HOLD", v5.poffReason)
        assertEquals("cold", v5.bootType)

        // Verify sysfs path constants & JSON persistence roundtrip
        assertEquals("/sys/kernel/obsidian_chg/fast_charge_mode", KernelPaths.OBSIDIAN_CHG_MODE)
        assertEquals("/sys/kernel/obsidian_chg/true_charge_enabled", KernelPaths.OBSIDIAN_CHG_TRUE_CHARGE)
        assertEquals("/sys/kernel/obsidian_chg/status", KernelPaths.OBSIDIAN_CHG_STATUS)

        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val cfg = FastChargeConfig(
            mode = 2,
            trueChargeEnabled = true,
            usbFastCharge = true,
            customFccMa = 3600,
            critTempC = 49,
            applyOnBoot = true,
            hasCustomSaved = true
        )
        assertEquals(cfg, json.decodeFromString<FastChargeConfig>(json.encodeToString(cfg)))
    }
}

package com.abdoelbanaa.obsidianstudio

import com.abdoelbanaa.obsidianstudio.core.analytics.BatteryAnalyticsEngine
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.kernel.WakelockCatalog
import com.abdoelbanaa.obsidianstudio.core.model.*
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import com.abdoelbanaa.obsidianstudio.ui.components.ActionToastClassifier
import com.abdoelbanaa.obsidianstudio.ui.components.ActionToastPhase
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ObsidianWakelockUnitTest {

    @Test
    fun strictSafety_protectsAllFastChargeProAndCoreSystemWakeupSources() {
        val mustProtect = listOf(
            // Core system / display / input / RTC
            "PowerManagerService.Display",
            "PowerManagerService.Broadcasts",
            "PowerManagerService.WakeLocks",
            "KeyEvents",
            "gpio-keys",
            "qpnp_pon",
            "autosleep",
            "eventpoll",
            "alarmtimer",
            "rtc0",
            "deleted",
            // Obsidian FastChargePro (obsidian_chg) / PM6150 / USB-PD wakeup sources
            "qcom-step-chg",
            "qcom-battery",
            "qcom-chargepump",
            "charge_pump_master",
            "CHG_PLCY_CP_WL",
            "CHG_PLCY_STD_PD_WL",
            "CHG_PLCY_QC3_WL",
            "battery",
            "usb",
            "qpnp_fg",
            "bms",
            "chg_wake_lock",
            "usbpd0",
            "usbpd1",
            "c440000.qcom,spmi:qcom,pm6150@0:qcom,qpnp-smb5",
            "c440000.qcom,spmi:qcom,pm6150@2:qcom,qpnp-qg",
            "a8c000.i2c:qcom,smb1396@34:qcom,div2_cp",
            "2-0034.smb1398",
            "pm6150_charger",
            "obsidian_chg_ws"
        )
        for (name in mustProtect) {
            assertTrue("Expected critical protection for '$name'", WakelockCatalog.isKernelProtectedCritical(name))
            assertEquals("Expected CRITICAL risk for '$name'", WakelockRisk.CRITICAL, WakelockCatalog.describe(name).risk)
        }

        // Known pure background-noise locks must stay SAFE and never trip strict_safety or Wi-Fi data-path warnings
        val safeLocks = listOf(
            "wlan_extscan_wl",
            "wlan_pno_wl",
            "wlan_tdls",
            "hal_bluetooth_lock",
            "DIAG_WS"
        )
        for (name in safeLocks) {
            assertFalse("Unexpected critical flag on '$name'", WakelockCatalog.isKernelProtectedCritical(name))
            assertFalse("Pure standby noise '$name' should not be flagged as Wi-Fi data path", WakelockCatalog.isWifiDataPathLock(name))
            assertEquals(WakelockRisk.SAFE, WakelockCatalog.describe(name).risk)
        }

        // Active Wi-Fi / Netlink / IPA data-path locks must be flagged as MODERATE + Wi-Fi data-path (not critical)
        val wifiDataLocks = listOf("qcom_rx_wakelock", "wlan_wow_wl", "pmo_wow_wl", "wlan_ipa", "NETLINK", "IPA_WS")
        for (name in wifiDataLocks) {
            assertFalse("Unexpected critical flag on '$name'", WakelockCatalog.isKernelProtectedCritical(name))
            assertTrue("Expected Wi-Fi data-path warning on '$name'", WakelockCatalog.isWifiDataPathLock(name))
            assertEquals(WakelockRisk.MODERATE, WakelockCatalog.describe(name).risk)
        }

        // Prefix wildcards must NEVER bypass strict_safety on concrete critical sources
        val aggressiveRules = listOf("qcom*", "usb*", "PowerManager*", "wlan_wow*")
        assertFalse(KernelParsers.matchesAnyWakelockRule("qcom-step-chg", aggressiveRules, strictSafety = true))
        assertFalse(KernelParsers.matchesAnyWakelockRule("qcom-battery", aggressiveRules, strictSafety = true))
        assertFalse(KernelParsers.matchesAnyWakelockRule("usbpd0", aggressiveRules, strictSafety = true))
        assertFalse(KernelParsers.matchesAnyWakelockRule("PowerManagerService.Display", aggressiveRules, strictSafety = true))
        assertTrue(KernelParsers.matchesAnyWakelockRule("qcom_rx_wakelock", aggressiveRules, strictSafety = true))
        assertTrue(KernelParsers.matchesAnyWakelockRule("wlan_wow_wl", aggressiveRules, strictSafety = true))
    }

    @Test
    fun builtInPresets_neverBlockCriticalOrFastChargeSources() {
        assertEquals(5, WakelockPowerPreset.BUILT_IN.size)
        for (preset in WakelockPowerPreset.BUILT_IN) {
            assertTrue("Preset ${preset.id} must keep strictSafety=true", preset.strictSafety)
            assertFalse("Preset ${preset.id} must NEVER include qcom-step-chg", "qcom-step-chg" in preset.blockedWakelocks)
            for (rule in preset.blockedWakelocks) {
                assertNotNull("Invalid rule '$rule' in preset ${preset.id}", KernelParsers.sanitizeWakelockRule(rule))
                assertFalse(
                    "Preset ${preset.id} contains CRITICAL rule '$rule'",
                    WakelockCatalog.isKernelProtectedCritical(rule)
                )
            }
        }
        // BatteryPro Safe must NEVER block Wi-Fi/Netlink/IPA data-path locks or override stock Doze
        val safePreset = WakelockPowerPreset.BUILT_IN.first { it.id == "batterypro_safe" }
        assertTrue(safePreset.blockedWakelocks.none { WakelockCatalog.isWifiDataPathLock(it) })
        assertEquals("stock", safePreset.dozePresetId)
        assertTrue(safePreset.customDozeConstants.isEmpty())
        assertTrue("com.whatsapp" in WakelockCatalog.INSTANT_MESSAGING_PACKAGES)
    }

    @Test
    fun semicolonRules_sanitizeDedupeAndWildcardValidation() {
        assertNull(KernelParsers.sanitizeWakelockRule(""))
        assertNull(KernelParsers.sanitizeWakelockRule("*"))
        assertNull(KernelParsers.sanitizeWakelockRule("ab*")) // < 3 prefix chars rejected
        assertNull(KernelParsers.sanitizeWakelockRule("bad\$cmd"))
        assertEquals("wlan_wow*", KernelParsers.sanitizeWakelockRule("  wlan_wow*  "))

        val parsed = KernelParsers.parseSemicolonRuleList("qcom_rx_wakelock; IPA_WS ; qcom_rx_wakelock; *; wlan_wow*; ;NETLINK")
        assertEquals(listOf("qcom_rx_wakelock", "IPA_WS", "wlan_wow*", "NETLINK"), parsed)

        val formattedStrict = KernelParsers.formatSemicolonRuleList(
            listOf("qcom_rx_wakelock", "qcom-step-chg", "usbpd0", "PowerManagerService.Display", "IPA_WS", "IPA_WS"),
            strictSafety = true
        )
        assertEquals("qcom_rx_wakelock;IPA_WS", formattedStrict)
    }

    @Test
    fun parseWakeupClassLines_andDebugfsFallback_andBlockerStats() {
        val classLines = listOf(
            "qcom_rx_wakelock|120|300|45|10|0|18500|420|999999|12400|1|87",
            "PowerManagerService.WakeLocks|80|95|5|0|1500|64000|8000|1000500|50000|0|0",
            "custom_user_wl|4|4|1|0|250|1200|600|1000200|900||0"
        )
        val entries = KernelParsers.parseWakeupClassLines(
            lines = classLines,
            userspaceLocks = setOf("custom_user_wl"),
            blockedRuleSet = listOf("custom_user_wl"),
            blockerEnabled = true,
            strictSafety = true
        )
        assertEquals(3, entries.size)
        val rx = entries[0]
        assertEquals("qcom_rx_wakelock", rx.name)
        assertEquals(120L, rx.activeCount)
        assertEquals(300L, rx.eventCount)
        assertEquals(45L, rx.wakeupCount)
        assertEquals(10L, rx.expireCount)
        assertEquals(0L, rx.activeTimeMs)
        assertFalse(rx.isActiveNow)
        assertEquals(18500L, rx.totalTimeMs)
        assertEquals(420L, rx.maxTimeMs)
        assertEquals(12400L, rx.preventSuspendTimeMs)
        assertTrue(rx.blocked)
        assertEquals(87L, rx.blockedCount)

        assertTrue(entries[1].isActiveNow)
        assertTrue(entries[2].isUserspace)
        assertTrue(entries[2].blocked) // fallback rule match when kernel `blocked` column empty

        // Debugfs fallback parser
        val dbg = KernelParsers.parseWakeupSources(
            listOf(
                "name\tactive_count\tevent_count\twakeup_count\texpire_count\tactive_since\ttotal_time\tmax_time\tlast_change\tprevent_suspend_time",
                "IPA_WS\t55\t70\t12\t3\t0\t9000\t500\t50000\t7500",
                "NETLINK\t200\t220\t30\t0\t10\t4000\t100\t50100\t1200"
            )
        )
        assertEquals(2, dbg.size)
        assertEquals("IPA_WS", dbg[0].name) // higher prevent_suspend_time sorted first
        assertEquals(7500L, dbg[0].preventSuspendTimeMs)

        // Blocker stats parser
        val stats = KernelParsers.parseBlockerStats(
            listOf(
                "version=1.1.0-obsidian-2.0",
                "enabled=1",
                "strict_safety=1",
                "active_rules=2",
                "rejected_critical=1",
                "total_blocked_events=1420",
                "rule|qcom_rx_wakelock",
                "rule|wlan_wow*"
            )
        )
        assertEquals("1.1.0-obsidian-2.0", stats.version)
        assertTrue(stats.enabled)
        assertTrue(stats.strictSafety)
        assertEquals(2, stats.activeRules)
        assertEquals(1, stats.rejectedCritical)
        assertEquals(1420L, stats.totalBlockedEvents)
        assertEquals(listOf("qcom_rx_wakelock", "wlan_wow*"), stats.rules)

        // last_suspend_time parser
        val (overhead, sleep) = KernelParsers.parseLastSuspendTime("0.245000000 1842.500000000")
        assertEquals(0.245, overhead, 0.001)
        assertEquals(1842.5, sleep, 0.001)
    }

    @Test
    fun computeWakelockDeltas_handlesNormalNewAndResetCounters() {
        val baseline = WakelockBaselineSnapshot(
            capturedAtMs = 1_760_000_000_000L,
            uptimeMs = 1_000_000L,
            deepSleepMs = 400_000L,
            batteryPct = 85,
            totalBlockedEvents = 50L,
            entries = mapOf(
                "IPA_WS" to WakelockBaselineCounter(
                    activeCount = 100, eventCount = 150, wakeupCount = 20, expireCount = 5,
                    totalTimeMs = 10_000, preventSuspendTimeMs = 8_000, blockedCount = 40
                ),
                "reset_src" to WakelockBaselineCounter(
                    activeCount = 50, totalTimeMs = 5_000, blockedCount = 100
                )
            )
        )
        val live = listOf(
            WakelockEntry("IPA_WS", activeCount = 112, eventCount = 170, wakeupCount = 23, expireCount = 6, totalTimeMs = 12_500, preventSuspendTimeMs = 9_200, blockedCount = 65),
            WakelockEntry("reset_src", activeCount = 3, totalTimeMs = 400, blockedCount = 4), // counter reset / reboot
            WakelockEntry("brand_new", activeCount = 7, totalTimeMs = 900, preventSuspendTimeMs = 700)
        )
        val deltas = KernelParsers.computeWakelockDeltas(live, baseline)
        assertEquals(12L, deltas[0].activeCount)
        assertEquals(2500L, deltas[0].totalTimeMs)
        assertEquals(1200L, deltas[0].preventSuspendTimeMs)
        assertEquals(25L, deltas[0].blockedCount)
        // Reset source falls back to live non-negative counter
        assertEquals(3L, deltas[1].activeCount)
        assertEquals(4L, deltas[1].blockedCount)
        // Unseen source keeps live values
        assertEquals(7L, deltas[2].activeCount)
        assertEquals(700L, deltas[2].preventSuspendTimeMs)
    }

    @Test
    fun parseAndroidDoze_partialWakelocks_alarms_andJsonRoundtrip() {
        val doze = KernelParsers.parseDumpsysDeviceIdle(
            lines = listOf(
                "  mDeepEnabled=true",
                "  mLightEnabled=true",
                "  mState=IDLE",
                "  mLightState=ACTIVE"
            ),
            constantsRaw = "inactive_to=300000,sensing_to=0",
            whitelistLines = listOf(
                "system,com.android.providers.downloads,10042",
                "user,org.telegram.messenger,10211",
                "user,com.whatsapp,10205"
            )
        )
        assertTrue(doze.supported)
        assertTrue(doze.deepEnabled)
        assertEquals("IDLE", doze.deepState)
        assertEquals("ACTIVE", doze.lightState)
        assertEquals("inactive_to=300000,sensing_to=0", doze.deviceIdleConstants)
        assertEquals(listOf("com.whatsapp", "org.telegram.messenger"), doze.whitelistedPackages)

        val partials = KernelParsers.parseDumpsysPartialWakelocks(
            listOf(
                "  PARTIAL_WAKE_LOCK              '*alarm*' ACQ=-1s234ms (uid=1000, pid=1420, pkg=android)",
                "  PARTIAL_WAKE_LOCK              'GCM_CONN' ACQ=-12s (uid=10123, pid=3210, pkg=com.google.android.gms)"
            )
        )
        assertEquals(2, partials.size)
        assertEquals("*alarm*", partials[0].tag)
        assertEquals("android", partials[0].packageName)
        assertEquals("GCM_CONN", partials[1].tag)
        assertEquals(10123, partials[1].uid)

        val alarms = KernelParsers.parseDumpsysTopAlarms(
            listOf(
                "  u0a123:com.google.android.gms +1m12s345ms running, 84 wakeups:",
                "  u0a205:com.whatsapp +9s100ms running, 19 wakeups:"
            )
        )
        assertEquals(2, alarms.size)
        assertEquals("com.google.android.gms", alarms[0].packageName)
        assertEquals(84L, alarms[0].wakeups)

        // JSON persistence roundtrip
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val cfg = WakelockPowerConfig(
            hasCustomSaved = true,
            savedAtMs = 1_760_000_000_000L,
            applyOnBoot = true,
            autoReapplyOnDrift = true,
            activePresetId = "batterypro_safe",
            blockerEnabled = true,
            strictSafety = true,
            blockedWakelocks = listOf("qcom_rx_wakelock", "NETLINK"),
            dozePresetId = "quick_balanced",
            appPowerRules = mapOf(
                "com.example.noisy" to AppPowerRule("com.example.noisy", "Noisy", false, wakeLockAllowed = false, standbyBucket = "rare")
            )
        )
        assertEquals(cfg, json.decodeFromString<WakelockPowerConfig>(json.encodeToString(cfg)))
        assertEquals("/sys/class/misc/boeffla_wakelock_blocker/wakelock_blocker", KernelPaths.BOEFFLA_WL_LIST)
        assertEquals("/sys/kernel/wakeup_reasons/last_resume_reason", KernelPaths.LAST_RESUME_REASON)
        assertEquals("/sys/module/workqueue/parameters/power_efficient", KernelPaths.WQ_POWER_EFFICIENT)
    }

    @Test
    fun joyeuseAuditFixes_virtualSocZoneFiltered_andIdleCurrentExcludesChargingSpikes() {
        // Qualcomm virtual state-of-charge zone `soc` reports battery % (98 -> 98.0°C fake!)
        assertFalse(KernelParsers.isRealTemperatureZone("soc", 98.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("SOC", 45.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("pm6150-soc", 85.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("batt_soc", 70.0f))
        assertFalse(KernelParsers.isRealTemperatureZone("capacity", 90.0f))
        assertTrue(KernelParsers.isRealTemperatureZone("cpu-1-0-usr", 52.7f))
        assertTrue(KernelParsers.isRealTemperatureZone("quiet-therm-usr", 40.2f))
        assertTrue(KernelParsers.isRealTemperatureZone("battery", 34.2f))

        // Joyeuse NFC 0-0028 and OTG catalog metadata
        assertEquals(WakelockCategory.SENSORS, WakelockCatalog.describe("0-0028").category)
        assertEquals(WakelockCategory.POWER_CHARGING, WakelockCatalog.describe("otg_default").category)

        // Idle discharge current average must ignore positive charging/Full/Bypass currents and >1500mA unplug glitches
        val t0 = 1_760_000_000_000L
        val samples = listOf(
            TelemetrySample(1, t0, 98, -40, 4400, 33f, 5f, 0f, 35f, screenOn = false, charging = false),
            TelemetrySample(2, t0 + 300_000L, 98, +3200, 4450, 34f, 5f, 0f, 36f, screenOn = false, charging = false), // stale positive Full/unplug reading
            TelemetrySample(3, t0 + 600_000L, 98, -2800, 4390, 34f, 5f, 0f, 36f, screenOn = false, charging = false), // glitch with 0% drop
            TelemetrySample(4, t0 + 900_000L, 97, -60, 4380, 33f, 4f, 0f, 35f, screenOn = false, charging = false)
        )
        val sum = BatteryAnalyticsEngine.computeSummary(samples, 85f, emptyList())
        assertEquals(60, sum.avgIdleCurrentMa)
    }

    @Test
    fun actionToastClassifier_classifiesMessages_delays_andFormatsElapsed() {
        assertEquals(ActionToastPhase.ERROR, ActionToastClassifier.classifyLegacyMessage("Write failed: /sys/foo"))
        assertEquals(ActionToastPhase.ERROR, ActionToastClassifier.classifyLegacyMessage("Root denied"))
        assertEquals(ActionToastPhase.ERROR, ActionToastClassifier.classifyLegacyMessage("Invalid JSON payload"))
        assertEquals(ActionToastPhase.ERROR, ActionToastClassifier.classifyLegacyMessage("فشل تعديل العقدة"))

        assertEquals(ActionToastPhase.WARNING, ActionToastClassifier.classifyLegacyMessage("Protected by strict_safety"))
        assertEquals(ActionToastPhase.WARNING, ActionToastClassifier.classifyLegacyMessage("Saved locally (kernel blocker unavailable)"))
        assertEquals(ActionToastPhase.WARNING, ActionToastClassifier.classifyLegacyMessage("Unplug charger for accurate test"))
        assertEquals(ActionToastPhase.WARNING, ActionToastClassifier.classifyLegacyMessage("تحذير: القفل محمي"))

        assertEquals(ActionToastPhase.SUCCESS, ActionToastClassifier.classifyLegacyMessage("Profile JSON copied to clipboard"))
        assertEquals(ActionToastPhase.SUCCESS, ActionToastClassifier.classifyLegacyMessage("policy0 -> schedutil"))

        assertEquals(Long.MAX_VALUE, ActionToastClassifier.dismissDelayMs(ActionToastPhase.LOADING))
        assertTrue(ActionToastClassifier.dismissDelayMs(ActionToastPhase.SUCCESS) < ActionToastClassifier.dismissDelayMs(ActionToastPhase.WARNING))
        assertTrue(ActionToastClassifier.dismissDelayMs(ActionToastPhase.WARNING) < ActionToastClassifier.dismissDelayMs(ActionToastPhase.ERROR))

        assertEquals("", ActionToastClassifier.formatElapsed(null))
        assertEquals("", ActionToastClassifier.formatElapsed(-5L))
        assertEquals("12ms", ActionToastClassifier.formatElapsed(12L))
        assertEquals("999ms", ActionToastClassifier.formatElapsed(999L))
        assertEquals("1.5s", ActionToastClassifier.formatElapsed(1500L))
    }

    @Test
    fun duplicateWakeupSourceNames_netlinkMergedCleanlyWithUniqueKeys() {
        // Real Linux /sys/class/wakeup exposes multiple instances named NETLINK / eventpoll
        val classEntries = KernelParsers.parseWakeupClassLines(
            listOf(
                "NETLINK|10|20|3|1|50|1000|200|5000|400|0|2",
                "IPA_WS|5|5|1|0|0|300|100|4000|250|0|0",
                "NETLINK|15|30|4|2|120|2500|600|9000|900|1|8"
            )
        )
        assertEquals(2, classEntries.size)
        assertEquals(classEntries.size, classEntries.map { it.name }.toSet().size)
        val nl = classEntries.first { it.name == "NETLINK" }
        assertEquals(25L, nl.activeCount)
        assertEquals(50L, nl.eventCount)
        assertEquals(7L, nl.wakeupCount)
        assertEquals(3L, nl.expireCount)
        assertEquals(120L, nl.activeTimeMs) // max concurrent active hold
        assertEquals(3500L, nl.totalTimeMs)
        assertEquals(600L, nl.maxTimeMs)
        assertEquals(9000L, nl.lastChangeMs)
        assertEquals(1300L, nl.preventSuspendTimeMs)
        assertTrue(nl.blocked)
        assertEquals(10L, nl.blockedCount)

        // Debugfs fallback also merges duplicate names before sorting
        val dbgEntries = KernelParsers.parseWakeupSources(
            listOf(
                "name\tactive_count\tevent_count\twakeup_count\texpire_count\tactive_since\ttotal_time\tmax_time\tlast_change\tprevent_suspend_time",
                "NETLINK\t10\t12\t2\t0\t0\t1000\t100\t1000\t500",
                "IPA_WS\t5\t5\t1\t0\t0\t800\t80\t900\t700",
                "NETLINK\t20\t22\t3\t1\t40\t1500\t300\t2000\t600"
            )
        )
        assertEquals(2, dbgEntries.size)
        assertEquals("NETLINK", dbgEntries[0].name) // merged 500 + 600 = 1100 > IPA_WS 700
        assertEquals(30L, dbgEntries[0].activeCount)
        assertEquals(2500L, dbgEntries[0].totalTimeMs)
        assertEquals(1100L, dbgEntries[0].preventSuspendTimeMs)
    }

    @Test
    fun rootShellWrapNoStdin_isolatesSubprocessesFromLibsuPipe() {
        assertEquals(":", RootShell.wrapNoStdin(arrayOf("", "   ")))
        val single = RootShell.wrapNoStdin(arrayOf("id -u"))
        assertEquals("{\nid -u\n} </dev/null", single)
        val multiWithComment = RootShell.wrapNoStdin(arrayOf("dumpsys deviceidle", "# trailing comment"))
        assertEquals("{\ndumpsys deviceidle\n# trailing comment\n} </dev/null", multiWithComment)
    }
}

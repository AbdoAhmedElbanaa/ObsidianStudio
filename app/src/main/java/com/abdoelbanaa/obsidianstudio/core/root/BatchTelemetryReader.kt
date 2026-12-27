package com.abdoelbanaa.obsidianstudio.core.root

import android.os.SystemClock
import com.abdoelbanaa.obsidianstudio.core.kernel.CpuStatTick
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelParsers
import com.abdoelbanaa.obsidianstudio.core.model.CoreTelemetry
import com.abdoelbanaa.obsidianstudio.core.model.HardwareSnapshot
import com.abdoelbanaa.obsidianstudio.core.model.ThermalZoneInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BatchTelemetryReader {

    private var prevCpuTicks: Map<Int, CpuStatTick> = emptyMap()
    private var prevNetBytes: Pair<Long, Long>? = null
    private var prevNetTimeMs: Long = 0L

    private var cachedKernelVersion: String = ""
    private var cachedKsu: Boolean = false
    private var cachedSusfs: Boolean = false
    private var cachedNomount: Boolean = false
    private var staticProbedWithRoot: Boolean = false
    private var staticProbedOnce: Boolean = false

    fun invalidateStaticCache() {
        staticProbedWithRoot = false
        staticProbedOnce = false
    }

    suspend fun sample(): HardwareSnapshot = withContext(Dispatchers.IO) {
        val rootOk = RootShell.rootGranted.value || RootShell.probeRoot(forceReconnect = false)

        if (!staticProbedOnce || (rootOk && !staticProbedWithRoot)) {
            probeStaticFlags(rootOk)
        }

        // Uses mksh/POSIX builtin `read -r` for single-line sysfs nodes (~8 forks total vs ~170 forks previously!)
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===STAT==="
            head -n 10 /proc/stat 2>/dev/null
            echo "===CPUS==="
            for c in 0 1 2 3 4 5 6 7; do
                rd "/sys/devices/system/cpu/cpu${'$'}c/online"; on="${'$'}{V:-1}"
                rd "/sys/devices/system/cpu/cpu${'$'}c/cpufreq/scaling_cur_freq"; cur="${'$'}V"
                [ -z "${'$'}cur" ] && { rd "/sys/devices/system/cpu/cpu${'$'}c/cpufreq/cpuinfo_cur_freq"; cur="${'$'}V"; }
                rd "/sys/devices/system/cpu/cpu${'$'}c/cpufreq/scaling_max_freq"; mx="${'$'}V"
                [ -z "${'$'}mx" ] && { rd "/sys/devices/system/cpu/cpu${'$'}c/cpufreq/cpuinfo_max_freq"; mx="${'$'}V"; }
                echo "${'$'}c:${'$'}on:${'$'}{cur:-0}:${'$'}{mx:-0}"
            done
            echo "===GOVS==="
            for p in 0 6; do
                rd "/sys/devices/system/cpu/cpufreq/policy${'$'}p/scaling_governor"
                [ -z "${'$'}V" ] && rd "/sys/devices/system/cpu/cpu${'$'}p/cpufreq/scaling_governor"
                echo "p${'$'}{p}_gov=${'$'}V"
                rd "/sys/devices/system/cpu/cpufreq/policy${'$'}p/scaling_cur_freq"
                [ -z "${'$'}V" ] && rd "/sys/devices/system/cpu/cpu${'$'}p/cpufreq/scaling_cur_freq"
                echo "p${'$'}{p}_cur=${'$'}V"
                rd "/sys/devices/system/cpu/cpufreq/policy${'$'}p/scaling_max_freq"
                [ -z "${'$'}V" ] && rd "/sys/devices/system/cpu/cpu${'$'}p/cpufreq/scaling_max_freq"
                echo "p${'$'}{p}_max=${'$'}V"
            done
            echo "===GPU==="
            rd "/sys/class/kgsl/kgsl-3d0/clock_mhz"; echo "mhz=${'$'}V"
            rd "/sys/class/kgsl/kgsl-3d0/gpuclk"; echo "gpuclk=${'$'}V"
            rd "/sys/class/kgsl/kgsl-3d0/max_clock_mhz"; echo "max_mhz=${'$'}V"
            rd "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"; echo "busy=${'$'}V"
            rd "/sys/class/kgsl/kgsl-3d0/temp"; echo "temp=${'$'}V"
            rd "/sys/class/kgsl/kgsl-3d0/devfreq/governor"; echo "gov=${'$'}V"
            rd "/sys/module/adreno_idler/parameters/adreno_idler_active"; echo "idler=${'$'}V"
            rd "/sys/module/lpm_levels/parameters/sleep_disabled"; echo "lpm_dis=${'$'}V"
            echo "===MEM==="
            grep -E "^(MemTotal|MemFree|MemAvailable|Buffers|Cached|SwapTotal|SwapFree):" /proc/meminfo 2>/dev/null
            echo "===ZRAM==="
            rd "/sys/block/zram0/disksize"; echo "disk=${'$'}V"
            rd "/sys/block/zram0/comp_algorithm"; echo "algo=${'$'}V"
            rd "/sys/block/zram0/mm_stat"; echo "mm=${'$'}V"
            rd "/sys/kernel/mm/lru_gen/enabled"; echo "mglru=${'$'}V"
            echo "===PSI_CPU==="
            cat /proc/pressure/cpu 2>/dev/null
            echo "===PSI_MEM==="
            cat /proc/pressure/memory 2>/dev/null
            echo "===PSI_IO==="
            cat /proc/pressure/io 2>/dev/null
            echo "===BAT==="
            for k in capacity status health temp voltage_now current_now cycle_count charge_full charge_full_design battery_charging_enabled charging_enabled input_suspend constant_charge_current_max; do
                rd "/sys/class/power_supply/battery/${'$'}k"
                [ -z "${'$'}V" ] && rd "/sys/class/power_supply/bms/${'$'}k"
                echo "${'$'}k=${'$'}V"
            done
            rd "/sys/class/power_supply/usb/real_type"
            [ -z "${'$'}V" ] && rd "/sys/class/power_supply/usb/type"
            echo "usb_type=${'$'}V"
            echo "===OBSIDIAN_CHG==="
            [ -r /sys/kernel/obsidian_chg/status ] && cat /sys/kernel/obsidian_chg/status 2>/dev/null
            PMIC_PON="/sys/devices/platform/soc/c440000.qcom,spmi/spmi-0/spmi0-00/c440000.qcom,spmi:qcom,pm6150@0:qcom,power-on@800"
            [ -r "${'$'}PMIC_PON/pon_reason" ] && { rd "${'$'}PMIC_PON/pon_reason"; echo "pon_reason=${'$'}V"; }
            [ -r "${'$'}PMIC_PON/poff_reason" ] && { rd "${'$'}PMIC_PON/poff_reason"; echo "poff_reason=${'$'}V"; }
            [ -r "${'$'}PMIC_PON/boot_type" ] && { rd "${'$'}PMIC_PON/boot_type"; echo "boot_type=${'$'}V"; }
            [ -r /sys/class/power_supply/bms/soh ] && { rd /sys/class/power_supply/bms/soh; echo "bms_soh=${'$'}V"; }
            [ -r /sys/class/power_supply/bms/resistance ] && { rd /sys/class/power_supply/bms/resistance; echo "bms_res_uohm=${'$'}V"; }
            echo "===WLBLOCK==="
            if [ -d /sys/class/misc/boeffla_wakelock_blocker ]; then
                echo "ok=1"
                rd "/sys/class/misc/boeffla_wakelock_blocker/enabled"; echo "en=${'$'}{V:-1}"
                rd "/sys/class/misc/boeffla_wakelock_blocker/wakelock_blocker"; echo "list=${'$'}V"
                if [ -r /sys/class/misc/boeffla_wakelock_blocker/stats ]; then
                    while IFS= read -r wline; do
                        case "${'$'}wline" in
                            active_rules=*|total_blocked_events=*) echo "${'$'}wline" ;;
                        esac
                    done < /sys/class/misc/boeffla_wakelock_blocker/stats
                fi
            fi
            echo "===THERM==="
            for z in /sys/class/thermal/thermal_zone*; do
                [ -d "${'$'}z" ] || continue
                rd "${'$'}z/type"; t="${'$'}V"
                rd "${'$'}z/temp"; v="${'$'}V"
                [ -n "${'$'}t" ] && [ -n "${'$'}v" ] && echo "${'$'}{z##*/thermal_zone}|${'$'}t|${'$'}v"
            done
            echo "===NET==="
            cat /proc/net/dev 2>/dev/null
        """.trimIndent()

        val res = if (rootOk) RootShell.execRoot(script) else RootShell.exec(script)
        val sections = splitSections(res.out)

        // CPU Load
        val currTicks = KernelParsers.parseProcStat(sections["STAT"].orEmpty())
        val totalCpuLoad = KernelParsers.computeCpuLoadPct(prevCpuTicks[-1], currTicks[-1])

        val cores = mutableListOf<CoreTelemetry>()
        for (line in sections["CPUS"].orEmpty()) {
            val parts = line.split(':')
            if (parts.size < 4) continue
            val cpuId = parts[0].toIntOrNull() ?: continue
            val online = parts[1].trim() != "0"
            val cur = parts[2].trim().toIntOrNull() ?: 0
            val max = parts[3].trim().toIntOrNull() ?: 0
            val load = if (online) KernelParsers.computeCpuLoadPct(prevCpuTicks[cpuId], currTicks[cpuId]) else 0f
            cores.add(
                CoreTelemetry(
                    cpuId = cpuId,
                    clusterId = if (cpuId < 6) 0 else 1,
                    online = online,
                    curFreqKhz = cur,
                    maxFreqKhz = max,
                    loadPercent = load
                )
            )
        }
        prevCpuTicks = currTicks

        val govMap = parseKeyValues(sections["GOVS"].orEmpty())
        val gpuMap = parseKeyValues(sections["GPU"].orEmpty())
        val gpuMhz = gpuMap["mhz"]?.toIntOrNull()?.takeIf { it > 0 }
            ?: ((gpuMap["gpuclk"]?.toLongOrNull() ?: 0L) / 1_000_000L).toInt()
        val idlerRaw = gpuMap["idler"].orEmpty().trim()
        val lpmDisRaw = gpuMap["lpm_dis"].orEmpty().trim()
        val adrenoIdlerSupported = idlerRaw.isNotEmpty()
        val adrenoIdlerActive = adrenoIdlerSupported && KernelParsers.parseKernelBool(idlerRaw, false)
        val lpmSupported = lpmDisRaw.isNotEmpty()
        val lpmEnabled = lpmSupported && !KernelParsers.parseKernelBool(lpmDisRaw, true)
        val mem = KernelParsers.parseMemInfo(sections["MEM"].orEmpty())
        val zramMap = parseKeyValues(sections["ZRAM"].orEmpty())
        val zramMm = KernelParsers.parseZramMmStat(zramMap["mm"])
        val (zramAlgo, _) = KernelParsers.parseBracketedList(zramMap["algo"])
        val zramDiskMb = ((zramMap["disk"]?.toLongOrNull() ?: 0L) / (1024L * 1024L)).toInt()
        val mglruRaw = zramMap["mglru"]?.trim().orEmpty()
        val mglruEnabled = mglruRaw.isNotEmpty() && mglruRaw != "0" && mglruRaw != "0x0000" && mglruRaw != "0x0"

        val psiCpu = KernelParsers.parsePsi(sections["PSI_CPU"].orEmpty())
        val psiMem = KernelParsers.parsePsi(sections["PSI_MEM"].orEmpty())
        val psiIo = KernelParsers.parsePsi(sections["PSI_IO"].orEmpty())

        val batMap = parseKeyValues(sections["BAT"].orEmpty())
        val batStatus = batMap["status"].orEmpty().ifBlank { "Unknown" }
        val batVoltMv = KernelParsers.normalizeVoltageMv(batMap["voltage_now"]?.toLongOrNull())
        val batCurMa = KernelParsers.normalizeCurrentMa(batMap["current_now"]?.toLongOrNull(), batStatus)
        val batPowerW = KernelParsers.computePowerWatts(batVoltMv, batCurMa)
        val batTempC = KernelParsers.normalizeThermalTempC(batMap["temp"]?.toLongOrNull())
        val chargeFull = KernelParsers.normalizeCapacityMah(batMap["charge_full"]?.toLongOrNull())
        val chargeDesign = KernelParsers.normalizeCapacityMah(batMap["charge_full_design"]?.toLongOrNull()).let {
            if (it > 500) it else 5020
        }
        val batHealthPct = if (chargeFull > 500 && chargeDesign > 500) {
            ((chargeFull.toFloat() / chargeDesign.toFloat()) * 100f).coerceIn(0f, 110f)
        } else 0f
        val maxChargeMa = KernelParsers.normalizeCapacityMah(batMap["constant_charge_current_max"]?.toLongOrNull())
        val suspended = (batMap["battery_charging_enabled"]?.trim() == "0") ||
            (batMap["charging_enabled"]?.trim() == "0") ||
            (batMap["input_suspend"]?.trim() == "1")

        val chargingTruth = KernelParsers.parseChargingTruthStatus(sections["OBSIDIAN_CHG"].orEmpty())
        val wlMap = parseKeyValues(sections["WLBLOCK"].orEmpty())
        val wlSupported = wlMap["ok"] == "1"
        val wlEnabled = wlSupported && KernelParsers.parseKernelBool(wlMap["en"], true)
        val wlRulesCount = wlMap["active_rules"]?.toIntOrNull()
            ?: KernelParsers.parseSemicolonRuleList(wlMap["list"]).size
        val wlBlockedTotal = wlMap["total_blocked_events"]?.toLongOrNull() ?: 0L

        val thermals = sections["THERM"].orEmpty().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val id = p[0].toIntOrNull() ?: return@mapNotNull null
            val type = p[1].trim()
            val tempC = KernelParsers.normalizeThermalTempC(p[2].toLongOrNull())
            if (!KernelParsers.isRealTemperatureZone(type, tempC)) return@mapNotNull null
            ThermalZoneInfo(
                id = id,
                path = "/sys/class/thermal/thermal_zone$id",
                type = type,
                tempC = tempC
            )
        }.sortedByDescending { it.tempC }

        val hottest = thermals.firstOrNull()
        val kgslRawTemp = KernelParsers.normalizeThermalTempC(gpuMap["temp"]?.toLongOrNull())
        val realGpuTempC = KernelParsers.extractGpuTempC(kgslRawTemp, thermals)

        // Network RX/TX throughput
        val nowMs = SystemClock.elapsedRealtime()
        val currNet = KernelParsers.parseNetDevTotals(sections["NET"].orEmpty())
        var rxKbps = 0f
        var txKbps = 0f
        val oldNet = prevNetBytes
        if (oldNet != null && nowMs > prevNetTimeMs) {
            val dtSec = (nowMs - prevNetTimeMs) / 1000f
            if (dtSec > 0.1f) {
                rxKbps = ((currNet.first - oldNet.first).coerceAtLeast(0L) / 1024f) / dtSec
                txKbps = ((currNet.second - oldNet.second).coerceAtLeast(0L) / 1024f) / dtSec
            }
        }
        prevNetBytes = currNet
        prevNetTimeMs = nowMs

        val elapsedMs = SystemClock.elapsedRealtime().coerceAtLeast(1L)
        val awakeMs = SystemClock.uptimeMillis().coerceIn(0L, elapsedMs)
        val deepSleepMs = (elapsedMs - awakeMs).coerceAtLeast(0L)
        val deepSleepPct = (deepSleepMs.toFloat() / elapsedMs.toFloat()) * 100f

        HardwareSnapshot(
            timestampMs = System.currentTimeMillis(),
            rootGranted = rootOk,
            kernelVersion = cachedKernelVersion.ifBlank { System.getProperty("os.version").orEmpty() },
            isObsidianKernel = cachedKernelVersion.contains("Obsidian", ignoreCase = true),
            cores = cores,
            littleGov = govMap["p0_gov"].orEmpty().ifBlank { "schedutil" },
            bigGov = govMap["p6_gov"].orEmpty().ifBlank { "schedutil" },
            littleCurKhz = govMap["p0_cur"]?.toIntOrNull() ?: (cores.firstOrNull { it.clusterId == 0 }?.curFreqKhz ?: 0),
            littleMaxKhz = govMap["p0_max"]?.toIntOrNull() ?: 1804800,
            bigCurKhz = govMap["p6_cur"]?.toIntOrNull() ?: (cores.firstOrNull { it.clusterId == 1 }?.curFreqKhz ?: 0),
            bigMaxKhz = govMap["p6_max"]?.toIntOrNull() ?: 2323200,
            cpuTotalLoadPct = totalCpuLoad,
            gpuFreqMhz = gpuMhz,
            gpuMaxFreqMhz = gpuMap["max_mhz"]?.toIntOrNull() ?: 825,
            gpuBusyPct = gpuMap["busy"]?.replace("%", "")?.trim()?.toFloatOrNull() ?: 0f,
            gpuTempC = realGpuTempC,
            gpuGov = gpuMap["gov"].orEmpty().ifBlank { "msm-adreno-tz" },
            ramTotalMb = mem.totalMb,
            ramUsedMb = mem.usedMb,
            ramAvailableMb = mem.availableMb,
            ramCachedMb = mem.cachedMb,
            zramDiskMb = zramDiskMb,
            zramOrigMb = zramMm.origMb,
            zramComprMb = zramMm.comprMb,
            zramMemUsedMb = zramMm.memUsedMb,
            zramRatio = zramMm.ratio,
            zramAlgo = zramAlgo.ifBlank { "lz4" },
            mglruEnabled = mglruEnabled,
            psiCpu = psiCpu,
            psiMem = psiMem,
            psiIo = psiIo,
            batteryPct = batMap["capacity"]?.toIntOrNull() ?: 0,
            batteryStatus = batStatus,
            batteryHealth = batMap["health"].orEmpty().ifBlank { "Good" },
            batteryTempC = batTempC,
            batteryVoltageMv = batVoltMv,
            batteryCurrentMa = batCurMa,
            batteryPowerW = batPowerW,
            chargerType = batMap["usb_type"].orEmpty().ifBlank { "None" },
            batteryCycles = batMap["cycle_count"]?.toIntOrNull() ?: 0,
            batteryChargeFullMah = chargeFull,
            batteryDesignMah = chargeDesign,
            batteryHealthPct = batHealthPct,
            chargingSuspended = suspended,
            maxChargeCurrentMa = maxChargeMa,
            hottestTempC = hottest?.tempC ?: 0f,
            hottestZoneName = hottest?.type.orEmpty(),
            topThermals = thermals.take(12),
            netRxKbps = rxKbps,
            netTxKbps = txKbps,
            uptimeMs = elapsedMs,
            deepSleepMs = deepSleepMs,
            deepSleepPct = deepSleepPct,
            ksuActive = cachedKsu,
            susfsActive = cachedSusfs,
            nomountActive = cachedNomount,
            adrenoIdlerSupported = adrenoIdlerSupported,
            adrenoIdlerActive = adrenoIdlerActive,
            lpmDeepSleepSupported = lpmSupported,
            lpmDeepSleepEnabled = lpmEnabled,
            chargingTruth = chargingTruth,
            wakelockBlockerSupported = wlSupported,
            wakelockBlockerEnabled = wlEnabled,
            wakelockBlockedRulesCount = wlRulesCount,
            wakelockTotalBlockedEvents = wlBlockedTotal
        )
    }

    private suspend fun probeStaticFlags(rootOk: Boolean) {
        val cmd = """
            echo "ver=$(cat /proc/sys/kernel/osrelease 2>/dev/null)"
            echo "banner=$(cat /proc/version 2>/dev/null)"
            echo "ksu=$( ([ -d /data/adb/ksu ] || [ -e /proc/ksu ] || [ -x /data/adb/ksud ]) && echo 1 || echo 0 )"
            echo "susfs_bin=$( ([ -e /data/adb/ksu/bin/ksu_susfs ] || [ -d /data/adb/modules/susfs4ksu ]) && echo 1 || echo 0 )"
            echo "nomount_live=$( (ls -d /data/adb/modules/*nomount* >/dev/null 2>&1 || dmesg 2>/dev/null | grep -qi 'nomount:.*loaded') && echo 1 || echo 0 )"
        """.trimIndent()
        val res = if (rootOk) RootShell.execRoot(cmd) else RootShell.exec(cmd)
        val kv = parseKeyValues(res.out)
        val kcfg = RootShell.readKernelConfigText()
        val banner = kv["banner"].orEmpty()
        val osrel = kv["ver"].orEmpty()
        cachedKernelVersion = when {
            banner.contains("Obsidian", ignoreCase = true) -> {
                Regex("Linux version\\s+(\\S+)").find(banner)?.groupValues?.get(1) ?: osrel
            }
            osrel.isNotBlank() -> osrel
            else -> System.getProperty("os.version").orEmpty()
        }
        val bannerSpoofed = (banner.contains("Obsidian", ignoreCase = true) || osrel.contains("Obsidian", ignoreCase = true)) &&
            banner.isNotBlank() && osrel.isNotBlank() && !banner.contains(osrel)
        cachedKsu = kv["ksu"] == "1" || kcfg.contains("CONFIG_KSU=y")
        cachedSusfs = kv["susfs_bin"] == "1" || bannerSpoofed || kcfg.contains("CONFIG_KSU_SUSFS=y")
        cachedNomount = kv["nomount_live"] == "1" || kcfg.contains("CONFIG_NOMOUNT=y")
        staticProbedOnce = true
        if (rootOk) staticProbedWithRoot = true
    }

    private fun splitSections(lines: List<String>): Map<String, List<String>> {
        val map = LinkedHashMap<String, MutableList<String>>()
        var current = ""
        for (line in lines) {
            if (line.startsWith("===") && line.endsWith("===") && line.length > 6) {
                current = line.substring(3, line.length - 3)
                map.putIfAbsent(current, mutableListOf())
            } else if (current.isNotEmpty()) {
                map[current]?.add(line)
            }
        }
        return map
    }

    private fun parseKeyValues(lines: List<String>): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (line in lines) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        return map
    }
}

package com.abdoelbanaa.obsidianstudio.core.kernel

import com.abdoelbanaa.obsidianstudio.core.model.DmesgLine
import com.abdoelbanaa.obsidianstudio.core.model.FreqResidency
import com.abdoelbanaa.obsidianstudio.core.model.PsiMetric
import com.abdoelbanaa.obsidianstudio.core.model.ThermalZoneInfo
import com.abdoelbanaa.obsidianstudio.core.model.WakelockEntry
import kotlin.math.abs

data class CpuStatTick(
    val total: Long,
    val idle: Long
)

data class MemInfoParsed(
    val totalMb: Int = 0,
    val availableMb: Int = 0,
    val usedMb: Int = 0,
    val cachedMb: Int = 0,
    val swapTotalMb: Int = 0,
    val swapFreeMb: Int = 0
)

data class ZramMmStatParsed(
    val origMb: Float = 0f,
    val comprMb: Float = 0f,
    val memUsedMb: Float = 0f,
    val maxUsedMb: Float = 0f,
    val samePages: Long = 0L,
    val ratio: Float = 0f
)

object KernelParsers {

    fun parseProcStat(lines: List<String>): Map<Int, CpuStatTick> {
        val result = LinkedHashMap<Int, CpuStatTick>()
        for (line in lines) {
            if (!line.startsWith("cpu")) continue
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 5) continue
            val tag = parts[0]
            val cpuId = if (tag == "cpu") -1 else tag.removePrefix("cpu").toIntOrNull() ?: continue
            val nums = parts.drop(1).mapNotNull { it.toLongOrNull() }
            if (nums.size < 4) continue
            val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
            val total = nums.sum()
            result[cpuId] = CpuStatTick(total = total, idle = idle)
        }
        return result
    }

    fun computeCpuLoadPct(prev: CpuStatTick?, curr: CpuStatTick?): Float {
        if (prev == null || curr == null) return 0f
        val dTotal = curr.total - prev.total
        val dIdle = curr.idle - prev.idle
        if (dTotal <= 0L) return 0f
        val busy = (dTotal - dIdle).coerceIn(0L, dTotal)
        return ((busy.toFloat() / dTotal.toFloat()) * 100f).coerceIn(0f, 100f)
    }

    fun parseMemInfo(lines: List<String>): MemInfoParsed {
        val map = HashMap<String, Long>()
        for (line in lines) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            val num = line.substring(idx + 1).trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: continue
            map[key] = num
        }
        val totalKb = map["MemTotal"] ?: 0L
        val availKb = map["MemAvailable"] ?: ((map["MemFree"] ?: 0L) + (map["Buffers"] ?: 0L) + (map["Cached"] ?: 0L))
        val cachedKb = map["Cached"] ?: 0L
        val swapTotalKb = map["SwapTotal"] ?: 0L
        val swapFreeKb = map["SwapFree"] ?: 0L
        val usedKb = (totalKb - availKb).coerceAtLeast(0L)
        return MemInfoParsed(
            totalMb = (totalKb / 1024L).toInt(),
            availableMb = (availKb / 1024L).toInt(),
            usedMb = (usedKb / 1024L).toInt(),
            cachedMb = (cachedKb / 1024L).toInt(),
            swapTotalMb = (swapTotalKb / 1024L).toInt(),
            swapFreeMb = (swapFreeKb / 1024L).toInt()
        )
    }

    fun parseZramMmStat(raw: String?): ZramMmStatParsed {
        if (raw.isNullOrBlank()) return ZramMmStatParsed()
        val parts = raw.trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
        if (parts.size < 3) return ZramMmStatParsed()
        val orig = parts[0]
        val compr = parts[1]
        val memUsed = parts[2]
        val maxUsed = parts.getOrNull(4) ?: 0L
        val samePages = parts.getOrNull(5) ?: 0L
        val mb = 1024f * 1024f
        val ratio = if (compr > 0L) orig.toFloat() / compr.toFloat() else 0f
        return ZramMmStatParsed(
            origMb = orig / mb,
            comprMb = compr / mb,
            memUsedMb = memUsed / mb,
            maxUsedMb = maxUsed / mb,
            samePages = samePages,
            ratio = ratio
        )
    }

    fun parseBracketedList(raw: String?): Pair<String, List<String>> {
        if (raw.isNullOrBlank()) return "" to emptyList()
        var active = ""
        val all = mutableListOf<String>()
        for (token in raw.trim().split(Regex("\\s+"))) {
            if (token.isBlank()) continue
            if (token.startsWith("[") && token.endsWith("]") && token.length > 2) {
                val clean = token.substring(1, token.length - 1)
                active = clean
                all.add(clean)
            } else {
                all.add(token)
            }
        }
        return active to all
    }

    fun parsePsi(lines: List<String>): PsiMetric {
        var some10 = 0f
        var some60 = 0f
        var full10 = 0f
        var full60 = 0f
        for (line in lines) {
            val trimmed = line.trim()
            val avg10 = Regex("avg10=([0-9.]+)").find(trimmed)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
            val avg60 = Regex("avg60=([0-9.]+)").find(trimmed)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
            when {
                trimmed.startsWith("some") -> {
                    some10 = avg10
                    some60 = avg60
                }
                trimmed.startsWith("full") -> {
                    full10 = avg10
                    full60 = avg60
                }
            }
        }
        return PsiMetric(someAvg10 = some10, someAvg60 = some60, fullAvg10 = full10, fullAvg60 = full60)
    }

    fun parseTimeInState(lines: List<String>): List<FreqResidency> {
        val raw = mutableListOf<Pair<Int, Long>>()
        for (line in lines) {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) continue
            val freq = parts[0].toIntOrNull() ?: continue
            val ticks = parts[1].toLongOrNull() ?: continue
            raw.add(freq to (ticks * 10L)) // USER_HZ=100 -> 10ms per tick
        }
        val total = raw.sumOf { it.second }.coerceAtLeast(1L)
        return raw.sortedByDescending { it.first }.map { (f, ms) ->
            FreqResidency(
                freqKhz = f,
                timeMs = ms,
                percent = (ms.toFloat() / total.toFloat()) * 100f
            )
        }
    }

    fun normalizeThermalTempC(raw: Long?): Float {
        if (raw == null || raw == -273000L) return 0f
        return when {
            abs(raw) >= 1000L -> raw / 1000f
            abs(raw) >= 150L -> raw / 10f
            else -> raw.toFloat()
        }
    }

    /**
     * Filters out Qualcomm virtual BCL / current / voltage / trip-level zones such as
     * pm6150-ibat-lvl0 (mA/level, not degrees C), vbat, bcl, socd, lmh, limits.
     */
    fun isRealTemperatureZone(type: String, tempC: Float): Boolean {
        if (tempC <= 1f || tempC >= 115f) return false
        val low = type.lowercase()
        val blockedTokens = listOf(
            "ibat", "vbat", "bcl", "-lvl", "lvl0", "lvl1", "lvl2",
            "socd", "lmh", "limits", "volt", "curr", "isense", "vsense"
        )
        return blockedTokens.none { low.contains(it) }
    }

    fun extractGpuTempC(kgslTempC: Float, thermals: List<ThermalZoneInfo>): Float {
        if (kgslTempC in 5f..115f) return kgslTempC
        val gpuZone = thermals.firstOrNull {
            val l = it.type.lowercase()
            l.contains("gpuss-0") || l.contains("gpuss-1") || l.contains("gpuss") || l.contains("gpu")
        }
        return gpuZone?.tempC ?: 0f
    }

    fun extractSkinTempC(thermals: List<ThermalZoneInfo>, fallbackBatC: Float): Float {
        val preferred = listOf("quiet-therm", "sdm-skin-therm", "chg-skin-therm", "skin-therm", "xo-therm")
        for (p in preferred) {
            val match = thermals.firstOrNull { it.type.lowercase().contains(p) }
            if (match != null && match.tempC in 10f..80f) return match.tempC
        }
        return if (fallbackBatC in 10f..70f) fallbackBatC + 2f else 34f
    }

    fun normalizeVoltageMv(raw: Long?): Int {
        if (raw == null || raw <= 0L) return 0
        return when {
            raw > 100_000L -> (raw / 1000L).toInt() // microvolts -> mV
            else -> raw.toInt()
        }
    }

    /**
     * Qualcomm qpnp-fg / smb5 reports current_now in microamperes (uA).
     * Negative means charging on some QTI kernels and positive on others;
     * we normalize sign using battery status so charging is positive (+mA) and discharging is negative (-mA).
     */
    fun normalizeCurrentMa(raw: Long?, status: String): Int {
        if (raw == null) return 0
        val maAbs = if (abs(raw) > 20_000L) (abs(raw) / 1000L).toInt() else abs(raw).toInt()
        return when {
            status.equals("Charging", ignoreCase = true) -> maAbs
            status.equals("Discharging", ignoreCase = true) -> -maAbs
            else -> if (raw < 0) -maAbs else maAbs
        }
    }

    fun computePowerWatts(voltageMv: Int, currentMa: Int): Float {
        return (voltageMv.toFloat() * currentMa.toFloat()) / 1_000_000f
    }

    fun normalizeCapacityMah(raw: Long?): Int {
        if (raw == null || raw <= 0L) return 0
        return if (raw > 100_000L) (raw / 1000L).toInt() else raw.toInt()
    }

    fun parseNetDevTotals(lines: List<String>): Pair<Long, Long> {
        var rx = 0L
        var tx = 0L
        for (line in lines) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val iface = line.substring(0, idx).trim()
            if (iface == "lo" || iface.startsWith("dummy")) continue
            val fields = line.substring(idx + 1).trim().split(Regex("\\s+"))
            if (fields.size >= 9) {
                rx += fields[0].toLongOrNull() ?: 0L
                tx += fields[8].toLongOrNull() ?: 0L
            }
        }
        return rx to tx
    }

    fun parseWakeupSources(lines: List<String>): List<WakelockEntry> {
        val list = mutableListOf<WakelockEntry>()
        for (line in lines.drop(1)) {
            val cols = line.trim().split(Regex("\\s+"))
            if (cols.size < 7) continue
            val name = cols[0]
            val activeCount = cols[1].toLongOrNull() ?: continue
            val totalTime = cols[6].toLongOrNull() ?: continue
            if (totalTime > 0L) {
                list.add(WakelockEntry(name = name, activeCount = activeCount, totalTimeMs = totalTime))
            }
        }
        return list.sortedByDescending { it.totalTimeMs }.take(25)
    }

    fun parseDmesgLines(lines: List<String>): List<DmesgLine> {
        val regex = Regex("^<(\\d+)>\\[\\s*([0-9.]+)]\\s*(.*)$")
        val altRegex = Regex("^\\[\\s*([0-9.]+)]\\s*(.*)$")
        return lines.mapIndexed { idx, raw ->
            val m1 = regex.find(raw)
            if (m1 != null) {
                val prio = m1.groupValues[1].toIntOrNull() ?: 6
                val lvl = when {
                    prio <= 3 -> "E"
                    prio == 4 -> "W"
                    prio <= 6 -> "I"
                    else -> "D"
                }
                DmesgLine(idx, lvl, m1.groupValues[2], m1.groupValues[3])
            } else {
                val m2 = altRegex.find(raw)
                val ts = m2?.groupValues?.get(1) ?: ""
                val msg = m2?.groupValues?.get(2) ?: raw
                val upper = msg.uppercase()
                val lvl = when {
                    "BUG:" in upper || "PANIC" in upper || "ERROR" in upper || "FAIL" in upper || "OOM" in upper -> "E"
                    "WARN" in upper || "THROTTL" in upper -> "W"
                    else -> "I"
                }
                DmesgLine(idx, lvl, ts, msg)
            }
        }
    }
}

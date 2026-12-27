package com.abdoelbanaa.obsidianstudio.core.kernel

import com.abdoelbanaa.obsidianstudio.core.model.AndroidPartialWakelock
import com.abdoelbanaa.obsidianstudio.core.model.AppAlarmWakeup
import com.abdoelbanaa.obsidianstudio.core.model.ChargingTruthTelemetry
import com.abdoelbanaa.obsidianstudio.core.model.CpuIdleStateInfo
import com.abdoelbanaa.obsidianstudio.core.model.DmesgLine
import com.abdoelbanaa.obsidianstudio.core.model.DozeState
import com.abdoelbanaa.obsidianstudio.core.model.FreqResidency
import com.abdoelbanaa.obsidianstudio.core.model.PsiMetric
import com.abdoelbanaa.obsidianstudio.core.model.ThermalZoneInfo
import com.abdoelbanaa.obsidianstudio.core.model.WakelockBaselineSnapshot
import com.abdoelbanaa.obsidianstudio.core.model.WakelockEntry
import kotlin.math.abs
import kotlin.math.roundToInt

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
     * Filters out Qualcomm virtual BCL / SOC (%) / current / voltage / trip-level zones such as
     * `soc` (battery state-of-charge %, e.g. 98% reported as 98.0°C!), `pm6150-ibat-lvl0`,
     * `vbat`, `bcl`, `socd`, `lmh`, and `limits`.
     */
    fun isRealTemperatureZone(type: String, tempC: Float): Boolean {
        if (tempC <= 1f || tempC >= 115f) return false
        val low = type.trim().lowercase()
        if (low.isEmpty() || low == "soc" || low == "bcl" || low == "capacity") return false
        val blockedTokens = listOf(
            "ibat", "vbat", "bcl", "-lvl", "lvl0", "lvl1", "lvl2",
            "socd", "-soc", "_soc", "capacity", "percent",
            "lmh", "limits", "volt", "curr", "isense", "vsense", "cdev"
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

    fun parseWakeupSources(lines: List<String>, limit: Int = 250): List<WakelockEntry> {
        val list = mutableListOf<WakelockEntry>()
        for (line in lines.drop(1)) {
            val cols = line.trim().split(Regex("\\s+"))
            if (cols.size < 7) continue
            val name = cols[0]
            val activeCount = cols[1].toLongOrNull() ?: continue
            val eventCount = cols.getOrNull(2)?.toLongOrNull() ?: 0L
            val wakeupCount = cols.getOrNull(3)?.toLongOrNull() ?: 0L
            val expireCount = cols.getOrNull(4)?.toLongOrNull() ?: 0L
            val activeSince = cols.getOrNull(5)?.toLongOrNull() ?: 0L
            val totalTime = cols[6].toLongOrNull() ?: continue
            val maxTime = cols.getOrNull(7)?.toLongOrNull() ?: 0L
            val lastChange = cols.getOrNull(8)?.toLongOrNull() ?: 0L
            val preventSuspend = cols.getOrNull(9)?.toLongOrNull() ?: 0L
            if (totalTime > 0L || activeCount > 0L || activeSince > 0L) {
                list.add(
                    WakelockEntry(
                        name = name,
                        activeCount = activeCount,
                        totalTimeMs = totalTime,
                        eventCount = eventCount,
                        wakeupCount = wakeupCount,
                        expireCount = expireCount,
                        activeTimeMs = activeSince,
                        maxTimeMs = maxTime,
                        lastChangeMs = lastChange,
                        preventSuspendTimeMs = preventSuspend
                    )
                )
            }
        }
        return mergeDuplicateWakelockEntries(list)
            .sortedWith(compareByDescending<WakelockEntry> { it.preventSuspendTimeMs }.thenByDescending { it.totalTimeMs })
            .take(limit)
    }

    /**
     * Merges multiple kernel `struct wakeup_source` instances that legitimately share
     * the same name (e.g. multiple `NETLINK`, `eventpoll`, or `timerfd` handles under
     * `/sys/class/wakeup/wakeup*`), preserving first-seen order and preventing both
     * baseline-map overwrites and duplicate Compose LazyColumn keys.
     */
    fun mergeDuplicateWakelockEntries(entries: List<WakelockEntry>): List<WakelockEntry> {
        if (entries.size <= 1) return entries
        val merged = LinkedHashMap<String, WakelockEntry>(entries.size)
        for (e in entries) {
            val prev = merged[e.name]
            if (prev == null) {
                merged[e.name] = e
            } else {
                merged[e.name] = prev.copy(
                    activeCount = prev.activeCount + e.activeCount,
                    totalTimeMs = prev.totalTimeMs + e.totalTimeMs,
                    eventCount = prev.eventCount + e.eventCount,
                    wakeupCount = prev.wakeupCount + e.wakeupCount,
                    expireCount = prev.expireCount + e.expireCount,
                    activeTimeMs = maxOf(prev.activeTimeMs, e.activeTimeMs),
                    maxTimeMs = maxOf(prev.maxTimeMs, e.maxTimeMs),
                    lastChangeMs = maxOf(prev.lastChangeMs, e.lastChangeMs),
                    preventSuspendTimeMs = prev.preventSuspendTimeMs + e.preventSuspendTimeMs,
                    blocked = prev.blocked || e.blocked,
                    blockedCount = prev.blockedCount + e.blockedCount,
                    isUserspace = prev.isUserspace || e.isUserspace
                )
            }
        }
        return merged.values.toList()
    }

    /**
     * Parses pipe-delimited `/sys/class/wakeup/wakeup*` lines produced by KernelRepository:
     * name|active_count|event_count|wakeup_count|expire_count|active_time_ms|total_time_ms|max_time_ms|last_change_ms|prevent_suspend_time_ms|blocked|blocked_count
     */
    fun parseWakeupClassLines(
        lines: List<String>,
        userspaceLocks: Set<String> = emptySet(),
        blockedRuleSet: List<String> = emptyList(),
        blockerEnabled: Boolean = true,
        strictSafety: Boolean = true
    ): List<WakelockEntry> {
        val list = ArrayList<WakelockEntry>(lines.size)
        for (line in lines) {
            if (line.isBlank()) continue
            val p = line.split('|')
            if (p.size < 10) continue
            val name = p[0].trim()
            if (name.isEmpty()) continue
            val activeCount = p[1].trim().toLongOrNull() ?: 0L
            val eventCount = p[2].trim().toLongOrNull() ?: 0L
            val wakeupCount = p[3].trim().toLongOrNull() ?: 0L
            val expireCount = p[4].trim().toLongOrNull() ?: 0L
            val activeTimeMs = p[5].trim().toLongOrNull() ?: 0L
            val totalTimeMs = p[6].trim().toLongOrNull() ?: 0L
            val maxTimeMs = p[7].trim().toLongOrNull() ?: 0L
            val lastChangeMs = p[8].trim().toLongOrNull() ?: 0L
            val preventSuspendMs = p[9].trim().toLongOrNull() ?: 0L
            val kernelBlockedRaw = p.getOrNull(10)?.trim().orEmpty()
            val blocked = if (kernelBlockedRaw.isNotEmpty()) {
                parseKernelBool(kernelBlockedRaw, false)
            } else {
                blockerEnabled && matchesAnyWakelockRule(name, blockedRuleSet, strictSafety)
            }
            val blockedCount = p.getOrNull(11)?.trim()?.toLongOrNull() ?: 0L
            list.add(
                WakelockEntry(
                    name = name,
                    activeCount = activeCount,
                    totalTimeMs = totalTimeMs,
                    eventCount = eventCount,
                    wakeupCount = wakeupCount,
                    expireCount = expireCount,
                    activeTimeMs = activeTimeMs,
                    maxTimeMs = maxTimeMs,
                    lastChangeMs = lastChangeMs,
                    preventSuspendTimeMs = preventSuspendMs,
                    blocked = blocked,
                    blockedCount = blockedCount,
                    isUserspace = name in userspaceLocks
                )
            )
        }
        return mergeDuplicateWakelockEntries(list)
    }

    private val SAFE_WL_RULE_REGEX = Regex("^[A-Za-z0-9_\\-.:@,/\\[\\]+ ]+\\*?$")

    fun sanitizeWakelockRule(raw: String): String? {
        val clean = raw.trim().replace(";", "").replace("\n", "").replace("\r", "")
        if (clean.isEmpty() || clean.length >= 96) return null
        if (!SAFE_WL_RULE_REGEX.matches(clean)) return null
        if (clean.endsWith("*") && clean.length - 1 < 3) return null
        return clean
    }

    fun parseSemicolonRuleList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        for (part in raw.split(';')) {
            val clean = sanitizeWakelockRule(part) ?: continue
            seen.add(clean)
        }
        return seen.toList()
    }

    fun formatSemicolonRuleList(rules: List<String>, strictSafety: Boolean = false): String {
        val seen = LinkedHashSet<String>()
        for (r in rules) {
            val clean = sanitizeWakelockRule(r) ?: continue
            if (strictSafety && !clean.endsWith("*") && WakelockCatalog.isKernelProtectedCritical(clean)) {
                continue
            }
            seen.add(clean)
        }
        return seen.take(64).joinToString(";")
    }

    fun matchesAnyWakelockRule(name: String, rules: List<String>, strictSafety: Boolean = true): Boolean {
        if (name.isBlank() || rules.isEmpty()) return false
        if (strictSafety && WakelockCatalog.isKernelProtectedCritical(name)) return false
        for (rule in rules) {
            if (rule.endsWith("*")) {
                val prefix = rule.dropLast(1)
                if (prefix.length >= 3 && name.startsWith(prefix)) return true
            } else if (name == rule) {
                return true
            }
        }
        return false
    }

    data class BlockerStatsParsed(
        val version: String = "",
        val enabled: Boolean = true,
        val strictSafety: Boolean = true,
        val activeRules: Int = 0,
        val rejectedCritical: Int = 0,
        val totalBlockedEvents: Long = 0L,
        val rules: List<String> = emptyList()
    )

    fun parseBlockerStats(lines: List<String>): BlockerStatsParsed {
        val kv = LinkedHashMap<String, String>()
        val rules = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("rule|")) {
                val r = trimmed.removePrefix("rule|").trim()
                if (r.isNotEmpty()) rules.add(r)
            } else {
                val idx = trimmed.indexOf('=')
                if (idx > 0) {
                    kv[trimmed.substring(0, idx).trim()] = trimmed.substring(idx + 1).trim()
                }
            }
        }
        return BlockerStatsParsed(
            version = kv["version"].orEmpty(),
            enabled = parseKernelBool(kv["enabled"], true),
            strictSafety = parseKernelBool(kv["strict_safety"], true),
            activeRules = kv["active_rules"]?.toIntOrNull() ?: rules.size,
            rejectedCritical = kv["rejected_critical"]?.toIntOrNull() ?: 0,
            totalBlockedEvents = kv["total_blocked_events"]?.toLongOrNull() ?: 0L,
            rules = rules
        )
    }

    fun parseLastSuspendTime(raw: String?): Pair<Double, Double> {
        val parts = raw?.trim()?.split(Regex("\\s+")).orEmpty()
        if (parts.size < 2) return 0.0 to 0.0
        val overhead = parts[0].toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val sleep = parts[1].toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        return overhead to sleep
    }

    /**
     * Computes safe non-negative session deltas since [baseline]. If a counter dropped
     * (e.g. reboot or reset_stats), falls back gracefully to the current live counter.
     */
    fun computeWakelockDeltas(
        liveEntries: List<WakelockEntry>,
        baseline: WakelockBaselineSnapshot?
    ): List<WakelockEntry> {
        if (baseline == null) return liveEntries
        fun delta(curr: Long, base: Long): Long = if (curr >= base) curr - base else curr
        return liveEntries.map { e ->
            val b = baseline.entries[e.name] ?: return@map e
            e.copy(
                activeCount = delta(e.activeCount, b.activeCount),
                eventCount = delta(e.eventCount, b.eventCount),
                wakeupCount = delta(e.wakeupCount, b.wakeupCount),
                expireCount = delta(e.expireCount, b.expireCount),
                totalTimeMs = delta(e.totalTimeMs, b.totalTimeMs),
                preventSuspendTimeMs = delta(e.preventSuspendTimeMs, b.preventSuspendTimeMs),
                blockedCount = delta(e.blockedCount, b.blockedCount)
            )
        }
    }

    fun parseDumpsysDeviceIdle(
        lines: List<String>,
        constantsRaw: String = "",
        whitelistLines: List<String> = emptyList()
    ): DozeState {
        if (lines.isEmpty()) return DozeState(supported = false)
        var deepEnabled = true
        var lightEnabled = true
        var deepState = "UNKNOWN"
        var lightState = "UNKNOWN"
        for (line in lines) {
            val t = line.trim()
            when {
                t.startsWith("mDeepEnabled=") -> deepEnabled = parseKernelBool(t.substringAfter('='), true)
                t.startsWith("mLightEnabled=") -> lightEnabled = parseKernelBool(t.substringAfter('='), true)
                t.startsWith("mState=") -> deepState = t.substringAfter('=').substringBefore(' ').trim()
                t.startsWith("mLightState=") -> lightState = t.substringAfter('=').substringBefore(' ').trim()
            }
        }
        val wl = LinkedHashSet<String>()
        for (line in whitelistLines) {
            val t = line.trim()
            if (t.isEmpty()) continue
            val parts = t.split(',')
            // format: system,pkg,uid | user,pkg,uid | system-excidle,pkg,uid
            if (parts.size >= 2 && parts[0].trim() == "user") {
                val pkg = parts[1].trim()
                if (pkg.isNotEmpty()) wl.add(pkg)
            }
        }
        val cleanConst = constantsRaw.trim().let { if (it.equals("null", ignoreCase = true)) "" else it }
        return DozeState(
            supported = deepState != "UNKNOWN" || lightState != "UNKNOWN",
            deepEnabled = deepEnabled,
            lightEnabled = lightEnabled,
            deepState = deepState,
            lightState = lightState,
            deviceIdleConstants = cleanConst,
            whitelistedPackages = wl.sorted()
        )
    }

    private val PARTIAL_WL_REGEX = Regex(
        "^\\s*([A-Z0-9_]+_WAKE_LOCK)\\s+'([^']*)'(?:\\s+([A-Z_]+))?\\s*(.*?)\\(uid=(\\d+),\\s*pid=(\\d+)(?:,\\s*pkg=([^),\\s]+))?"
    )

    fun parseDumpsysPartialWakelocks(lines: List<String>): List<AndroidPartialWakelock> {
        val result = mutableListOf<AndroidPartialWakelock>()
        for (line in lines) {
            val m = PARTIAL_WL_REGEX.find(line)
            if (m != null) {
                val type = m.groupValues[1]
                val tag = m.groupValues[2]
                val mid = m.groupValues[4].trim()
                val uid = m.groupValues[5].toIntOrNull() ?: -1
                val pid = m.groupValues[6].toIntOrNull() ?: -1
                val pkg = m.groupValues[7].trim()
                val dur = Regex("ACQ=([^\\s(]+)").find(line)?.groupValues?.get(1)
                    ?: Regex("([+-]?\\d+[dhms][\\w]*)").find(mid)?.groupValues?.get(1).orEmpty()
                result.add(
                    AndroidPartialWakelock(
                        type = type,
                        tag = tag.ifBlank { "(unnamed)" },
                        packageName = pkg,
                        uid = uid,
                        pid = pid,
                        durationText = dur
                    )
                )
            }
        }
        return result
    }

    private val ALARM_HDR_REGEX = Regex("^\\s*u\\d+a\\d+:([^\\s]+)\\s+([+\\-\\w.]+)\\s+running,\\s+(\\d+)\\s+wakeups:")
    private val ALARM_ALT_REGEX = Regex("^\\s*([a-zA-Z0-9_.]+)\\s+.*?(\\d+)\\s+wakeups")

    fun parseDumpsysTopAlarms(lines: List<String>, limit: Int = 20): List<AppAlarmWakeup> {
        val map = LinkedHashMap<String, AppAlarmWakeup>()
        for (line in lines) {
            val m1 = ALARM_HDR_REGEX.find(line)
            if (m1 != null) {
                val pkg = m1.groupValues[1].trim()
                val running = m1.groupValues[2].trim()
                val wakes = m1.groupValues[3].toLongOrNull() ?: 0L
                if (wakes > 0L) {
                    val prev = map[pkg]
                    if (prev == null || wakes > prev.wakeups) {
                        map[pkg] = AppAlarmWakeup(pkg, wakes, running)
                    }
                }
                continue
            }
            if ("wakeups:" in line && ":" in line) {
                val afterColon = line.substringAfter(':').trim()
                val pkg = afterColon.substringBefore(' ').trim()
                val m2 = ALARM_ALT_REGEX.find(afterColon)
                val wakes = m2?.groupValues?.get(2)?.toLongOrNull() ?: 0L
                if (pkg.contains('.') && wakes > 0L) {
                    val prev = map[pkg]
                    if (prev == null || wakes > prev.wakeups) {
                        map[pkg] = AppAlarmWakeup(pkg, wakes, "")
                    }
                }
            }
        }
        return map.values.sortedByDescending { it.wakeups }.take(limit)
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

    // --- AW8624 Haptics & Vibration Parsers ---

    fun parseHexOrDecInt(raw: String?, default: Int = 0): Int {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return default
        return when {
            clean.startsWith("0x", ignoreCase = true) -> clean.drop(2).toIntOrNull(16) ?: default
            else -> clean.toIntOrNull() ?: clean.toIntOrNull(16) ?: default
        }
    }

    fun parseAw8624KeyValueInt(raw: String?, default: Int = 0): Int {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return default
        val afterEq = if ('=' in clean) clean.substringAfterLast('=').trim() else clean
        val token = afterEq.split(Regex("\\s+")).firstOrNull().orEmpty()
        return parseHexOrDecInt(token, default)
    }

    fun parseAw8624ContDrv(
        lines: List<String>,
        defaultLvl: Int = 100,
        defaultOv: Int = 105
    ): Pair<Int, Int> {
        var lvl = defaultLvl
        var ov = defaultOv
        for (line in lines) {
            val lower = line.lowercase()
            val match = Regex("=\\s*(0x[0-9a-f]+|\\d+)").find(lower) ?: continue
            val parsed = parseHexOrDecInt(match.groupValues[1], -1)
            if (parsed < 0) continue
            if ("overdrive" in lower) {
                ov = parsed.coerceIn(0, 127)
            } else if ("level" in lower) {
                lvl = parsed.coerceIn(0, 127)
            }
        }
        return lvl to ov
    }

    fun parseAw8624LraOhm(raw: String?): Float? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val num = Regex("(\\d+)").find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (num <= 0) return null
        return num / 1000f
    }

    fun parseAw8624VbatMv(raw: String?): Int? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val num = Regex("(\\d+)").find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (num in 2500..5000) num else null
    }

    fun parseAw8624F0Hz(raw: String?): Float? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val afterEq = if ('=' in clean) clean.substringAfterLast('=').trim() else clean
        val num = Regex("(\\d+)").find(afterEq)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (num <= 0) return null
        return if (num > 500) num / 10f else num.toFloat()
    }

    fun parseAw8624RecoverAttempts(raw: String?): Int {
        val parts = raw?.trim()?.split(Regex("\\s+")).orEmpty()
        return if (parts.size >= 2) parts[1].toIntOrNull() ?: 0
        else parts.firstOrNull()?.toIntOrNull() ?: 0
    }

    fun clampUlevel(v: Int): Int = v.coerceIn(0, 128)
    fun clampGain(v: Int): Int = v.coerceIn(0, 255)
    fun clampBrakeCycles(v: Int): Int = v.coerceIn(0, 7)
    fun clampContDrv(v: Int): Int = v.coerceIn(20, 127)
    fun clampIntensity(v: Int): Int = v.coerceIn(0, 3)

    fun ulevelToPercent(ulevel: Int): Int =
        ((clampUlevel(ulevel) * 100f) / 128f).roundToInt().coerceIn(0, 100)

    fun percentToUlevel(pct: Int): Int =
        ((pct.coerceIn(0, 100) * 128f) / 100f).roundToInt().coerceIn(0, 128)

    fun gainToPercent(gain: Int): Int =
        ((clampGain(gain) * 100f) / 128f).roundToInt().coerceIn(0, 199)

    fun parseKernelBool(raw: String?, default: Boolean = false): Boolean {
        val clean = raw?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty()) return default
        return when (clean) {
            "y", "1", "true", "on", "yes" -> true
            "n", "0", "false", "off", "no" -> false
            else -> default
        }
    }

    fun parseCpuIdleStates(lines: List<String>): List<CpuIdleStateInfo> {
        return lines.mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 5) return@mapNotNull null
            val idx = p[0].trim().toIntOrNull() ?: return@mapNotNull null
            CpuIdleStateInfo(
                index = idx,
                name = p[1].trim(),
                desc = p[2].trim(),
                usageCount = p[3].trim().toLongOrNull() ?: 0L,
                timeUs = p[4].trim().toLongOrNull() ?: 0L
            )
        }.sortedBy { it.index }
    }

    fun percentToGain(pct: Int): Int =
        ((pct.coerceIn(0, 199) * 128f) / 100f).roundToInt().coerceIn(0, 255)

    fun parseChargingTruthStatus(lines: List<String>): ChargingTruthTelemetry {
        if (lines.isEmpty()) return ChargingTruthTelemetry(supported = false)
        val kv = LinkedHashMap<String, String>(lines.size)
        for (line in lines) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                kv[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        if ("mode" !in kv && "guard_state" !in kv && "eff_fcc_ma" !in kv) {
            return ChargingTruthTelemetry(supported = false)
        }
        val vbusMv = (kv["vbus_mv"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
        val ibusMa = abs(kv["ibus_ma"]?.toIntOrNull() ?: 0)
        val inputW = (vbusMv.toFloat() * ibusMa.toFloat()) / 1_000_000f
        return ChargingTruthTelemetry(
            supported = true,
            mode = (kv["mode"]?.toIntOrNull() ?: 0).coerceIn(0, 2),
            trueChargeEnabled = parseKernelBool(kv["true_chg"], true),
            usbFastCharge = parseKernelBool(kv["usb_fc"], false),
            customFccMa = (kv["custom_fcc_ma"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            softTempC = (kv["soft_temp_c"]?.toIntOrNull() ?: 45).coerceIn(42, 48),
            critTempC = (kv["crit_temp_c"]?.toIntOrNull() ?: 47).coerceIn(44, 50),
            usbPresent = parseKernelBool(kv["usb_present"], false),
            guardState = kv["guard_state"].orEmpty().ifBlank { "OK" },
            stage = kv["stage"].orEmpty().ifBlank { "IDLE" },
            boardMaxFccMa = (kv["board_max_fcc_ma"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            effFccMa = (kv["eff_fcc_ma"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            fccVoter = kv["fcc_voter"].orEmpty().ifBlank { "NONE" },
            effIclMa = (kv["eff_icl_ma"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            iclVoter = kv["icl_voter"].orEmpty().ifBlank { "NONE" },
            effFvMv = (kv["eff_fv_mv"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            fvVoter = kv["fv_voter"].orEmpty().ifBlank { "NONE" },
            cpEnabled = parseKernelBool(kv["cp_en"], false),
            cpVoter = kv["cp_voter"].orEmpty().ifBlank { "NONE" },
            vbusMv = vbusMv,
            ibusMa = ibusMa,
            inputPowerW = inputW,
            vbatMv = (kv["vbat_mv"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            ibatMa = kv["ibat_ma"]?.toIntOrNull() ?: 0,
            rawSoc = kv["raw_soc"]?.toIntOrNull() ?: -1,
            msoc = kv["msoc"]?.toIntOrNull() ?: -1,
            ccSoc = kv["cc_soc"]?.toIntOrNull() ?: -1,
            itermMa = abs(kv["iterm_ma"]?.toIntOrNull() ?: 220),
            realType = kv["real_type"].orEmpty().ifBlank { "NONE" },
            pdVerified = parseKernelBool(kv["pd_verifed"], false),
            ffcActive = parseKernelBool(kv["ffc_active"], false),
            chargeDone = parseKernelBool(kv["charge_done"], false),
            bmsSohPct = (kv["bms_soh"]?.toIntOrNull() ?: -1).let { if (it in 1..100) it else -1 },
            bmsResistanceMohm = (kv["bms_res_uohm"]?.toLongOrNull() ?: -1L).let { if (it > 0) (it / 1000L).toInt() else -1 },
            ponReason = kv["pon_reason"].orEmpty(),
            poffReason = kv["poff_reason"].orEmpty(),
            bootType = kv["boot_type"].orEmpty()
        )
    }
}

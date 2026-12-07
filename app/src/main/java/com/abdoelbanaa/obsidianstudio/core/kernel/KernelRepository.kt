package com.abdoelbanaa.obsidianstudio.core.kernel

import android.os.Build
import com.abdoelbanaa.obsidianstudio.core.model.*
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class KernelRepository {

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

    private fun parseKv(lines: List<String>): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (line in lines) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        return map
    }

    // --- 1. CPU & 14 Governors + Boost + Idle + SchedTune / UCLAMP (1 single roundtrip!) ---

    suspend fun loadCpuFullState(): CpuFullState = withContext(Dispatchers.IO) {
        val stuneNames = listOf("top-app", "foreground", "background", "rt")
        val schedKeys = listOf(
            "sched_child_runs_first",
            "sched_autogroup_enabled",
            "sched_latency_ns",
            "sched_min_granularity_ns",
            "sched_migration_cost_ns",
            "sched_nr_migrate"
        )

        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===POLICIES==="
            for pd in /sys/devices/system/cpu/cpufreq/policy*; do
                [ -d "${'$'}pd" ] || continue
                pid="${'$'}{pd##*/policy}"
                echo "${'$'}pid"
                rd "${'$'}pd/scaling_governor"; gov="${'$'}{V:-schedutil}"
                echo "@P${'$'}pid:gov=${'$'}gov"
                rd "${'$'}pd/scaling_available_governors"; echo "@P${'$'}pid:avail_govs=${'$'}V"
                rd "${'$'}pd/scaling_available_frequencies"; echo "@P${'$'}pid:avail_freqs=${'$'}V"
                rd "${'$'}pd/scaling_cur_freq"; echo "@P${'$'}pid:cur=${'$'}V"
                rd "${'$'}pd/scaling_min_freq"; echo "@P${'$'}pid:min=${'$'}V"
                rd "${'$'}pd/scaling_max_freq"; echo "@P${'$'}pid:max=${'$'}V"
                rd "${'$'}pd/cpuinfo_min_freq"; echo "@P${'$'}pid:hw_min=${'$'}V"
                rd "${'$'}pd/cpuinfo_max_freq"; echo "@P${'$'}pid:hw_max=${'$'}V"
                rd "${'$'}pd/related_cpus"; echo "@P${'$'}pid:related=${'$'}V"
                gdir="${'$'}pd/${'$'}gov"
                [ -d "${'$'}gdir" ] || gdir="/sys/devices/system/cpu/cpufreq/${'$'}gov"
                if [ -d "${'$'}gdir" ]; then
                    for f in "${'$'}gdir"/*; do
                        [ -f "${'$'}f" ] || continue
                        fname="${'$'}{f##*/}"
                        fval=$(cat "${'$'}f" 2>/dev/null | tr '\n' ' ')
                        echo "@G${'$'}pid:${'$'}fname=${'$'}fval"
                    done
                fi
                if [ -r "${'$'}pd/stats/time_in_state" ]; then
                    while IFS= read -r tline; do
                        echo "@T${'$'}pid:${'$'}tline"
                    done < "${'$'}pd/stats/time_in_state"
                fi
            done
            echo "===CORES==="
            for c in 0 1 2 3 4 5 6 7; do
                rd "/sys/devices/system/cpu/cpu${'$'}c/online"
                echo "${'$'}c=${'$'}{V:-1}"
            done
            echo "===MISC==="
            rd "${KernelPaths.CPUIDLE_GOV}"
            [ -z "${'$'}V" ] && rd "${KernelPaths.CPUIDLE_GOV_RO}"
            echo "cpuidle_gov=${'$'}V"
            rd "${KernelPaths.CPUIDLE_AVAIL}"; echo "cpuidle_avail=${'$'}V"
            echo "lpm_ok=$( [ -e ${KernelPaths.LPM_SLEEP_DISABLED} ] && echo 1 || echo 0 )"
            rd "${KernelPaths.LPM_SLEEP_DISABLED}"; echo "lpm_dis=${'$'}V"
            echo "===IDLESTATES==="
            for st in ${KernelPaths.CPU0_CPUIDLE_DIR}/state*; do
                [ -d "${'$'}st" ] || continue
                sid="${'$'}{st##*/state}"
                rd "${'$'}st/name"; sn="${'$'}V"
                rd "${'$'}st/desc"; sd="${'$'}V"
                rd "${'$'}st/usage"; su="${'$'}V"
                rd "${'$'}st/time"; stm="${'$'}V"
                echo "${'$'}sid|${'$'}sn|${'$'}sd|${'$'}{su:-0}|${'$'}{stm:-0}"
            done
            echo "===MISC2==="
            echo "boost_ok=$( [ -e ${KernelPaths.CPU_BOOST_MS} ] && echo 1 || echo 0 )"
            rd "${KernelPaths.CPU_BOOST_MS}"; echo "boost_ms=${'$'}V"
            rd "${KernelPaths.CPU_BOOST_FREQ}"; echo "boost_freq=${'$'}V"
            rd "${KernelPaths.CPU_BOOST_SCHED}"; echo "boost_sched=${'$'}V"
            echo "msm_ok=$( [ -e ${KernelPaths.MSM_PERF_MIN} ] && echo 1 || echo 0 )"
            rd "${KernelPaths.MSM_PERF_MIN}"; echo "msm_min=${'$'}V"
            rd "${KernelPaths.MSM_PERF_MAX}"; echo "msm_max=${'$'}V"
            echo "===STUNE==="
            for n in ${stuneNames.joinToString(" ")}; do
                d="${KernelPaths.STUNE_ROOT}/${'$'}n"
                if [ -e "${'$'}d/schedtune.boost" ]; then
                    rd "${'$'}d/schedtune.boost"; b="${'$'}V"
                    rd "${'$'}d/schedtune.prefer_idle"; p="${'$'}V"
                    echo "${'$'}n|${'$'}b|${'$'}p"
                fi
            done
            echo "===UCLAMP==="
            for n in ${stuneNames.joinToString(" ")}; do
                d="${KernelPaths.CPUCTL_ROOT}/${'$'}n"
                if [ -e "${'$'}d/cpu.uclamp.min" ]; then
                    rd "${'$'}d/cpu.uclamp.min"; mn="${'$'}V"
                    rd "${'$'}d/cpu.uclamp.max"; mx="${'$'}V"
                    echo "${'$'}n|${'$'}mn|${'$'}mx"
                fi
            done
            echo "===SCHED==="
            for k in ${schedKeys.joinToString(" ")}; do
                if [ -e "/proc/sys/kernel/${'$'}k" ]; then
                    rd "/proc/sys/kernel/${'$'}k"
                    echo "${'$'}k=${'$'}V"
                fi
            done
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)

        val policyProps = HashMap<Int, LinkedHashMap<String, String>>()
        val policyGovParams = HashMap<Int, LinkedHashMap<String, String>>()
        val policyTis = HashMap<Int, MutableList<String>>()
        val policyIds = linkedSetOf<Int>()

        for (line in sections["POLICIES"].orEmpty()) {
            when {
                line.toIntOrNull() != null -> {
                    val pid = line.toInt()
                    policyIds.add(pid)
                }
                line.startsWith("@P") -> {
                    val rest = line.substring(2)
                    val colon = rest.indexOf(':')
                    val eq = rest.indexOf('=')
                    if (colon > 0 && eq > colon) {
                        val pid = rest.substring(0, colon).toIntOrNull() ?: continue
                        val k = rest.substring(colon + 1, eq)
                        val v = rest.substring(eq + 1).trim()
                        policyProps.getOrPut(pid) { LinkedHashMap() }[k] = v
                    }
                }
                line.startsWith("@G") -> {
                    val rest = line.substring(2)
                    val colon = rest.indexOf(':')
                    val eq = rest.indexOf('=')
                    if (colon > 0 && eq > colon) {
                        val pid = rest.substring(0, colon).toIntOrNull() ?: continue
                        val k = rest.substring(colon + 1, eq).trim()
                        val v = rest.substring(eq + 1).trim()
                        if (k.isNotEmpty()) {
                            policyGovParams.getOrPut(pid) { LinkedHashMap() }[k] =
                                if (v.isEmpty() && k == "boost") "0" else v
                        }
                    }
                }
                line.startsWith("@T") -> {
                    val rest = line.substring(2)
                    val colon = rest.indexOf(':')
                    if (colon > 0) {
                        val pid = rest.substring(0, colon).toIntOrNull() ?: continue
                        policyTis.getOrPut(pid) { mutableListOf() }.add(rest.substring(colon + 1))
                    }
                }
            }
        }

        val clusters = policyIds.sorted().map { pid ->
            val pMap = policyProps[pid].orEmpty()
            val gov = pMap["gov"].orEmpty().ifBlank { "schedutil" }
            val availGovs = pMap["avail_govs"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }
            val availFreqs = pMap["avail_freqs"].orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
            val curFreq = pMap["cur"]?.toIntOrNull() ?: 0
            val minFreq = pMap["min"]?.toIntOrNull() ?: (availFreqs.firstOrNull() ?: 0)
            val maxFreq = pMap["max"]?.toIntOrNull() ?: (availFreqs.lastOrNull() ?: 0)
            val hwMin = pMap["hw_min"]?.toIntOrNull() ?: minFreq
            val hwMax = pMap["hw_max"]?.toIntOrNull() ?: maxFreq
            val relatedCores = pMap["related"].orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
                .ifEmpty { if (pid == 0) listOf(0, 1, 2, 3, 4, 5) else listOf(6, 7) }
            val tis = KernelParsers.parseTimeInState(policyTis[pid].orEmpty())
            val isLittle = pid == 0
            CpuClusterState(
                policyId = pid,
                labelEn = if (isLittle) "LITTLE Cluster (Efficiency · CPU ${relatedCores.first()}–${relatedCores.last()})"
                else "BIG Cluster (Performance · CPU ${relatedCores.first()}–${relatedCores.last()})",
                labelAr = if (isLittle) "العنقود الصغير LITTLE (الكفاءة · أنوية ${relatedCores.first()}–${relatedCores.last()})"
                else "العنقود الكبير BIG (الأداء · أنوية ${relatedCores.first()}–${relatedCores.last()})",
                coreIds = relatedCores,
                curFreqKhz = curFreq,
                minFreqKhz = minFreq,
                maxFreqKhz = maxFreq,
                hwMinKhz = hwMin,
                hwMaxKhz = hwMax,
                availableFreqsKhz = availFreqs,
                governor = gov,
                availableGovernors = availGovs,
                governorParams = policyGovParams[pid].orEmpty(),
                timeInState = tis
            )
        }

        val coreOnline = LinkedHashMap<Int, Boolean>()
        val coreMap = parseKv(sections["CORES"].orEmpty())
        for (c in 0..7) {
            coreOnline[c] = coreMap[c.toString()]?.trim() != "0"
        }

        val misc = LinkedHashMap<String, String>().apply {
            putAll(parseKv(sections["MISC"].orEmpty()))
            putAll(parseKv(sections["MISC2"].orEmpty()))
        }
        val idleStates = KernelParsers.parseCpuIdleStates(sections["IDLESTATES"].orEmpty())
        val kcfg = RootShell.readKernelConfigText()
        val easActive = kcfg.contains("CONFIG_DEFAULT_USE_ENERGY_AWARE=y") && !kcfg.contains("CONFIG_SCHED_CASS=y")
        val lpmSupported = misc["lpm_ok"] == "1"
        val lpmEnabled = lpmSupported && !KernelParsers.parseKernelBool(misc["lpm_dis"], true)
        val stuneGroups = sections["STUNE"].orEmpty().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val name = p[0]
            StuneGroupState(
                name = name,
                path = "${KernelPaths.STUNE_ROOT}/$name",
                boost = p[1].trim().toIntOrNull() ?: 0,
                preferIdle = p[2].trim() == "1"
            )
        }

        val uclampGroups = sections["UCLAMP"].orEmpty().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val name = p[0]
            UclampGroupState(
                name = name,
                path = "${KernelPaths.CPUCTL_ROOT}/$name",
                minPct = p[1].trim(),
                maxPct = p[2].trim()
            )
        }

        val schedSysctls = LinkedHashMap(parseKv(sections["SCHED"].orEmpty()))

        CpuFullState(
            clusters = clusters,
            coreOnline = coreOnline,
            cpuidleGov = misc["cpuidle_gov"].orEmpty(),
            availableCpuidleGovs = misc["cpuidle_avail"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() },
            lpmSleepSupported = lpmSupported,
            lpmDeepSleepEnabled = lpmEnabled,
            schedEnergyAware = easActive,
            cpuidleStates = idleStates,
            inputBoostSupported = misc["boost_ok"] == "1",
            inputBoostMs = misc["boost_ms"]?.toIntOrNull() ?: 0,
            inputBoostFreq = misc["boost_freq"].orEmpty(),
            schedBoostOnInput = misc["boost_sched"]?.toIntOrNull() ?: 0,
            msmPerfSupported = misc["msm_ok"] == "1",
            msmPerfMinFreq = misc["msm_min"].orEmpty(),
            msmPerfMaxFreq = misc["msm_max"].orEmpty(),
            stuneGroups = stuneGroups,
            uclampGroups = uclampGroups,
            schedSysctls = schedSysctls
        )
    }

    suspend fun readGovernorParams(policyId: Int, governor: String): Map<String, String> = withContext(Dispatchers.IO) {
        val govDir = KernelPaths.policyGovDir(policyId, governor)
        val altDir = "${KernelPaths.CPUFREQ_ROOT}/$governor"
        val res = RootShell.execBest(
            """
            d=${RootShell.shellQuote(govDir)}
            [ -d "${'$'}d" ] || d=${RootShell.shellQuote(altDir)}
            if [ -d "${'$'}d" ]; then
                for f in "${'$'}d"/*; do
                    [ -f "${'$'}f" ] || continue
                    name="${'$'}{f##*/}"
                    val=$(cat "${'$'}f" 2>/dev/null | tr '\n' ' ')
                    echo "${'$'}name=${'$'}val"
                done
            fi
            """.trimIndent()
        )
        val params = LinkedHashMap<String, String>()
        for (line in res.out) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                val k = line.substring(0, idx).trim()
                val v = line.substring(idx + 1).trim()
                if (k.isNotEmpty()) {
                    params[k] = if (v.isEmpty() && k == "boost") "0" else v
                }
            }
        }
        params
    }

    suspend fun setClusterGovernor(policyId: Int, governor: String): Boolean {
        val pPath = "${KernelPaths.policyDir(policyId)}/scaling_governor"
        if (RootShell.writeNode(pPath, governor, label = "policy$policyId governor")) return true
        return RootShell.writeNode(
            "${KernelPaths.CPU_ROOT}/cpu$policyId/cpufreq/scaling_governor",
            governor,
            label = "cpu$policyId governor"
        )
    }

    suspend fun setClusterFreqBounds(policyId: Int, minKhz: Int? = null, maxKhz: Int? = null): Boolean {
        val cores = if (policyId == 0) listOf(0, 1, 2, 3, 4, 5) else listOf(6, 7)
        val batch = linkedMapOf<String, String>()
        if (maxKhz != null) {
            batch[KernelPaths.MSM_PERF_MAX] = cores.joinToString(" ") { "$it:$maxKhz" }
            batch["${KernelPaths.policyDir(policyId)}/scaling_max_freq"] = maxKhz.toString()
        }
        if (minKhz != null) {
            batch[KernelPaths.MSM_PERF_MIN] = cores.joinToString(" ") { "$it:$minKhz" }
            batch["${KernelPaths.policyDir(policyId)}/scaling_min_freq"] = minKhz.toString()
        }
        if (batch.isEmpty()) return true
        val (applied, _) = RootShell.writeBatch(batch, recordAudit = true)
        return applied > 0
    }

    suspend fun setGovernorParam(policyId: Int, governor: String, param: String, value: String): Boolean {
        val perPolicy = "${KernelPaths.policyGovDir(policyId, governor)}/$param"
        if (RootShell.writeNode(perPolicy, value, label = "$governor/$param (policy$policyId)")) {
            return true
        }
        val global = "${KernelPaths.CPUFREQ_ROOT}/$governor/$param"
        return RootShell.writeNode(global, value, label = "$governor/$param (global)")
    }

    // --- 2. GPU (Adreno 618 KGSL) & Devfreq (1 single roundtrip!) ---

    suspend fun loadGpuDevfreqState(): GpuDevfreqState = withContext(Dispatchers.IO) {
        val root = KernelPaths.KGSL_ROOT
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===KGSL==="
            if [ -d "$root" ]; then
                echo "supported=1"
                for k in gpu_model clock_mhz min_clock_mhz max_clock_mhz freq_table_mhz gpu_busy_percentage temp min_pwrlevel max_pwrlevel thermal_pwrlevel num_pwrlevels idle_timer pwrscale throttling bus_split force_clk_on force_bus_on force_rail_on force_no_nap reset_count; do
                    rd "$root/${'$'}k"
                    echo "${'$'}k=${'$'}V"
                done
                rd "$root/devfreq/governor"; echo "gov=${'$'}V"
                rd "$root/devfreq/available_governors"; echo "avail_gov=${'$'}V"
                echo "idler_ok=$( [ -e ${KernelPaths.ADRENO_IDLER_ACTIVE} ] && echo 1 || echo 0 )"
                rd "${KernelPaths.ADRENO_IDLER_ACTIVE}"; echo "idler_active=${'$'}V"
                rd "${KernelPaths.ADRENO_IDLER_DOWNDIFF}"; echo "idler_dd=${'$'}V"
                rd "${KernelPaths.ADRENO_IDLER_IDLEWAIT}"; echo "idler_wait=${'$'}V"
                rd "${KernelPaths.ADRENO_IDLER_WORKLOAD}"; echo "idler_wl=${'$'}V"
                for z in /sys/class/thermal/thermal_zone*; do
                    [ -d "${'$'}z" ] || continue
                    rd "${'$'}z/type"
                    case "${'$'}V" in
                        gpuss-0*|gpuss-1*|*gpu*)
                            gtp="${'$'}V"
                            rd "${'$'}z/temp"
                            [ -n "${'$'}V" ] && echo "gpu_tz=${'$'}gtp|${'$'}V" && break
                            ;;
                    esac
                done
            else
                echo "supported=0"
            fi
            echo "===BUSES==="
            for b in ${KernelPaths.DEVFREQ_ROOT}/*; do
                [ -d "${'$'}b" ] || continue
                name="${'$'}{b##*/}"
                case "${'$'}name" in
                    *cpubw*|*llccbw*|*gpubw*|*memlat*|*cdspl3*|*bimc*|*kgsl*)
                        rd "${'$'}b/cur_freq"; cf="${'$'}V"
                        rd "${'$'}b/min_freq"; mnf="${'$'}V"
                        rd "${'$'}b/max_freq"; mxf="${'$'}V"
                        rd "${'$'}b/governor"; bg="${'$'}V"
                        rd "${'$'}b/available_governors"; bag="${'$'}V"
                        rd "${'$'}b/available_frequencies"; baf="${'$'}V"
                        echo "${'$'}name|${'$'}{cf:-0}|${'$'}{mnf:-0}|${'$'}{mxf:-0}|${'$'}bg|${'$'}bag|${'$'}baf"
                        ;;
                esac
            done
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)
        val kv = parseKv(sections["KGSL"].orEmpty())
        if (kv["supported"] != "1") return@withContext GpuDevfreqState(supported = false)

        val freqsMhz = kv["freq_table_mhz"].orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
        val availGovs = kv["avail_gov"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }

        val kgslTempC = KernelParsers.normalizeThermalTempC(kv["temp"]?.toLongOrNull())
        val gpuTzRaw = kv["gpu_tz"]?.substringAfter('|', "")?.toLongOrNull()
        val realTempC = if (kgslTempC in 5f..115f) kgslTempC
        else KernelParsers.normalizeThermalTempC(gpuTzRaw).takeIf { it in 5f..115f } ?: 0f

        val buses = sections["BUSES"].orEmpty().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 7) return@mapNotNull null
            val name = p[0]
            DevfreqBusState(
                name = name,
                path = "${KernelPaths.DEVFREQ_ROOT}/$name",
                curFreq = p[1].toLongOrNull() ?: 0L,
                minFreq = p[2].toLongOrNull() ?: 0L,
                maxFreq = p[3].toLongOrNull() ?: 0L,
                governor = p[4],
                availableGovernors = p[5].split(Regex("\\s+")).filter { it.isNotBlank() },
                availableFreqs = p[6].split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sorted()
            )
        }

        GpuDevfreqState(
            supported = true,
            model = kv["gpu_model"].orEmpty().ifBlank { "Adreno 618" },
            curClockMhz = kv["clock_mhz"]?.toIntOrNull() ?: 0,
            minClockMhz = kv["min_clock_mhz"]?.toIntOrNull() ?: (freqsMhz.firstOrNull() ?: 0),
            maxClockMhz = kv["max_clock_mhz"]?.toIntOrNull() ?: (freqsMhz.lastOrNull() ?: 0),
            availableFreqsMhz = freqsMhz,
            busyPct = kv["gpu_busy_percentage"]?.replace("%", "")?.trim()?.toFloatOrNull() ?: 0f,
            tempC = realTempC,
            minPwrlevel = kv["min_pwrlevel"]?.toIntOrNull() ?: 0,
            maxPwrlevel = kv["max_pwrlevel"]?.toIntOrNull() ?: 0,
            thermalPwrlevel = kv["thermal_pwrlevel"]?.toIntOrNull() ?: 0,
            numPwrlevels = kv["num_pwrlevels"]?.toIntOrNull() ?: freqsMhz.size,
            governor = kv["gov"].orEmpty(),
            availableGovernors = availGovs,
            idleTimer = kv["idle_timer"]?.toIntOrNull() ?: 48,
            pwrscale = kv["pwrscale"]?.trim() != "0",
            throttling = kv["throttling"]?.trim() != "0",
            busSplit = kv["bus_split"]?.trim() != "0",
            forceClkOn = kv["force_clk_on"]?.trim() == "1",
            forceBusOn = kv["force_bus_on"]?.trim() == "1",
            forceRailOn = kv["force_rail_on"]?.trim() == "1",
            forceNoNap = kv["force_no_nap"]?.trim() == "1",
            resetCount = kv["reset_count"]?.toIntOrNull() ?: 0,
            adrenoIdlerSupported = kv["idler_ok"] == "1",
            adrenoIdlerActive = KernelParsers.parseKernelBool(kv["idler_active"], false),
            adrenoIdlerDownDiff = kv["idler_dd"]?.toIntOrNull() ?: 20,
            adrenoIdlerIdleWait = kv["idler_wait"]?.toIntOrNull() ?: 20,
            adrenoIdlerWorkload = kv["idler_wl"]?.toLongOrNull() ?: 4000L,
            devfreqBuses = buses
        )
    }

    suspend fun applyAdrenoIdlerPreset(
        active: Boolean,
        downDiff: Int = 20,
        idleWait: Int = 20,
        workload: Long = 4000L
    ): Boolean = withContext(Dispatchers.IO) {
        val knobs = linkedMapOf(
            KernelPaths.ADRENO_IDLER_ACTIVE to if (active) "Y" else "N",
            KernelPaths.ADRENO_IDLER_DOWNDIFF to downDiff.coerceIn(0, 99).toString(),
            KernelPaths.ADRENO_IDLER_IDLEWAIT to idleWait.coerceIn(1, 99).toString(),
            KernelPaths.ADRENO_IDLER_WORKLOAD to workload.coerceIn(100L, 15000L).toString()
        )
        RootShell.writeBatch(knobs, recordAudit = true).first > 0
    }

    // --- 3. Memory, ZRAM, MGLRU, PSI, VM (1 single roundtrip!) ---

    suspend fun loadMemoryZramState(): MemoryZramState = withContext(Dispatchers.IO) {
        val vmKeys = listOf(
            "swappiness",
            "vfs_cache_pressure",
            "dirty_ratio",
            "dirty_background_ratio",
            "dirty_expire_centisecs",
            "dirty_writeback_centisecs",
            "stat_interval",
            "min_free_kbytes",
            "extra_free_kbytes",
            "watermark_scale_factor",
            "page-cluster",
            "overcommit_memory",
            "laptop_mode"
        )
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===MEMINFO==="
            grep -E "^(MemTotal|MemFree|MemAvailable|Buffers|Cached|SwapTotal|SwapFree):" ${KernelPaths.PROC_MEMINFO} 2>/dev/null
            echo "===META==="
            echo "zram_ok=$( [ -d ${KernelPaths.ZRAM0} ] && echo 1 || echo 0 )"
            rd "${KernelPaths.ZRAM0}/disksize"; echo "zram_disk=${'$'}V"
            rd "${KernelPaths.ZRAM0}/comp_algorithm"; echo "zram_algo=${'$'}V"
            rd "${KernelPaths.ZRAM0}/mm_stat"; echo "zram_mm=${'$'}V"
            echo "mglru_ok=$( [ -e ${KernelPaths.MGLRU_ENABLED} ] && echo 1 || echo 0 )"
            rd "${KernelPaths.MGLRU_ENABLED}"; echo "mglru_raw=${'$'}V"
            rd "${KernelPaths.MGLRU_MIN_TTL}"; echo "mglru_ttl=${'$'}V"
            echo "===PSI_CPU==="
            cat ${KernelPaths.PSI_CPU} 2>/dev/null
            echo "===PSI_MEM==="
            cat ${KernelPaths.PSI_MEM} 2>/dev/null
            echo "===PSI_IO==="
            cat ${KernelPaths.PSI_IO} 2>/dev/null
            echo "===VM==="
            for k in ${vmKeys.joinToString(" ")}; do
                if [ -e "${KernelPaths.VM_ROOT}/${'$'}k" ]; then
                    rd "${KernelPaths.VM_ROOT}/${'$'}k"
                    echo "${'$'}k=${'$'}V"
                fi
            done
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)
        val mem = KernelParsers.parseMemInfo(sections["MEMINFO"].orEmpty())
        val meta = parseKv(sections["META"].orEmpty())

        val zramExists = meta["zram_ok"] == "1"
        val zramDiskMb = if (zramExists) {
            ((meta["zram_disk"]?.toLongOrNull() ?: 0L) / (1024L * 1024L)).toInt()
        } else 0
        val (zramAlgo, zramAlgos) = if (zramExists) {
            KernelParsers.parseBracketedList(meta["zram_algo"])
        } else "" to emptyList()
        val mmStat = if (zramExists) KernelParsers.parseZramMmStat(meta["zram_mm"]) else ZramMmStatParsed()

        val mglruExists = meta["mglru_ok"] == "1"
        val mglruRaw = meta["mglru_raw"]?.trim().orEmpty()
        val mglruMask = when {
            mglruRaw.startsWith("0x", ignoreCase = true) -> mglruRaw.drop(2).toIntOrNull(16) ?: 0
            mglruRaw.equals("y", ignoreCase = true) -> 7
            else -> mglruRaw.toIntOrNull() ?: 0
        }
        val mglruTtl = meta["mglru_ttl"]?.toIntOrNull() ?: 0

        val psiCpu = KernelParsers.parsePsi(sections["PSI_CPU"].orEmpty())
        val psiMem = KernelParsers.parsePsi(sections["PSI_MEM"].orEmpty())
        val psiIo = KernelParsers.parsePsi(sections["PSI_IO"].orEmpty())
        val vmMap = LinkedHashMap(parseKv(sections["VM"].orEmpty()))

        MemoryZramState(
            totalRamMb = mem.totalMb,
            availableRamMb = mem.availableMb,
            cachedRamMb = mem.cachedMb,
            swapTotalMb = mem.swapTotalMb,
            swapFreeMb = mem.swapFreeMb,
            zramSupported = zramExists,
            zramDiskSizeMb = zramDiskMb,
            zramAlgo = zramAlgo.ifBlank { "lz4" },
            availableZramAlgos = zramAlgos,
            zramOrigMb = mmStat.origMb,
            zramComprMb = mmStat.comprMb,
            zramMemUsedMb = mmStat.memUsedMb,
            zramMaxUsedMb = mmStat.maxUsedMb,
            zramSamePages = mmStat.samePages,
            zramRatio = mmStat.ratio,
            mglruSupported = mglruExists,
            mglruMask = mglruMask,
            mglruMinTtlMs = mglruTtl,
            psiCpu = psiCpu,
            psiMem = psiMem,
            psiIo = psiIo,
            vmParams = vmMap
        )
    }

    suspend fun reconfigureZram(sizeMb: Int, algorithm: String): Boolean = withContext(Dispatchers.IO) {
        val bytes = sizeMb.toLong() * 1024L * 1024L
        val qAlgo = RootShell.shellQuote(algorithm)
        val cmd = """
            swapoff /dev/block/zram0 2>/dev/null || true
            echo 1 > /sys/block/zram0/reset
            echo $qAlgo > /sys/block/zram0/comp_algorithm 2>/dev/null || true
            echo $bytes > /sys/block/zram0/disksize
            mkswap /dev/block/zram0 >/dev/null
            swapon -p 32758 /dev/block/zram0 || swapon /dev/block/zram0
        """.trimIndent()
        RootShell.execBestLong(cmd, timeoutMs = 45_000L).success
    }

    suspend fun compactZram(): Boolean = RootShell.writeNode("${KernelPaths.ZRAM0}/compact", "1", label = "ZRAM Compact")

    suspend fun dropCaches(level: Int = 3): Boolean = withContext(Dispatchers.IO) {
        RootShell.execBest("sync && echo $level > /proc/sys/vm/drop_caches").success
    }

    // --- 4A. Display (KCAL & Anti-Flicker) (1 single roundtrip!) ---

    suspend fun loadDisplayState(): DisplayState = withContext(Dispatchers.IO) {
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===DISP==="
            echo "kcal_ok=$( [ -d ${KernelPaths.KCAL_ROOT} ] && echo 1 || echo 0 )"
            if [ -d ${KernelPaths.KCAL_ROOT} ]; then
                for k in kcal kcal_enable kcal_min kcal_sat kcal_val kcal_cont kcal_hue; do
                    rd "${KernelPaths.KCAL_ROOT}/${'$'}k"
                    echo "${'$'}k=${'$'}V"
                done
            fi
            echo "af_ok=$( [ -d ${KernelPaths.ANTI_FLICKER_ROOT} ] && echo 1 || echo 0 )"
            if [ -d ${KernelPaths.ANTI_FLICKER_ROOT} ]; then
                for k in mode dc threshold status; do
                    rd "${KernelPaths.ANTI_FLICKER_ROOT}/${'$'}k"
                    echo "af_${'$'}k=${'$'}V"
                done
            fi
            for p in ${KernelPaths.PANEL_INFO_CANDIDATES.joinToString(" ")}; do
                if [ -r "${'$'}p" ]; then
                    rd "${'$'}p"
                    echo "panel=${'$'}V"
                    break
                fi
            done
            for b in ${KernelPaths.BACKLIGHT_CANDIDATES.joinToString(" ")}; do
                if [ -d "${'$'}b" ]; then
                    rd "${'$'}b/brightness"; echo "bl=${'$'}V"
                    rd "${'$'}b/max_brightness"; echo "bl_max=${'$'}V"
                    break
                fi
            done
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)
        val kv = parseKv(sections["DISP"].orEmpty())

        val kcalSupported = kv["kcal_ok"] == "1"
        val rgbParts = kv["kcal"].orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        val afSupported = kv["af_ok"] == "1"

        DisplayState(
            kcalSupported = kcalSupported,
            kcalEnabled = if (kcalSupported) kv["kcal_enable"]?.trim() != "0" else false,
            kcalRed = rgbParts.getOrNull(0) ?: 256,
            kcalGreen = rgbParts.getOrNull(1) ?: 256,
            kcalBlue = rgbParts.getOrNull(2) ?: 256,
            kcalMin = if (kcalSupported) kv["kcal_min"]?.toIntOrNull() ?: 35 else 35,
            kcalSat = if (kcalSupported) kv["kcal_sat"]?.toIntOrNull() ?: 255 else 255,
            kcalVal = if (kcalSupported) kv["kcal_val"]?.toIntOrNull() ?: 255 else 255,
            kcalCont = if (kcalSupported) kv["kcal_cont"]?.toIntOrNull() ?: 255 else 255,
            kcalHue = if (kcalSupported) kv["kcal_hue"]?.toIntOrNull() ?: 0 else 0,
            antiFlickerSupported = afSupported,
            antiFlickerMode = if (afSupported) kv["af_mode"]?.toIntOrNull() ?: 0 else 0,
            antiFlickerDc = if (afSupported) kv["af_dc"]?.toIntOrNull() ?: 0 else 0,
            antiFlickerThreshold = if (afSupported) kv["af_threshold"]?.toIntOrNull() ?: 0 else 0,
            antiFlickerStatus = if (afSupported) kv["af_status"].orEmpty() else "",
            panelInfo = kv["panel"].orEmpty(),
            brightness = kv["bl"]?.toIntOrNull() ?: 0,
            maxBrightness = kv["bl_max"]?.toIntOrNull() ?: 4095
        )
    }

    suspend fun applyDisplayConfig(config: DisplayConfig): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val knobs = linkedMapOf<String, String>()
        if (RootShell.exists(KernelPaths.KCAL_ROOT)) {
            val root = KernelPaths.KCAL_ROOT
            knobs["$root/kcal_enable"] = if (config.kcalEnabled) "1" else "0"
            knobs["$root/kcal"] = "${config.kcalRed.coerceIn(20, 256)} ${config.kcalGreen.coerceIn(20, 256)} ${config.kcalBlue.coerceIn(20, 256)}"
            knobs["$root/kcal_min"] = config.kcalMin.coerceIn(20, 200).toString()
            knobs["$root/kcal_sat"] = config.kcalSat.coerceIn(128, 383).toString()
            knobs["$root/kcal_val"] = config.kcalVal.coerceIn(128, 383).toString()
            knobs["$root/kcal_cont"] = config.kcalCont.coerceIn(128, 383).toString()
            knobs["$root/kcal_hue"] = config.kcalHue.coerceIn(0, 1536).toString()
        }
        if (RootShell.exists(KernelPaths.ANTI_FLICKER_ROOT)) {
            val af = KernelPaths.ANTI_FLICKER_ROOT
            knobs["$af/dc"] = if (config.antiFlickerDc > 0) "1" else "0"
            if (config.antiFlickerMode >= 0) knobs["$af/mode"] = config.antiFlickerMode.toString()
            if (config.antiFlickerThreshold > 0) knobs["$af/threshold"] = config.antiFlickerThreshold.toString()
        }
        if (knobs.isEmpty()) return@withContext 0 to 0
        RootShell.writeBatch(knobs, recordAudit = true)
    }

    // --- 4B. Vibration & AW8624 Linear Haptics (Non-destructive 1-roundtrip read & verified write!) ---

    private fun hapticDiscoveryShellFn(): String = """
        HAP=""
        for h in ${KernelPaths.HAPTIC_AW8624_GLOBS.joinToString(" ")}; do
            if [ -d "${'$'}h" ] && { [ -e "${'$'}h/ulevel" ] || [ -e "${'$'}h/gain" ]; }; then
                HAP="${'$'}h"
                break
            fi
        done
        if [ -z "${'$'}HAP" ]; then
            for h in ${KernelPaths.HAPTIC_FALLBACK_CANDIDATES.joinToString(" ")}; do
                if [ -d "${'$'}h" ] && { [ -e "${'$'}h/gain" ] || [ -e "${'$'}h/ulevel" ] || [ -e "${'$'}h/activate" ] || [ -e "${'$'}h/vmax_mv" ]; }; then
                    HAP="${'$'}h"
                    break
                fi
            done
        fi
    """.trimIndent()

    suspend fun resolveHapticPath(): String = withContext(Dispatchers.IO) {
        val script = """
            ${hapticDiscoveryShellFn()}
            echo "${'$'}HAP"
        """.trimIndent()
        RootShell.execBest(script).out.firstOrNull { it.startsWith("/") }?.trim().orEmpty()
    }

    /**
     * Reads ALL safe, non-destructive AW8624 sysfs nodes + Android Settings.System vibration keys.
     * Deliberately NEVER reads `f0`, `cali`, `lra_resistance`, or `vbat_monitor` automatically
     * because those trigger physical motor pulses / ADC diagnostics in aw8624.c.
     */
    suspend fun loadVibrationState(): VibrationState = withContext(Dispatchers.IO) {
        val sysKeys = listOf(
            "vibrate_on",
            "haptic_feedback_enabled",
            "keyboard_vibration_enabled",
            "ring_vibration_intensity",
            "notification_vibration_intensity",
            "haptic_feedback_intensity",
            "alarm_vibration_intensity",
            "media_vibration_intensity",
            "keyboard_vibration_intensity"
        )
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            ${hapticDiscoveryShellFn()}
            echo "===VIB==="
            echo "path=${'$'}HAP"
            if [ -n "${'$'}HAP" ]; then
                for node in ulevel gain ram_vbat_comp cont_drv cont_num_brk prctmode index activate_mode cont_td cont_zc_thr cont f0_save osc_save recover; do
                    echo "has_${'$'}node=$( [ -e "${'$'}HAP/${'$'}node" ] && echo 1 || echo 0 )"
                done
                rd "${'$'}HAP/ulevel"; echo "ulevel=${'$'}V"
                rd "${'$'}HAP/gain"; echo "gain=${'$'}V"
                rd "${'$'}HAP/ram_vbat_comp"; echo "ram_vbat_comp=${'$'}V"
                rd "${'$'}HAP/cont_num_brk"; echo "cont_num_brk=${'$'}V"
                rd "${'$'}HAP/prctmode"; echo "prctmode=${'$'}V"
                rd "${'$'}HAP/index"; echo "index=${'$'}V"
                rd "${'$'}HAP/activate_mode"; echo "activate_mode=${'$'}V"
                rd "${'$'}HAP/cont_td"; echo "cont_td=${'$'}V"
                rd "${'$'}HAP/cont_zc_thr"; echo "cont_zc_thr=${'$'}V"
                rd "${'$'}HAP/cont"; echo "cont=${'$'}V"
                rd "${'$'}HAP/f0_save"; echo "f0_save=${'$'}V"
                rd "${'$'}HAP/osc_save"; echo "osc_save=${'$'}V"
                rd "${'$'}HAP/recover"; echo "recover=${'$'}V"
                echo "===CONT_DRV==="
                [ -r "${'$'}HAP/cont_drv" ] && cat "${'$'}HAP/cont_drv" 2>/dev/null
            fi
            echo "===SYSVIB==="
            for k in ${sysKeys.joinToString(" ")}; do
                sv=$(settings get system "${'$'}k" 2>/dev/null)
                echo "${'$'}k=${'$'}sv"
            done
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)
        val kv = parseKv(sections["VIB"].orEmpty())
        val sysKv = parseKv(sections["SYSVIB"].orEmpty())
        val path = kv["path"].orEmpty()

        val (drvLvl, drvLvlOv) = KernelParsers.parseAw8624ContDrv(sections["CONT_DRV"].orEmpty())

        fun parseSysBool(key: String, default: Boolean): Boolean {
            val raw = sysKv[key]?.trim().orEmpty()
            if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return default
            return raw != "0"
        }

        fun parseSysInt(key: String, default: Int): Int {
            val raw = sysKv[key]?.trim().orEmpty()
            if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return default
            return KernelParsers.clampIntensity(raw.toIntOrNull() ?: default)
        }

        val sysState = SystemVibrationState(
            vibrateOn = parseSysBool("vibrate_on", true),
            hapticFeedbackEnabled = parseSysBool("haptic_feedback_enabled", true),
            keyboardVibrationEnabled = parseSysBool("keyboard_vibration_enabled", true),
            ringIntensity = parseSysInt("ring_vibration_intensity", 2),
            notificationIntensity = parseSysInt("notification_vibration_intensity", 2),
            hapticIntensity = parseSysInt("haptic_feedback_intensity", 2),
            alarmIntensity = parseSysInt("alarm_vibration_intensity", 2),
            mediaIntensity = parseSysInt("media_vibration_intensity", 2),
            keyboardIntensity = parseSysInt("keyboard_vibration_intensity", 2)
        )

        val prctRaw = KernelParsers.parseAw8624KeyValueInt(kv["prctmode"], 0)
        val tdRaw = kv["cont_td"].orEmpty().substringAfterLast('=').trim()
        val zcRaw = kv["cont_zc_thr"].orEmpty().substringAfterLast('=').trim()

        VibrationState(
            supported = path.isNotEmpty(),
            path = path,
            isAw8624 = path.contains("aw8624", ignoreCase = true) || kv["has_ulevel"] == "1",
            hasUlevel = kv["has_ulevel"] == "1",
            ulevel = KernelParsers.clampUlevel(KernelParsers.parseHexOrDecInt(kv["ulevel"], 128)),
            hasGain = kv["has_gain"] == "1",
            gain = KernelParsers.clampGain(KernelParsers.parseHexOrDecInt(kv["gain"], 128)),
            hasRamVbatComp = kv["has_ram_vbat_comp"] == "1",
            ramVbatComp = KernelParsers.parseAw8624KeyValueInt(kv["ram_vbat_comp"], 0) != 0,
            hasContDrv = kv["has_cont_drv"] == "1",
            contDrvLvl = KernelParsers.clampContDrv(drvLvl),
            contDrvLvlOv = KernelParsers.clampContDrv(drvLvlOv),
            hasContNumBrk = kv["has_cont_num_brk"] == "1",
            contNumBrk = KernelParsers.clampBrakeCycles(KernelParsers.parseAw8624KeyValueInt(kv["cont_num_brk"], 3)),
            hasPrctMode = kv["has_prctmode"] == "1",
            motorProtectEnabled = prctRaw != 0,
            hasIndex = kv["has_index"] == "1",
            waveformIndex = KernelParsers.parseAw8624KeyValueInt(kv["index"], 1).coerceIn(1, 10),
            hasActivateMode = kv["has_activate_mode"] == "1",
            activateMode = KernelParsers.parseAw8624KeyValueInt(kv["activate_mode"], 0).coerceIn(0, 3),
            contTdHex = tdRaw,
            contZcThrHex = zcRaw,
            contF0Hz = KernelParsers.parseAw8624F0Hz(kv["cont"]),
            f0SaveHex = kv["f0_save"].orEmpty().trim(),
            oscSaveHex = kv["osc_save"].orEmpty().trim(),
            recoverAttempts = KernelParsers.parseAw8624RecoverAttempts(kv["recover"]),
            system = sysState
        )
    }

    data class VibrationApplyResult(
        val hapticPath: String,
        val hwApplied: Int,
        val hwFailed: Int,
        val systemApplied: Boolean
    ) {
        val ok: Boolean get() = hwApplied > 0 || systemApplied
    }

    /**
     * Applies full VibrationConfig (AW8624 kernel sysfs + optional Android System settings) in a
     * verified batch, always clamping to exact kernel bounds and writing `ulevel` last so
     * AW8624_REG_DATDBG immediately reflects `ulevel * gain / 128`.
     */
    suspend fun applyVibrationConfig(
        config: VibrationConfig,
        knownPath: String = "",
        includeSystem: Boolean = true,
        recordAudit: Boolean = true
    ): VibrationApplyResult = withContext(Dispatchers.IO) {
        val path = knownPath.ifBlank { resolveHapticPath() }
        var hwApplied = 0
        var hwFailed = 0

        if (path.isNotBlank()) {
            val presentScript = """
                for n in activate_mode index cont_drv cont_num_brk ram_vbat_comp prctmode gain ulevel; do
                    [ -e ${RootShell.shellQuote(path)}/${'$'}n ] && echo "${'$'}n"
                done
            """.trimIndent()
            val present = RootShell.execBest(presentScript).out.map { it.trim() }.toSet()

            val knobs = linkedMapOf<String, String>()
            if ("activate_mode" in present) knobs["$path/activate_mode"] = config.activateMode.coerceIn(0, 3).toString()
            if ("index" in present) knobs["$path/index"] = config.waveformIndex.coerceIn(1, 10).toString()
            if ("cont_drv" in present) {
                val lvl = KernelParsers.clampContDrv(config.contDrvLvl)
                val ov = KernelParsers.clampContDrv(config.contDrvLvlOv)
                knobs["$path/cont_drv"] = "$lvl $ov"
            }
            if ("cont_num_brk" in present) knobs["$path/cont_num_brk"] = KernelParsers.clampBrakeCycles(config.contNumBrk).toString()
            if ("ram_vbat_comp" in present) knobs["$path/ram_vbat_comp"] = if (config.ramVbatComp) "1" else "0"
            if ("prctmode" in present) knobs["$path/prctmode"] = if (config.motorProtectEnabled) "1 0" else "0 0"
            if ("gain" in present) knobs["$path/gain"] = KernelParsers.clampGain(config.gain).toString()
            // Write ulevel LAST so aw8624_ulevel_store recomputes DATDBG with final gain & ulevel
            if ("ulevel" in present) knobs["$path/ulevel"] = KernelParsers.clampUlevel(config.ulevel).toString()

            if (knobs.isNotEmpty()) {
                val (a, f) = RootShell.writeBatch(knobs, recordAudit = recordAudit)
                hwApplied = a
                hwFailed = f
            }
        }

        var sysOk = false
        if (includeSystem) {
            sysOk = applySystemVibrationSettings(config.system)
        }

        VibrationApplyResult(
            hapticPath = path,
            hwApplied = hwApplied,
            hwFailed = hwFailed,
            systemApplied = sysOk
        )
    }

    suspend fun setSystemVibrationSetting(key: String, value: Int): Boolean = withContext(Dispatchers.IO) {
        val safeKey = key.replace(Regex("[^a-zA-Z0-9_]"), "")
        if (safeKey.isEmpty()) return@withContext false
        RootShell.execRoot("settings put system $safeKey $value").success
    }

    suspend fun applySystemVibrationSettings(sys: SystemVibrationState): Boolean = withContext(Dispatchers.IO) {
        val script = """
            settings put system vibrate_on ${if (sys.vibrateOn) 1 else 0}
            settings put system haptic_feedback_enabled ${if (sys.hapticFeedbackEnabled) 1 else 0}
            settings put system keyboard_vibration_enabled ${if (sys.keyboardVibrationEnabled) 1 else 0}
            settings put system ring_vibration_intensity ${KernelParsers.clampIntensity(sys.ringIntensity)}
            settings put system notification_vibration_intensity ${KernelParsers.clampIntensity(sys.notificationIntensity)}
            settings put system haptic_feedback_intensity ${KernelParsers.clampIntensity(sys.hapticIntensity)}
            settings put system alarm_vibration_intensity ${KernelParsers.clampIntensity(sys.alarmIntensity)}
            settings put system media_vibration_intensity ${KernelParsers.clampIntensity(sys.mediaIntensity)}
            settings put system keyboard_vibration_intensity ${KernelParsers.clampIntensity(sys.keyboardIntensity)}
        """.trimIndent()
        RootShell.execRoot(script).success
    }

    /**
     * Ultra-lightweight, zero-vibration drift check used on resume & monitor service.
     * Returns true if live kernel values match the saved VibrationConfig.
     */
    suspend fun isVibrationSyncedWithKernel(config: VibrationConfig, knownPath: String = ""): Boolean =
        withContext(Dispatchers.IO) {
            val path = knownPath.ifBlank { resolveHapticPath() }
            if (path.isBlank()) return@withContext true
            val q = RootShell.shellQuote(path)
            val script = """
                rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
                rd $q/ulevel; echo "ulevel=${'$'}V"
                rd $q/gain; echo "gain=${'$'}V"
                rd $q/ram_vbat_comp; echo "vbat=${'$'}V"
            """.trimIndent()
            val kv = parseKv(RootShell.execBest(script).out)
            val liveUlevel = kv["ulevel"]?.takeIf { it.isNotBlank() }?.let { KernelParsers.parseHexOrDecInt(it, -1) }
            val liveGain = kv["gain"]?.takeIf { it.isNotBlank() }?.let { KernelParsers.parseHexOrDecInt(it, -1) }
            val liveVbat = kv["vbat"]?.takeIf { it.isNotBlank() }?.let { KernelParsers.parseAw8624KeyValueInt(it, -1) != 0 }
            val uOk = liveUlevel == null || liveUlevel == KernelParsers.clampUlevel(config.ulevel)
            val gOk = liveGain == null || liveGain == KernelParsers.clampGain(config.gain)
            val vOk = liveVbat == null || liveVbat == config.ramVbatComp
            uOk && gOk && vOk
        }

    /**
     * Hardware timed vibration test. Prefers AW8624 `activate_test` which properly switches to
     * RAM_LOOP_MODE and honors `gain`, `ulevel`, and `ram_vbat_comp` for the requested duration.
     */
    suspend fun triggerHardwareHapticTest(hapticPath: String, durationMs: Int): Boolean = withContext(Dispatchers.IO) {
        val path = hapticPath.ifBlank { resolveHapticPath() }
        if (path.isBlank()) return@withContext false
        val ms = durationMs.coerceIn(10, 600)
        val q = RootShell.shellQuote(path)
        val cmd = """
            if [ -e $q/activate_test ]; then
                echo $ms > $q/activate_test
            else
                echo $ms > $q/duration && echo 1 > $q/activate
            fi
        """.trimIndent()
        RootShell.execRoot(cmd).success
    }

    data class VibrationDiagOutput(
        val success: Boolean,
        val measuredF0Hz: Float? = null,
        val measuredLraOhm: Float? = null,
        val measuredVbatMv: Int? = null,
        val rawOutput: String = ""
    )

    /**
     * Runs an explicit on-demand AW8624 hardware diagnostic or calibration, and immediately
     * re-applies the user's saved gain/ulevel/cont_drv so chip registers never stay clobbered.
     */
    suspend fun runVibrationDiagnostic(
        hapticPath: String,
        type: VibrationDiagType,
        restoreConfig: VibrationConfig? = null
    ): VibrationDiagOutput = withContext(Dispatchers.IO) {
        val path = hapticPath.ifBlank { resolveHapticPath() }
        if (path.isBlank()) return@withContext VibrationDiagOutput(false, rawOutput = "Haptic node not found")
        val q = RootShell.shellQuote(path)
        val out = when (type) {
            VibrationDiagType.MEASURE_F0 -> {
                val res = RootShell.execRoot("cat $q/f0 2>/dev/null")
                val raw = res.stdout.trim()
                VibrationDiagOutput(res.success && raw.isNotEmpty(), measuredF0Hz = KernelParsers.parseAw8624F0Hz(raw), rawOutput = raw)
            }
            VibrationDiagType.CALIBRATE_F0 -> {
                val res = RootShell.execRoot("echo 1 > $q/cali && cat $q/f0_save 2>/dev/null")
                val raw = res.stdout.trim()
                VibrationDiagOutput(res.success, rawOutput = raw)
            }
            VibrationDiagType.MEASURE_LRA -> {
                val res = RootShell.execRoot("cat $q/lra_resistance 2>/dev/null")
                val raw = res.stdout.trim()
                VibrationDiagOutput(res.success && raw.isNotEmpty(), measuredLraOhm = KernelParsers.parseAw8624LraOhm(raw), rawOutput = raw)
            }
            VibrationDiagType.MEASURE_VBAT -> {
                val res = RootShell.execRoot("cat $q/vbat_monitor 2>/dev/null")
                val raw = res.stdout.trim()
                VibrationDiagOutput(res.success && raw.isNotEmpty(), measuredVbatMv = KernelParsers.parseAw8624VbatMv(raw), rawOutput = raw)
            }
            VibrationDiagType.RESET_RECOVERY -> {
                val res = RootShell.execRoot("echo 1 > $q/recover")
                VibrationDiagOutput(res.success, rawOutput = "Recovery counter reset")
            }
        }
        if (restoreConfig != null && restoreConfig.hasCustomSaved && type != VibrationDiagType.RESET_RECOVERY) {
            applyVibrationConfig(restoreConfig, knownPath = path, includeSystem = false, recordAudit = false)
        }
        out
    }

    // --- 5. Storage / I/O / F2FS + Network / TCP / WireGuard (1 single roundtrip!) ---

    suspend fun loadStorageNetworkState(): StorageNetworkState = withContext(Dispatchers.IO) {
        val netPaths = linkedMapOf(
            "tcp_ecn" to "/proc/sys/net/ipv4/tcp_ecn",
            "tcp_fastopen" to "/proc/sys/net/ipv4/tcp_fastopen",
            "tcp_timestamps" to "/proc/sys/net/ipv4/tcp_timestamps",
            "tcp_sack" to "/proc/sys/net/ipv4/tcp_sack",
            "tcp_window_scaling" to "/proc/sys/net/ipv4/tcp_window_scaling",
            "tcp_tw_reuse" to "/proc/sys/net/ipv4/tcp_tw_reuse",
            "rmem_max" to "/proc/sys/net/core/rmem_max",
            "wmem_max" to "/proc/sys/net/core/wmem_max"
        )
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===BLK==="
            for dev in ${KernelPaths.BLOCK_CANDIDATES.joinToString(" ")}; do
                q="/sys/block/${'$'}dev/queue"
                [ -e "${'$'}q/scheduler" ] || continue
                rd "${'$'}q/scheduler"; sc="${'$'}V"
                rd "${'$'}q/read_ahead_kb"; ra="${'$'}V"
                rd "${'$'}q/nr_requests"; nr="${'$'}V"
                rd "${'$'}q/iostats"; io="${'$'}V"
                rd "${'$'}q/add_random"; ar="${'$'}V"
                rd "${'$'}q/rq_affinity"; rq="${'$'}V"
                rd "${'$'}q/nomerges"; nm="${'$'}V"
                echo "${'$'}dev|${'$'}sc|${'$'}ra|${'$'}nr|${'$'}io|${'$'}ar|${'$'}rq|${'$'}nm"
            done
            echo "===F2FS==="
            for f in ${KernelPaths.F2FS_ROOT}/*; do
                [ -e "${'$'}f/gc_urgent" ] || continue
                fn="${'$'}{f##*/}"
                rd "${'$'}f/gc_urgent"; gc="${'$'}V"
                rd "${'$'}f/discard_granularity"; dg="${'$'}V"
                rd "${'$'}f/cp_interval"; cp="${'$'}V"
                echo "${'$'}fn|${'$'}gc|${'$'}dg|${'$'}cp"
            done
            echo "===NETMETA==="
            rd "${KernelPaths.TCP_CONG}"; echo "tcp_cong=${'$'}V"
            rd "${KernelPaths.TCP_AVAIL_CONG}"; echo "tcp_avail=${'$'}V"
            rd "${KernelPaths.DEFAULT_QDISC}"; echo "qdisc=${'$'}V"
            rd "${KernelPaths.BPF_JIT_ENABLE}"; echo "bpf_jit=${'$'}V"
            echo "===NETSYSCTL==="
            for p in ${netPaths.entries.joinToString(" ") { "${it.key}:${it.value}" }}; do
                k="${'$'}{p%%:*}"
                fp="${'$'}{p#*:}"
                if [ -e "${'$'}fp" ]; then
                    rd "${'$'}fp"
                    echo "${'$'}k=${'$'}V"
                fi
            done
            echo "===WG==="
            ip -o link show type wireguard 2>/dev/null | awk -F': ' '{print ${'$'}2}'
            echo "===NETDEV==="
            cat ${KernelPaths.PROC_NET_DEV} 2>/dev/null
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)

        val blocks = sections["BLK"].orEmpty().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 8) return@mapNotNull null
            val dev = p[0]
            val (activeSched, availScheds) = KernelParsers.parseBracketedList(p[1])
            BlockDeviceState(
                name = dev,
                path = "/sys/block/$dev/queue",
                scheduler = activeSched,
                availableSchedulers = availScheds,
                readAheadKb = p[2].trim().toIntOrNull() ?: 128,
                nrRequests = p[3].trim().toIntOrNull() ?: 128,
                ioStats = p[4].trim() == "1",
                addRandom = p[5].trim() == "1",
                rqAffinity = p[6].trim().toIntOrNull() ?: 1,
                nomerges = p[7].trim().toIntOrNull() ?: 0
            )
        }

        val f2fsNodes = sections["F2FS"].orEmpty().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 4) return@mapNotNull null
            val entry = p[0]
            F2fsNodeState(
                name = entry,
                path = "${KernelPaths.F2FS_ROOT}/$entry",
                gcUrgent = p[1].trim().toIntOrNull() ?: 0,
                discardGranularity = p[2].trim().toIntOrNull() ?: 16,
                cpInterval = p[3].trim().toIntOrNull() ?: 60
            )
        }

        val netMeta = parseKv(sections["NETMETA"].orEmpty())
        val netSysctls = LinkedHashMap(parseKv(sections["NETSYSCTL"].orEmpty()))
        val wgIfaces = sections["WG"].orEmpty().filter { it.isNotBlank() }
        val (rxB, txB) = KernelParsers.parseNetDevTotals(sections["NETDEV"].orEmpty())

        StorageNetworkState(
            blockDevices = blocks,
            f2fsNodes = f2fsNodes,
            tcpCongestion = netMeta["tcp_cong"].orEmpty().ifBlank { "cubic" },
            availableTcpCongestions = netMeta["tcp_avail"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() },
            defaultQdisc = netMeta["qdisc"].orEmpty(),
            netSysctls = netSysctls,
            bpfJitEnabled = netMeta["bpf_jit"].orEmpty(),
            wireGuardInterfaces = wgIfaces,
            rxTotalMb = rxB / (1024f * 1024f),
            txTotalMb = txB / (1024f * 1024f)
        )
    }

    suspend fun runFstrim(): String = withContext(Dispatchers.IO) {
        val res = RootShell.execBestLong("for m in /data /cache /system; do [ -d \$m ] && fstrim -v \$m 2>&1; done", timeoutMs = 45_000L)
        res.stdout.ifBlank { "FSTRIM completed." }
    }

    // --- 6. Thermal (0-fork thermal scan + sconfig) ---

    suspend fun loadThermalFullState(): ThermalFullState = withContext(Dispatchers.IO) {
        val res = RootShell.execBest(
            """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===ZONES==="
            for z in /sys/class/thermal/thermal_zone*; do
                [ -d "${'$'}z" ] || continue
                rd "${'$'}z/type"; t="${'$'}V"
                rd "${'$'}z/temp"; v="${'$'}V"
                rd "${'$'}z/policy"; p="${'$'}V"
                rd "${'$'}z/available_policies"; a="${'$'}V"
                [ -n "${'$'}t" ] && [ -n "${'$'}v" ] && echo "${'$'}{z##*/thermal_zone}|${'$'}t|${'$'}v|${'$'}p|${'$'}a"
            done
            echo "===SCONF==="
            echo "ok=$( [ -e ${KernelPaths.XIAOMI_THERMAL_SCONFIG} ] && echo 1 || echo 0 )"
            rd "${KernelPaths.XIAOMI_THERMAL_SCONFIG}"; echo "val=${'$'}V"
            """.trimIndent()
        )
        val sections = splitSections(res.out)
        val zones = sections["ZONES"].orEmpty().mapNotNull { line ->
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
                tempC = tempC,
                policy = p.getOrNull(3).orEmpty().trim(),
                availablePolicies = p.getOrNull(4).orEmpty().trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            )
        }.sortedByDescending { it.tempC }

        val sconf = parseKv(sections["SCONF"].orEmpty())
        ThermalFullState(
            zones = zones,
            xiaomiSconfigSupported = sconf["ok"] == "1",
            xiaomiSconfig = sconf["val"]?.toIntOrNull() ?: 0
        )
    }

    // --- 7. Battery Controls & Wakelocks ---

    /**
     * Prefers Obsidian Kernel's hardware BYPASS_VOTER (`battery_charging_enabled` / `charging_enabled`)
     * so USBIN continues powering VPH_PWR cleanly without cutting USB or spamming smblib_set_icl_current.
     */
    suspend fun setChargeBypass(suspendCharging: Boolean): Boolean {
        val bypass1 = "${KernelPaths.BATTERY_ROOT}/battery_charging_enabled"
        if (RootShell.exists(bypass1)) {
            val ok = RootShell.writeNode(
                bypass1,
                if (suspendCharging) "0" else "1",
                label = "Hardware Charge Bypass (battery_charging_enabled)"
            )
            if (ok) {
                if (!suspendCharging) {
                    val suspNode = "${KernelPaths.BATTERY_ROOT}/input_suspend"
                    if (RootShell.readFile(suspNode)?.trim() == "1") {
                        RootShell.writeNode(suspNode, "0", label = "Clear input_suspend", recordAudit = false)
                    }
                }
                return true
            }
        }
        val bypass2 = "${KernelPaths.BATTERY_ROOT}/charging_enabled"
        if (RootShell.exists(bypass2)) {
            val ok = RootShell.writeNode(
                bypass2,
                if (suspendCharging) "0" else "1",
                label = "Hardware Charge Bypass (charging_enabled)"
            )
            if (ok) return true
        }
        val susp = "${KernelPaths.BATTERY_ROOT}/input_suspend"
        if (RootShell.exists(susp)) {
            return RootShell.writeNode(
                susp,
                if (suspendCharging) "1" else "0",
                label = "Charge Input Suspend"
            )
        }
        return false
    }

    data class QuickBatteryGuardReading(
        val pct: Int,
        val tempC: Float,
        val chargingSuspended: Boolean,
        val valid: Boolean
    )

    /**
     * Ultra-lightweight 4-node battery check for screen-off Charge Guard.
     * Avoids spawning full CPU/GPU/thermal/network telemetry while device is in deep standby.
     */
    suspend fun readQuickBatteryForGuard(): QuickBatteryGuardReading = withContext(Dispatchers.IO) {
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            rd "${KernelPaths.BATTERY_ROOT}/capacity"; echo "cap=${'$'}V"
            rd "${KernelPaths.BATTERY_ROOT}/temp"; echo "temp=${'$'}V"
            rd "${KernelPaths.BATTERY_ROOT}/battery_charging_enabled"; echo "bce=${'$'}V"
            rd "${KernelPaths.BATTERY_ROOT}/charging_enabled"; echo "ce=${'$'}V"
            rd "${KernelPaths.BATTERY_ROOT}/input_suspend"; echo "susp=${'$'}V"
        """.trimIndent()
        val kv = parseKv(RootShell.execRoot(script).out)
        val pct = kv["cap"]?.toIntOrNull() ?: -1
        val tempC = KernelParsers.normalizeThermalTempC(kv["temp"]?.toLongOrNull())
        val suspended = (kv["bce"]?.trim() == "0") ||
            (kv["ce"]?.trim() == "0") ||
            (kv["susp"]?.trim() == "1")
        QuickBatteryGuardReading(
            pct = pct.coerceIn(0, 100),
            tempC = tempC,
            chargingSuspended = suspended,
            valid = pct in 0..100
        )
    }

    suspend fun setMaxChargeCurrentMa(ma: Int): Boolean {
        val clamped = ma.coerceIn(0, 6000)
        // Prefer Obsidian Fast-Charge Engine custom_fcc_ma when present so it actually works with voter unlock
        val ochgOk = if (clamped == 0 || clamped >= 1000) {
            RootShell.writeNode(
                KernelPaths.OBSIDIAN_CHG_CUSTOM_FCC,
                clamped.toString(),
                label = if (clamped == 0) "Obsidian Custom FCC (Auto)" else "Obsidian Custom FCC (${clamped}mA)"
            )
        } else false
        if (ochgOk) return true
        val ua = ma.coerceIn(300, 6000) * 1000
        return RootShell.writeNode(
            "${KernelPaths.BATTERY_ROOT}/constant_charge_current_max",
            ua.toString(),
            label = "Max Charge Current (${ma}mA)"
        )
    }

    suspend fun setFastChargeMode(mode: Int): Boolean {
        val m = mode.coerceIn(0, 2)
        val label = when (m) {
            2 -> "Fast Charge Mode: Max Turbo (2)"
            1 -> "Fast Charge Mode: Fast (1)"
            else -> "Fast Charge Mode: Stock (0)"
        }
        return RootShell.writeNode(KernelPaths.OBSIDIAN_CHG_MODE, m.toString(), label = label)
    }

    suspend fun setTrueChargeEnabled(enabled: Boolean): Boolean =
        RootShell.writeNode(
            KernelPaths.OBSIDIAN_CHG_TRUE_CHARGE,
            if (enabled) "1" else "0",
            label = "True-Charge Anti-Phantom (${if (enabled) "ON" else "OFF"})"
        )

    suspend fun setUsbFastCharge(enabled: Boolean): Boolean =
        RootShell.writeNode(
            KernelPaths.OBSIDIAN_CHG_USB_FAST,
            if (enabled) "1" else "0",
            label = "USB/PC Fast Charge (${if (enabled) "ON" else "OFF"})"
        )

    suspend fun setCustomFccMa(ma: Int): Boolean {
        val v = if (ma <= 0) 0 else ma.coerceIn(1000, 6000)
        return RootShell.writeNode(
            KernelPaths.OBSIDIAN_CHG_CUSTOM_FCC,
            v.toString(),
            label = if (v == 0) "Custom FCC: Auto (Board Max)" else "Custom FCC: ${v}mA"
        )
    }

    suspend fun setFastChargeCritTempC(tempC: Int): Boolean {
        val clamped = tempC.coerceIn(44, 50)
        return RootShell.writeNode(
            KernelPaths.OBSIDIAN_CHG_CRIT_TEMP,
            clamped.toString(),
            label = "Critical Charge Temp Cutoff (${clamped}°C)"
        )
    }

    suspend fun applyFastChargeConfig(config: FastChargeConfig): Pair<Int, Int> {
        var applied = 0
        var total = 0
        // Write safety threshold & true-charge BEFORE unlocking fast charge mode
        total++; if (setFastChargeCritTempC(config.critTempC)) applied++
        total++; if (setTrueChargeEnabled(config.trueChargeEnabled)) applied++
        total++; if (setUsbFastCharge(config.usbFastCharge)) applied++
        total++; if (setCustomFccMa(config.customFccMa)) applied++
        total++; if (setFastChargeMode(config.mode)) applied++
        return applied to total
    }

    // --- 7B. Obsidian Wakelock Blocker v2.0, Wakeup Sources, Power Controls, Doze & AppOps ---

    data class WakelockApplyResult(
        val kernelApplied: Int,
        val kernelFailed: Int,
        val dozeApplied: Boolean,
        val appRulesApplied: Int
    ) {
        val ok: Boolean get() = kernelApplied > 0 || dozeApplied || appRulesApplied > 0
    }

    suspend fun loadTopWakelocks(limit: Int = 25): List<WakelockEntry> = withContext(Dispatchers.IO) {
        // Fast path (~8ms): single kernel seq_read of /sys/kernel/debug/wakeup_sources
        val res = RootShell.execBest(
            """
            if [ -r "${KernelPaths.WAKEUP_SOURCES}" ]; then
                echo "===DBG==="
                cat "${KernelPaths.WAKEUP_SOURCES}" 2>/dev/null
            else
                rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
                echo "===CLASS==="
                for w in ${KernelPaths.WAKEUP_CLASS_DIR}/wakeup*; do
                    [ -d "${'$'}w" ] || continue
                    rd "${'$'}w/total_time_ms"; tt="${'$'}V"
                    rd "${'$'}w/prevent_suspend_time_ms"; ps="${'$'}V"
                    rd "${'$'}w/blocked_count"; bc="${'$'}V"
                    case "${'$'}tt|${'$'}ps|${'$'}bc" in
                        "0|0|0"|"0|0|"|"|0|0"|"||") continue ;;
                    esac
                    rd "${'$'}w/name"; n="${'$'}V"
                    [ -z "${'$'}n" ] && continue
                    rd "${'$'}w/active_count"; ac="${'$'}V"
                    rd "${'$'}w/event_count"; ec="${'$'}V"
                    rd "${'$'}w/wakeup_count"; wc="${'$'}V"
                    rd "${'$'}w/expire_count"; xc="${'$'}V"
                    rd "${'$'}w/active_time_ms"; at="${'$'}V"
                    rd "${'$'}w/max_time_ms"; mt="${'$'}V"
                    rd "${'$'}w/last_change_ms"; lc="${'$'}V"
                    rd "${'$'}w/blocked"; bk="${'$'}V"
                    echo "${'$'}n|${'$'}{ac:-0}|${'$'}{ec:-0}|${'$'}{wc:-0}|${'$'}{xc:-0}|${'$'}{at:-0}|${'$'}{tt:-0}|${'$'}{mt:-0}|${'$'}{lc:-0}|${'$'}{ps:-0}|${'$'}bk|${'$'}{bc:-0}"
                done
            fi
            """.trimIndent()
        )
        val sections = splitSections(res.out)
        val dbgLines = sections["DBG"].orEmpty()
        if (dbgLines.isNotEmpty()) {
            return@withContext KernelParsers.parseWakeupSources(dbgLines, limit = limit)
        }
        val classLines = sections["CLASS"].orEmpty()
        if (classLines.isNotEmpty()) {
            return@withContext KernelParsers.parseWakeupClassLines(classLines)
                .filter { it.totalTimeMs > 0L || it.preventSuspendTimeMs > 0L || it.activeTimeMs > 0L || it.blockedCount > 0L }
                .sortedWith(
                    compareByDescending<WakelockEntry> { it.preventSuspendTimeMs }
                        .thenByDescending { it.totalTimeMs }
                )
                .take(limit)
        }
        emptyList()
    }

    /**
     * Loads the complete Wakelock & Kernel Power Studio state in ONE ultra-fast root roundtrip (~30–60ms).
     * Prefers single-syscall `cat /sys/kernel/debug/wakeup_sources` (~8ms) + C-speed `grep` for non-zero
     * blocked_count counters (avoiding 4,200+ slow mksh sysfs opens under /sys/class/wakeup/wakeup*).
     */
    suspend fun loadWakelockStudioState(): WakelockStudioState = withContext(Dispatchers.IO) {
        val bDir = KernelPaths.BOEFFLA_WL_DIR
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===BLOCKER==="
            if [ -d "$bDir" ]; then
                echo "dir_ok=1"
                echo "has_stats=$( [ -e "$bDir/stats" ] && echo 1 || echo 0 )"
                echo "has_enabled=$( [ -e "$bDir/enabled" ] && echo 1 || echo 0 )"
                echo "has_safety=$( [ -e "$bDir/strict_safety" ] && echo 1 || echo 0 )"
                rd "$bDir/version"; echo "version=${'$'}V"
                rd "$bDir/enabled"; echo "enabled=${'$'}V"
                rd "$bDir/strict_safety"; echo "strict_safety=${'$'}V"
                rd "$bDir/debug"; echo "debug=${'$'}V"
                rd "$bDir/wakelock_blocker"; echo "custom=${'$'}V"
                rd "$bDir/wakelock_blocker_default"; echo "default=${'$'}V"
                echo "===BSTATS==="
                [ -r "$bDir/stats" ] && cat "$bDir/stats" 2>/dev/null
            else
                echo "dir_ok=0"
            fi
            echo "===USPACE==="
            [ -r "${KernelPaths.SYS_POWER_WAKE_LOCK}" ] && cat "${KernelPaths.SYS_POWER_WAKE_LOCK}" 2>/dev/null
            echo "===REASON==="
            if [ -r "${KernelPaths.LAST_RESUME_REASON}" ]; then
                echo "reason_ok=1"
                echo "reason=$(tr '\n' '; ' < "${KernelPaths.LAST_RESUME_REASON}" 2>/dev/null | sed 's/; *${'$'}//')"
            else
                echo "reason_ok=0"
            fi
            rd "${KernelPaths.LAST_SUSPEND_TIME}"; echo "stime=${'$'}V"
            echo "===POWER==="
            echo "lpm_ok=$( [ -e "${KernelPaths.LPM_SLEEP_DISABLED}" ] && echo 1 || echo 0 )"
            rd "${KernelPaths.LPM_SLEEP_DISABLED}"; echo "lpm_dis=${'$'}V"
            echo "wq_ok=$( [ -e "${KernelPaths.WQ_POWER_EFFICIENT}" ] && echo 1 || echo 0 )"
            echo "wq_w=$( [ -w "${KernelPaths.WQ_POWER_EFFICIENT}" ] && echo 1 || echo 0 )"
            rd "${KernelPaths.WQ_POWER_EFFICIENT}"; echo "wq_val=${'$'}V"
            echo "ms_ok=$( [ -e "${KernelPaths.SYS_POWER_MEM_SLEEP}" ] && echo 1 || echo 0 )"
            rd "${KernelPaths.SYS_POWER_MEM_SLEEP}"; echo "ms_val=${'$'}V"
            echo "pma_ok=$( [ -e "${KernelPaths.SYS_POWER_PM_ASYNC}" ] && echo 1 || echo 0 )"
            rd "${KernelPaths.SYS_POWER_PM_ASYNC}"; echo "pma_val=${'$'}V"
            echo "ft_ok=$( [ -e "${KernelPaths.SYS_POWER_FREEZE_TIMEOUT}" ] && echo 1 || echo 0 )"
            rd "${KernelPaths.SYS_POWER_FREEZE_TIMEOUT}"; echo "ft_val=${'$'}V"
            rd "${KernelPaths.SYS_POWER_AUTOSLEEP}"; echo "autosleep=${'$'}V"
            rd "${KernelPaths.SYS_POWER_WAKEUP_COUNT}"; echo "wcount=${'$'}V"
            echo "idler_ok=$( [ -e "${KernelPaths.ADRENO_IDLER_ACTIVE}" ] && echo 1 || echo 0 )"
            rd "${KernelPaths.ADRENO_IDLER_ACTIVE}"; echo "idler=${'$'}V"
            rd "${KernelPaths.KGSL_ROOT}/idle_timer"; echo "gpu_idle=${'$'}V"
            rd "${KernelPaths.VM_STAT_INTERVAL}"; echo "vm_stat=${'$'}V"
            rd "${KernelPaths.VM_DIRTY_WRITEBACK}"; echo "vm_wb=${'$'}V"
            rd "${KernelPaths.PRINTK}"; echo "printk=${'$'}V"
            echo "===IDLESTATES==="
            for st in ${KernelPaths.CPU0_CPUIDLE_DIR}/state*; do
                [ -d "${'$'}st" ] || continue
                sid="${'$'}{st##*/state}"
                rd "${'$'}st/name"; sn="${'$'}V"
                rd "${'$'}st/desc"; sd="${'$'}V"
                rd "${'$'}st/usage"; su="${'$'}V"
                rd "${'$'}st/time"; stm="${'$'}V"
                echo "${'$'}sid|${'$'}sn|${'$'}sd|${'$'}{su:-0}|${'$'}{stm:-0}"
            done
            if [ -r "${KernelPaths.WAKEUP_SOURCES}" ]; then
                echo "===WAKEUP_DBG==="
                cat "${KernelPaths.WAKEUP_SOURCES}" 2>/dev/null
                if [ -d "${KernelPaths.WAKEUP_CLASS_DIR}" ] && [ -r "$bDir/stats" ]; then
                    echo "===BLOCKED_COUNTS==="
                    grep -H '[^0]' ${KernelPaths.WAKEUP_CLASS_DIR}/wakeup*/blocked_count 2>/dev/null | while IFS=: read -r bcpath bccnt; do
                        wdir="${'$'}{bcpath%/blocked_count}"
                        rd "${'$'}wdir/name"
                        [ -n "${'$'}V" ] && echo "${'$'}V|${'$'}bccnt"
                    done
                fi
            elif [ -d "${KernelPaths.WAKEUP_CLASS_DIR}" ]; then
                echo "===WAKEUP_CLASS==="
                for w in ${KernelPaths.WAKEUP_CLASS_DIR}/wakeup*; do
                    [ -d "${'$'}w" ] || continue
                    rd "${'$'}w/total_time_ms"; tt="${'$'}V"
                    rd "${'$'}w/active_count"; ac="${'$'}V"
                    rd "${'$'}w/blocked"; bk="${'$'}V"
                    rd "${'$'}w/blocked_count"; bc="${'$'}V"
                    case "${'$'}tt|${'$'}ac|${'$'}bk|${'$'}bc" in
                        "0|0|0|0"|"0|0||0"|"0|0||"|"0|0|0|") continue ;;
                    esac
                    rd "${'$'}w/name"; n="${'$'}V"
                    [ -z "${'$'}n" ] && continue
                    rd "${'$'}w/event_count"; ec="${'$'}V"
                    rd "${'$'}w/wakeup_count"; wc="${'$'}V"
                    rd "${'$'}w/expire_count"; xc="${'$'}V"
                    rd "${'$'}w/active_time_ms"; at="${'$'}V"
                    rd "${'$'}w/max_time_ms"; mt="${'$'}V"
                    rd "${'$'}w/last_change_ms"; lc="${'$'}V"
                    rd "${'$'}w/prevent_suspend_time_ms"; ps="${'$'}V"
                    echo "${'$'}n|${'$'}{ac:-0}|${'$'}{ec:-0}|${'$'}{wc:-0}|${'$'}{xc:-0}|${'$'}{at:-0}|${'$'}{tt:-0}|${'$'}{mt:-0}|${'$'}{lc:-0}|${'$'}{ps:-0}|${'$'}bk|${'$'}{bc:-0}"
                done
            fi
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)

        val blkKv = parseKv(sections["BLOCKER"].orEmpty())
        val stats = KernelParsers.parseBlockerStats(sections["BSTATS"].orEmpty())
        val dirOk = blkKv["dir_ok"] == "1"
        val isObsidianV2 = dirOk && (blkKv["has_stats"] == "1" || blkKv["has_enabled"] == "1")
        val backend = when {
            isObsidianV2 -> WakelockBlockerBackend.OBSIDIAN_V2
            dirOk -> WakelockBlockerBackend.BOEFFLA_CLASSIC
            else -> WakelockBlockerBackend.NONE
        }

        val customRules = KernelParsers.parseSemicolonRuleList(blkKv["custom"])
        val defaultRules = KernelParsers.parseSemicolonRuleList(blkKv["default"])
        val allRules = (defaultRules + customRules).distinct()
        val blockerEnabled = when (backend) {
            WakelockBlockerBackend.OBSIDIAN_V2 -> KernelParsers.parseKernelBool(blkKv["enabled"], stats.enabled)
            WakelockBlockerBackend.BOEFFLA_CLASSIC -> allRules.isNotEmpty()
            WakelockBlockerBackend.NONE -> false
        }
        val strictSafety = if (blkKv["has_safety"] == "1") {
            KernelParsers.parseKernelBool(blkKv["strict_safety"], true)
        } else true
        val debugLog = KernelParsers.parseKernelBool(blkKv["debug"], false)

        val uspaceLocks = sections["USPACE"].orEmpty()
            .flatMap { it.trim().split(Regex("\\s+")) }
            .filter { it.isNotBlank() }
            .distinct()
        val uspaceSet = uspaceLocks.toSet()

        val blockedCountsByName = HashMap<String, Long>()
        for (line in sections["BLOCKED_COUNTS"].orEmpty()) {
            val idx = line.lastIndexOf('|')
            if (idx > 0) {
                val nm = line.substring(0, idx).trim()
                val cnt = line.substring(idx + 1).trim().toLongOrNull() ?: 0L
                if (nm.isNotEmpty() && cnt > 0L) {
                    blockedCountsByName[nm] = (blockedCountsByName[nm] ?: 0L) + cnt
                }
            }
        }

        val dbgLines = sections["WAKEUP_DBG"].orEmpty()
        val classLines = sections["WAKEUP_CLASS"].orEmpty()
        val (dataSource, entries) = when {
            dbgLines.isNotEmpty() -> {
                val parsed = KernelParsers.parseWakeupSources(dbgLines, limit = 400).map { e ->
                    e.copy(
                        isUserspace = e.name in uspaceSet,
                        blocked = blockerEnabled && KernelParsers.matchesAnyWakelockRule(e.name, allRules, strictSafety),
                        blockedCount = blockedCountsByName[e.name] ?: e.blockedCount
                    )
                }.toMutableList()
                val seenNames = parsed.mapTo(HashSet()) { it.name }
                for ((nm, bc) in blockedCountsByName) {
                    if (nm !in seenNames) {
                        parsed.add(
                            WakelockEntry(
                                name = nm,
                                activeCount = 0L,
                                totalTimeMs = 0L,
                                blocked = blockerEnabled && KernelParsers.matchesAnyWakelockRule(nm, allRules, strictSafety),
                                blockedCount = bc,
                                isUserspace = nm in uspaceSet
                            )
                        )
                    }
                }
                "/sys/kernel/debug/wakeup_sources" to parsed
            }
            classLines.isNotEmpty() -> "/sys/class/wakeup" to KernelParsers.parseWakeupClassLines(
                lines = classLines,
                userspaceLocks = uspaceSet,
                blockedRuleSet = allRules,
                blockerEnabled = blockerEnabled,
                strictSafety = strictSafety
            )
            else -> "" to emptyList()
        }

        val reasonKv = parseKv(sections["REASON"].orEmpty())
        val (overheadSec, sleepSec) = KernelParsers.parseLastSuspendTime(reasonKv["stime"])
        val wakeupReason = WakeupReasonInfo(
            supported = reasonKv["reason_ok"] == "1",
            lastResumeReason = reasonKv["reason"].orEmpty().trim(),
            suspendOverheadSec = overheadSec,
            lastSleepDurationSec = sleepSec
        )

        val pwrKv = parseKv(sections["POWER"].orEmpty())
        val (msActive, msAvail) = KernelParsers.parseBracketedList(pwrKv["ms_val"])
        val lpmSupported = pwrKv["lpm_ok"] == "1"
        val idleStates = KernelParsers.parseCpuIdleStates(sections["IDLESTATES"].orEmpty())

        val powerControls = KernelPowerControlsState(
            lpmSupported = lpmSupported,
            lpmDeepSleepEnabled = lpmSupported && !KernelParsers.parseKernelBool(pwrKv["lpm_dis"], true),
            cpuidleStates = idleStates,
            wqPowerEfficientSupported = pwrKv["wq_ok"] == "1",
            wqPowerEfficient = KernelParsers.parseKernelBool(pwrKv["wq_val"], true),
            wqPowerEfficientWritable = pwrKv["wq_w"] == "1",
            memSleepSupported = pwrKv["ms_ok"] == "1",
            memSleepActive = msActive,
            memSleepAvailable = msAvail,
            pmAsyncSupported = pwrKv["pma_ok"] == "1",
            pmAsyncEnabled = KernelParsers.parseKernelBool(pwrKv["pma_val"], true),
            pmFreezeTimeoutSupported = pwrKv["ft_ok"] == "1",
            pmFreezeTimeoutMs = pwrKv["ft_val"]?.toIntOrNull() ?: 20000,
            autosleepState = pwrKv["autosleep"].orEmpty().trim(),
            wakeupCount = pwrKv["wcount"]?.toLongOrNull() ?: 0L,
            adrenoIdlerSupported = pwrKv["idler_ok"] == "1",
            adrenoIdlerActive = KernelParsers.parseKernelBool(pwrKv["idler"], false),
            gpuIdleTimerMs = pwrKv["gpu_idle"]?.toIntOrNull() ?: 48,
            vmStatInterval = pwrKv["vm_stat"]?.toIntOrNull() ?: 30,
            vmDirtyWriteback = pwrKv["vm_wb"]?.toIntOrNull() ?: 1500,
            printkLevel = pwrKv["printk"].orEmpty().trim()
        )

        val totalBlocked = if (stats.totalBlockedEvents > 0L) stats.totalBlockedEvents
        else entries.sumOf { it.blockedCount }

        WakelockStudioState(
            loaded = true,
            backend = backend,
            blockerVersion = blkKv["version"].orEmpty().ifBlank { stats.version },
            blockerEnabled = blockerEnabled,
            strictSafety = strictSafety,
            debugLogging = debugLog,
            customRules = customRules,
            defaultRules = defaultRules,
            activeRulesCount = if (isObsidianV2) stats.activeRules else allRules.size,
            rejectedCriticalCount = stats.rejectedCritical,
            totalBlockedEvents = totalBlocked,
            entries = entries,
            activeUserspaceLocks = uspaceLocks,
            wakeupReason = wakeupReason,
            powerControls = powerControls,
            dataSource = dataSource,
            refreshedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Ultra-fast (~12ms) partial sync after a single toggle/write: refreshes blocker rules,
     * stats, and power controls WITHOUT re-scanning wakeup sources or CPU idle states.
     */
    suspend fun loadWakelockBlockerQuickState(existing: WakelockStudioState): WakelockStudioState = withContext(Dispatchers.IO) {
        if (!existing.loaded) return@withContext loadWakelockStudioState()
        val bDir = KernelPaths.BOEFFLA_WL_DIR
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===BLOCKER==="
            if [ -d "$bDir" ]; then
                echo "dir_ok=1"
                echo "has_stats=$( [ -e "$bDir/stats" ] && echo 1 || echo 0 )"
                echo "has_enabled=$( [ -e "$bDir/enabled" ] && echo 1 || echo 0 )"
                echo "has_safety=$( [ -e "$bDir/strict_safety" ] && echo 1 || echo 0 )"
                rd "$bDir/enabled"; echo "enabled=${'$'}V"
                rd "$bDir/strict_safety"; echo "strict_safety=${'$'}V"
                rd "$bDir/debug"; echo "debug=${'$'}V"
                rd "$bDir/wakelock_blocker"; echo "custom=${'$'}V"
                rd "$bDir/wakelock_blocker_default"; echo "default=${'$'}V"
                echo "===BSTATS==="
                [ -r "$bDir/stats" ] && cat "$bDir/stats" 2>/dev/null
            else
                echo "dir_ok=0"
            fi
            echo "===POWER==="
            rd "${KernelPaths.LPM_SLEEP_DISABLED}"; echo "lpm_dis=${'$'}V"
            rd "${KernelPaths.WQ_POWER_EFFICIENT}"; echo "wq_val=${'$'}V"
            rd "${KernelPaths.SYS_POWER_MEM_SLEEP}"; echo "ms_val=${'$'}V"
            rd "${KernelPaths.SYS_POWER_PM_ASYNC}"; echo "pma_val=${'$'}V"
            rd "${KernelPaths.SYS_POWER_FREEZE_TIMEOUT}"; echo "ft_val=${'$'}V"
            rd "${KernelPaths.ADRENO_IDLER_ACTIVE}"; echo "idler=${'$'}V"
            rd "${KernelPaths.KGSL_ROOT}/idle_timer"; echo "gpu_idle=${'$'}V"
            rd "${KernelPaths.VM_STAT_INTERVAL}"; echo "vm_stat=${'$'}V"
            rd "${KernelPaths.VM_DIRTY_WRITEBACK}"; echo "vm_wb=${'$'}V"
            rd "${KernelPaths.PRINTK}"; echo "printk=${'$'}V"
        """.trimIndent()
        val sections = splitSections(RootShell.execBest(script).out)
        val blkKv = parseKv(sections["BLOCKER"].orEmpty())
        val stats = KernelParsers.parseBlockerStats(sections["BSTATS"].orEmpty())
        val dirOk = blkKv["dir_ok"] == "1"
        val isObsidianV2 = dirOk && (blkKv["has_stats"] == "1" || blkKv["has_enabled"] == "1")
        val backend = when {
            isObsidianV2 -> WakelockBlockerBackend.OBSIDIAN_V2
            dirOk -> WakelockBlockerBackend.BOEFFLA_CLASSIC
            else -> existing.backend
        }
        val customRules = KernelParsers.parseSemicolonRuleList(blkKv["custom"])
        val defaultRules = KernelParsers.parseSemicolonRuleList(blkKv["default"])
        val allRules = (defaultRules + customRules).distinct()
        val blockerEnabled = when (backend) {
            WakelockBlockerBackend.OBSIDIAN_V2 -> KernelParsers.parseKernelBool(blkKv["enabled"], stats.enabled)
            WakelockBlockerBackend.BOEFFLA_CLASSIC -> allRules.isNotEmpty()
            WakelockBlockerBackend.NONE -> false
        }
        val strictSafety = if (blkKv["has_safety"] == "1") {
            KernelParsers.parseKernelBool(blkKv["strict_safety"], true)
        } else existing.strictSafety
        val debugLog = KernelParsers.parseKernelBool(blkKv["debug"], existing.debugLogging)

        val pwrKv = parseKv(sections["POWER"].orEmpty())
        val (msActive, msAvail) = KernelParsers.parseBracketedList(pwrKv["ms_val"])
        val pc = existing.powerControls
        val updatedPc = pc.copy(
            lpmDeepSleepEnabled = if (pc.lpmSupported && !pwrKv["lpm_dis"].isNullOrBlank()) {
                !KernelParsers.parseKernelBool(pwrKv["lpm_dis"], !pc.lpmDeepSleepEnabled)
            } else pc.lpmDeepSleepEnabled,
            wqPowerEfficient = if (!pwrKv["wq_val"].isNullOrBlank()) KernelParsers.parseKernelBool(pwrKv["wq_val"], pc.wqPowerEfficient) else pc.wqPowerEfficient,
            memSleepActive = msActive.ifBlank { pc.memSleepActive },
            memSleepAvailable = msAvail.ifEmpty { pc.memSleepAvailable },
            pmAsyncEnabled = if (!pwrKv["pma_val"].isNullOrBlank()) KernelParsers.parseKernelBool(pwrKv["pma_val"], pc.pmAsyncEnabled) else pc.pmAsyncEnabled,
            pmFreezeTimeoutMs = pwrKv["ft_val"]?.toIntOrNull() ?: pc.pmFreezeTimeoutMs,
            adrenoIdlerActive = if (!pwrKv["idler"].isNullOrBlank()) KernelParsers.parseKernelBool(pwrKv["idler"], pc.adrenoIdlerActive) else pc.adrenoIdlerActive,
            gpuIdleTimerMs = pwrKv["gpu_idle"]?.toIntOrNull() ?: pc.gpuIdleTimerMs,
            vmStatInterval = pwrKv["vm_stat"]?.toIntOrNull() ?: pc.vmStatInterval,
            vmDirtyWriteback = pwrKv["vm_wb"]?.toIntOrNull() ?: pc.vmDirtyWriteback,
            printkLevel = pwrKv["printk"]?.trim().orEmpty().ifBlank { pc.printkLevel }
        )

        val updatedEntries = existing.entries.map { e ->
            e.copy(blocked = blockerEnabled && KernelParsers.matchesAnyWakelockRule(e.name, allRules, strictSafety))
        }
        existing.copy(
            backend = backend,
            blockerEnabled = blockerEnabled,
            strictSafety = strictSafety,
            debugLogging = debugLog,
            customRules = customRules,
            defaultRules = defaultRules,
            activeRulesCount = if (isObsidianV2) stats.activeRules else allRules.size,
            rejectedCriticalCount = stats.rejectedCritical,
            totalBlockedEvents = if (stats.totalBlockedEvents > 0L) stats.totalBlockedEvents else existing.totalBlockedEvents,
            entries = updatedEntries,
            powerControls = updatedPc,
            refreshedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Single-roundtrip atomic write of blocker enabled flag + rule list (~20ms instead of 2–3 shell calls).
     */
    suspend fun writeWakelockBlockerAtomic(
        rules: List<String>,
        strictSafety: Boolean,
        enableNow: Boolean? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val formatted = KernelParsers.formatSemicolonRuleList(rules, strictSafety = strictSafety)
        val qList = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_LIST)
        val qEn = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_ENABLED)
        val qVal = RootShell.shellQuote(formatted)
        val enLine = if (enableNow != null) {
            val ev = if (enableNow) "1" else "0"
            "if [ -e $qEn ]; then read -r _ce < $qEn 2>/dev/null; [ \"${'$'}_ce\" != \"$ev\" ] && printf '%s\\n' $ev > $qEn 2>/dev/null; fi"
        } else ""
        val writeLine = if (formatted.isNotEmpty()) {
            "printf '%s\\n' $qVal > $qList 2>/dev/null"
        } else {
            "printf '\\n' > $qList 2>/dev/null"
        }
        val script = """
            if [ -e $qList ]; then
                $enLine
                if $writeLine; then echo "__WL_OK__"; else echo "__WL_FAIL__"; fi
            else
                echo "__WL_MISS__"
            fi
        """.trimIndent()
        val res = RootShell.execRoot(script)
        res.out.any { it == "__WL_OK__" }
    }

    suspend fun writeWakelockBlockerList(rules: List<String>, strictSafety: Boolean): Boolean =
        writeWakelockBlockerAtomic(rules = rules, strictSafety = strictSafety, enableNow = null)

    suspend fun setWakelockBlockerEnabled(enabled: Boolean): Boolean =
        RootShell.writeNode(
            KernelPaths.BOEFFLA_WL_ENABLED,
            if (enabled) "1" else "0",
            label = "Wakelock Blocker Enabled"
        )

    suspend fun setWakelockStrictSafety(enabled: Boolean): Boolean =
        RootShell.writeNode(
            KernelPaths.BOEFFLA_WL_SAFETY,
            if (enabled) "1" else "0",
            label = "Wakelock Strict Safety"
        )

    suspend fun setWakelockDebugLogging(enabled: Boolean): Boolean =
        RootShell.writeNode(
            KernelPaths.BOEFFLA_WL_DEBUG,
            if (enabled) "1" else "0",
            label = "Wakelock Debug Log"
        )

    suspend fun forceRelaxWakeupSource(target: String): Boolean = withContext(Dispatchers.IO) {
        val clean = target.trim().replace("\n", "").replace("\r", "")
        if (clean.isEmpty()) return@withContext false
        val qVal = RootShell.shellQuote(clean)
        val qPath = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_FORCE_RELAX)
        RootShell.execRoot("[ -e $qPath ] && printf '%s\\n' $qVal > $qPath").success
    }

    suspend fun resetWakelockBlockedStats(): Boolean = withContext(Dispatchers.IO) {
        val qPath = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_RESET_STATS)
        RootShell.execRoot("[ -e $qPath ] && echo 1 > $qPath").success
    }

    suspend fun unlockUserspaceWakelock(name: String): Boolean = withContext(Dispatchers.IO) {
        val clean = name.trim().replace("\n", "").replace("\r", "")
        if (clean.isEmpty()) return@withContext false
        val qVal = RootShell.shellQuote(clean)
        val qPath = RootShell.shellQuote(KernelPaths.SYS_POWER_WAKE_UNLOCK)
        RootShell.execRoot("[ -e $qPath ] && printf '%s\\n' $qVal > $qPath").success
    }

    suspend fun isWakelockConfigSyncedWithKernel(config: WakelockPowerConfig): Boolean = withContext(Dispatchers.IO) {
        val bDir = KernelPaths.BOEFFLA_WL_DIR
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "ok=$( [ -d "$bDir" ] && echo 1 || echo 0 )"
            echo "has_en=$( [ -e "$bDir/enabled" ] && echo 1 || echo 0 )"
            rd "$bDir/enabled"; echo "en=${'$'}V"
            rd "$bDir/strict_safety"; echo "safe=${'$'}V"
            rd "$bDir/wakelock_blocker"; echo "list=${'$'}V"
        """.trimIndent()
        val kv = parseKv(RootShell.execBest(script).out)
        if (kv["ok"] != "1") return@withContext true
        val hasEn = kv["has_en"] == "1"
        val liveRules = KernelParsers.parseSemicolonRuleList(kv["list"])
        val expectedList = KernelParsers.parseSemicolonRuleList(
            KernelParsers.formatSemicolonRuleList(config.blockedWakelocks, strictSafety = config.strictSafety)
        )
        if (hasEn) {
            val enOk = KernelParsers.parseKernelBool(kv["en"], true) == config.blockerEnabled
            val safeOk = kv["safe"].isNullOrBlank() || KernelParsers.parseKernelBool(kv["safe"], true) == config.strictSafety
            val listOk = liveRules.toSet() == expectedList.toSet()
            enOk && safeOk && listOk
        } else {
            val expectedClassic = if (config.blockerEnabled) expectedList.toSet() else emptySet()
            liveRules.toSet() == expectedClassic
        }
    }

    /**
     * Single-roundtrip atomic applier (~60–120ms vs 15+ sequential shell roundtrips!).
     * Checks node existence/writability inline and skips redundant writes when values already match.
     */
    suspend fun applyFullWakelockPowerConfig(
        config: WakelockPowerConfig,
        includeDoze: Boolean = true,
        includeAppRules: Boolean = false,
        recordAudit: Boolean = true
    ): WakelockApplyResult = withContext(Dispatchers.IO) {
        val formattedRules = KernelParsers.formatSemicolonRuleList(
            config.blockedWakelocks,
            strictSafety = config.strictSafety
        )
        val qList = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_LIST)
        val qEn = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_ENABLED)
        val qSafe = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_SAFETY)
        val qRulesVal = RootShell.shellQuote(formattedRules)
        val safeVal = if (config.strictSafety) "1" else "0"
        val enVal = if (config.blockerEnabled) "1" else "0"

        val dozeCmd = if (includeDoze) {
            val rawConst = if (config.dozePresetId == "stock") ""
            else config.customDozeConstants.ifBlank {
                DozePreset.BUILT_IN.firstOrNull { it.id == config.dozePresetId }?.constants.orEmpty()
            }
            val cleanConst = rawConst.trim().replace(Regex("[^a-zA-Z0-9_=.,]"), "")
            if (cleanConst.isEmpty()) {
                "settings delete global device_idle_constants >/dev/null 2>&1 && echo 'DOZE_OK=1' || echo 'DOZE_OK=0'"
            } else {
                "settings put global device_idle_constants ${RootShell.shellQuote(cleanConst)} >/dev/null 2>&1 && echo 'DOZE_OK=1' || echo 'DOZE_OK=0'"
            }
        } else "echo 'DOZE_OK=0'"

        val memSleepLine = if (config.memSleepMode.isNotBlank()) {
            "wr_node ${RootShell.shellQuote(KernelPaths.SYS_POWER_MEM_SLEEP)} ${RootShell.shellQuote(config.memSleepMode)}"
        } else ""

        val script = """
            OK=0; FAIL=0
            wr_node() {
                p="${'$'}1"; v="${'$'}2"
                [ -e "${'$'}p" ] || return 0
                cur=""; [ -r "${'$'}p" ] && read -r cur < "${'$'}p" 2>/dev/null
                if [ "${'$'}cur" = "${'$'}v" ]; then
                    OK=$((OK + 1))
                    return 0
                fi
                if printf '%s\n' "${'$'}v" > "${'$'}p" 2>/dev/null || echo "${'$'}v" > "${'$'}p" 2>/dev/null; then
                    OK=$((OK + 1))
                else
                    FAIL=$((FAIL + 1))
                fi
            }
            if [ -e $qList ]; then
                if [ -e $qEn ]; then
                    [ -e $qSafe ] && wr_node $qSafe $safeVal
                    wr_node $qEn $enVal
                    cur_wl=""; [ -r $qList ] && read -r cur_wl < $qList 2>/dev/null
                    if [ "${'$'}cur_wl" = $qRulesVal ]; then
                        OK=$((OK + 1))
                    elif [ -n $qRulesVal ]; then
                        if printf '%s\n' $qRulesVal > $qList 2>/dev/null; then OK=$((OK + 1)); else FAIL=$((FAIL + 1)); fi
                    else
                        if printf '\n' > $qList 2>/dev/null; then OK=$((OK + 1)); else FAIL=$((FAIL + 1)); fi
                    fi
                else
                    if [ "$enVal" = "1" ] && [ -n $qRulesVal ]; then
                        if printf '%s\n' $qRulesVal > $qList 2>/dev/null; then OK=$((OK + 1)); else FAIL=$((FAIL + 1)); fi
                    else
                        if printf '\n' > $qList 2>/dev/null; then OK=$((OK + 1)); else FAIL=$((FAIL + 1)); fi
                    fi
                fi
            fi
            wr_node ${RootShell.shellQuote(KernelPaths.LPM_SLEEP_DISABLED)} ${if (config.lpmDeepSleepEnabled) "N" else "Y"}
            [ -w ${RootShell.shellQuote(KernelPaths.WQ_POWER_EFFICIENT)} ] && wr_node ${RootShell.shellQuote(KernelPaths.WQ_POWER_EFFICIENT)} ${if (config.wqPowerEfficient) "Y" else "N"}
            $memSleepLine
            wr_node ${RootShell.shellQuote(KernelPaths.SYS_POWER_PM_ASYNC)} ${if (config.pmAsyncEnabled) "1" else "0"}
            wr_node ${RootShell.shellQuote(KernelPaths.SYS_POWER_FREEZE_TIMEOUT)} ${config.pmFreezeTimeoutMs.coerceIn(2000, 60000)}
            wr_node ${RootShell.shellQuote(KernelPaths.ADRENO_IDLER_ACTIVE)} ${if (config.adrenoIdlerActive) "Y" else "N"}
            wr_node ${RootShell.shellQuote("${KernelPaths.KGSL_ROOT}/idle_timer")} ${config.gpuIdleTimerMs.coerceIn(16, 200)}
            wr_node ${RootShell.shellQuote(KernelPaths.VM_STAT_INTERVAL)} ${config.vmStatInterval.coerceIn(1, 120)}
            wr_node ${RootShell.shellQuote(KernelPaths.VM_DIRTY_WRITEBACK)} ${config.vmDirtyWriteback.coerceIn(100, 6000)}
            $dozeCmd
            echo "OK=${'$'}OK"
            echo "FAIL=${'$'}FAIL"
        """.trimIndent()

        val res = RootShell.execRoot(script)
        val kv = parseKv(res.out)
        val applied = kv["OK"]?.toIntOrNull() ?: 0
        val failed = kv["FAIL"]?.toIntOrNull() ?: 0
        val dozeOk = kv["DOZE_OK"] == "1"

        var appApplied = 0
        if (includeAppRules && config.appPowerRules.isNotEmpty()) {
            val batchCmd = buildString {
                for (rule in config.appPowerRules.values) {
                    val safePkg = rule.packageName.trim().replace(Regex("[^a-zA-Z0-9_.]"), "")
                    if (safePkg.isEmpty()) continue
                    val wlMode = if (rule.wakeLockAllowed) "allow" else "ignore"
                    val bgMode = if (rule.runInBgAllowed) "allow" else "ignore"
                    val anyBgMode = if (rule.runAnyInBgAllowed) "allow" else "ignore"
                    val bucket = rule.standbyBucket.lowercase().takeIf {
                        it in setOf("active", "working_set", "frequent", "rare", "restricted")
                    } ?: "active"
                    val qPkg = RootShell.shellQuote(safePkg)
                    appendLine("cmd appops set --user 0 $qPkg WAKE_LOCK $wlMode 2>/dev/null")
                    appendLine("cmd appops set --user 0 $qPkg RUN_IN_BACKGROUND $bgMode 2>/dev/null")
                    appendLine("cmd appops set --user 0 $qPkg RUN_ANY_IN_BACKGROUND $anyBgMode 2>/dev/null")
                    appendLine("am set-standby-bucket --user 0 $qPkg $bucket 2>/dev/null || true")
                    appApplied++
                }
            }
            if (batchCmd.isNotBlank()) RootShell.execRoot(batchCmd)
        }

        WakelockApplyResult(
            kernelApplied = applied,
            kernelFailed = failed,
            dozeApplied = dozeOk,
            appRulesApplied = appApplied
        )
    }

    /**
     * One-tap atomic fix for Wi-Fi / WhatsApp internet reconnection delays:
     * 1. Strips all Wi-Fi RX/WoW/IPA/Netlink data-path wakelocks from the kernel blocker while keeping safe locks.
     * 2. Restores stock AOSP Doze timings (clears aggressive device_idle_constants).
     * 3. Whitelists installed instant-messaging apps (WhatsApp, Telegram, Messenger, etc.) from Doze & AppOps throttling.
     */
    suspend fun applyInstantWifiWhatsappFix(
        cleanedRules: List<String>,
        strictSafety: Boolean,
        keepBlockerEnabled: Boolean
    ): Pair<Boolean, Int> = withContext(Dispatchers.IO) {
        val formatted = KernelParsers.formatSemicolonRuleList(cleanedRules, strictSafety = strictSafety)
        val qList = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_LIST)
        val qEn = RootShell.shellQuote(KernelPaths.BOEFFLA_WL_ENABLED)
        val qVal = RootShell.shellQuote(formatted)
        val enVal = if (keepBlockerEnabled) "1" else "0"
        val pkgList = WakelockCatalog.INSTANT_MESSAGING_PACKAGES.joinToString(" ")
        val script = """
            WL_OK=0
            if [ -e $qList ]; then
                [ -e $qEn ] && printf '%s\n' $enVal > $qEn 2>/dev/null
                if [ -n $qVal ]; then
                    printf '%s\n' $qVal > $qList 2>/dev/null && WL_OK=1
                else
                    printf '\n' > $qList 2>/dev/null && WL_OK=1
                fi
            else
                WL_OK=1
            fi
            settings delete global device_idle_constants >/dev/null 2>&1 || true
            MSG_FIXED=0
            for pkg in $pkgList; do
                if pm path "${'$'}pkg" >/dev/null 2>&1; then
                    dumpsys deviceidle whitelist "+${'$'}pkg" >/dev/null 2>&1 || true
                    cmd appops set --user 0 "${'$'}pkg" WAKE_LOCK allow >/dev/null 2>&1 || true
                    cmd appops set --user 0 "${'$'}pkg" RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true
                    cmd appops set --user 0 "${'$'}pkg" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true
                    am set-standby-bucket --user 0 "${'$'}pkg" active >/dev/null 2>&1 || true
                    MSG_FIXED=$((MSG_FIXED + 1))
                fi
            done
            echo "WL_OK=${'$'}WL_OK"
            echo "MSG_FIXED=${'$'}MSG_FIXED"
        """.trimIndent()
        val kv = parseKv(RootShell.execRoot(script).out)
        (kv["WL_OK"] == "1") to (kv["MSG_FIXED"]?.toIntOrNull() ?: 0)
    }

    /**
     * On-demand read of Android DeviceIdle (Doze), active PowerManager Partial Wakelocks,
     * and top Alarm wakeup packages. NEVER called in background standby!
     */
    suspend fun loadAndroidPowerAndDozeState(): AndroidPowerDozeState = withContext(Dispatchers.IO) {
        val script = """
            echo "===DOZE==="
            dumpsys deviceidle 2>/dev/null | grep -E "^  m(DeepEnabled|LightEnabled|State|LightState)=" | head -n 12
            echo "===DOZE_CONST==="
            settings get global device_idle_constants 2>/dev/null
            echo "===DOZE_WL==="
            dumpsys deviceidle whitelist 2>/dev/null | head -n 200
            echo "===PARTIAL_WL==="
            dumpsys power 2>/dev/null | awk '/Wake Locks: size=/{flag=1; next} /^$/{flag=0} /^  Suspend Blockers:/{flag=0} flag{print}' | head -n 60
            echo "===ALARMS==="
            dumpsys alarm 2>/dev/null | grep -E "wakeups:" | head -n 80
        """.trimIndent()

        val res = RootShell.execRoot(script)
        val sections = splitSections(res.out)
        val doze = KernelParsers.parseDumpsysDeviceIdle(
            lines = sections["DOZE"].orEmpty(),
            constantsRaw = sections["DOZE_CONST"].orEmpty().firstOrNull().orEmpty(),
            whitelistLines = sections["DOZE_WL"].orEmpty()
        )
        val partials = KernelParsers.parseDumpsysPartialWakelocks(sections["PARTIAL_WL"].orEmpty())
        val alarms = KernelParsers.parseDumpsysTopAlarms(sections["ALARMS"].orEmpty(), limit = 25)
        AndroidPowerDozeState(
            loaded = true,
            doze = doze,
            partialWakelocks = partials,
            topAlarms = alarms,
            refreshedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun runDozeAction(action: String): String = withContext(Dispatchers.IO) {
        val allowed = setOf(
            "force-idle deep",
            "force-idle light",
            "step deep",
            "step light",
            "unforce",
            "enable all",
            "disable all"
        )
        if (action !in allowed) return@withContext "Invalid Doze action"
        val res = RootShell.execRoot("dumpsys deviceidle $action 2>&1")
        res.stdout.trim().ifBlank { if (res.success) "Doze: $action OK" else "Doze command failed" }
    }

    suspend fun setDozeConstants(constants: String): Boolean = withContext(Dispatchers.IO) {
        val clean = constants.trim().replace(Regex("[^a-zA-Z0-9_=.,]"), "")
        val cmd = if (clean.isEmpty()) {
            "settings delete global device_idle_constants"
        } else {
            "settings put global device_idle_constants ${RootShell.shellQuote(clean)}"
        }
        RootShell.execRoot(cmd).success
    }

    suspend fun setDozeWhitelist(packageName: String, add: Boolean): Boolean = withContext(Dispatchers.IO) {
        val safePkg = packageName.trim().replace(Regex("[^a-zA-Z0-9_.]"), "")
        if (safePkg.isEmpty()) return@withContext false
        val op = if (add) "+$safePkg" else "-$safePkg"
        RootShell.execRoot("dumpsys deviceidle whitelist $op 2>&1").success
    }

    /**
     * Fast bulk AppOps query (3 commands total instead of N per-package spawns!).
     * Returns sets of ignored packages for WAKE_LOCK, RUN_IN_BACKGROUND, RUN_ANY_IN_BACKGROUND.
     */
    data class BulkAppOpsIgnored(
        val wakeLockIgnored: Set<String> = emptySet(),
        val runInBgIgnored: Set<String> = emptySet(),
        val runAnyInBgIgnored: Set<String> = emptySet()
    )

    suspend fun loadBulkAppOpsIgnored(): BulkAppOpsIgnored = withContext(Dispatchers.IO) {
        val script = """
            echo "===WL_IGN==="
            cmd appops query-op --user 0 WAKE_LOCK ignore 2>/dev/null
            echo "===BG_IGN==="
            cmd appops query-op --user 0 RUN_IN_BACKGROUND ignore 2>/dev/null
            echo "===ANY_IGN==="
            cmd appops query-op --user 0 RUN_ANY_IN_BACKGROUND ignore 2>/dev/null
        """.trimIndent()
        val sections = splitSections(RootShell.execRoot(script).out)
        fun parsePkgs(lines: List<String>): Set<String> = lines.mapNotNull { line ->
            val tok = line.trim().substringBefore(':').substringBefore(' ').trim()
            tok.takeIf { it.contains('.') && !it.startsWith("Error", ignoreCase = true) }
        }.toSet()
        BulkAppOpsIgnored(
            wakeLockIgnored = parsePkgs(sections["WL_IGN"].orEmpty()),
            runInBgIgnored = parsePkgs(sections["BG_IGN"].orEmpty()),
            runAnyInBgIgnored = parsePkgs(sections["ANY_IGN"].orEmpty())
        )
    }

    suspend fun applyAppPowerRule(rule: AppPowerRule): Boolean = withContext(Dispatchers.IO) {
        val safePkg = rule.packageName.trim().replace(Regex("[^a-zA-Z0-9_.]"), "")
        if (safePkg.isEmpty()) return@withContext false
        val wlMode = if (rule.wakeLockAllowed) "allow" else "ignore"
        val bgMode = if (rule.runInBgAllowed) "allow" else "ignore"
        val anyBgMode = if (rule.runAnyInBgAllowed) "allow" else "ignore"
        val bucket = rule.standbyBucket.lowercase().takeIf {
            it in setOf("active", "working_set", "frequent", "rare", "restricted")
        } ?: "active"
        val qPkg = RootShell.shellQuote(safePkg)
        val cmd = """
            cmd appops set --user 0 $qPkg WAKE_LOCK $wlMode 2>/dev/null
            cmd appops set --user 0 $qPkg RUN_IN_BACKGROUND $bgMode 2>/dev/null
            cmd appops set --user 0 $qPkg RUN_ANY_IN_BACKGROUND $anyBgMode 2>/dev/null
            am set-standby-bucket --user 0 $qPkg $bucket 2>/dev/null || true
        """.trimIndent()
        RootShell.execRoot(cmd).success
    }

    // --- 8. Obsidian Kernel, KazeSU, SuSFS, NoMount & dmesg (1 roundtrip + cached config!) ---

    suspend fun loadObsidianIntegrity(): ObsidianIntegrityState = withContext(Dispatchers.IO) {
        val res = RootShell.execBest(
            """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            rd "${KernelPaths.PROC_VERSION}"; echo "banner=${'$'}V"
            rd "${KernelPaths.PROC_OSRELEASE}"; echo "uts=${'$'}V"
            echo "su_ver=$(timeout 1 /data/adb/ksud -V </dev/null 2>/dev/null || timeout 1 /data/adb/ksu/bin/ksud -V </dev/null 2>/dev/null)"
            echo "ksu_dir=$( ([ -d /data/adb/ksu ] || [ -x /data/adb/ksud ]) && echo 1 || echo 0 )"
            sus_bin=""
            for sb in /data/adb/ksu/bin/ksu_susfs /data/adb/modules/susfs4ksu/ksu_susfs /data/adb/modules/susfs4ksu/system/bin/ksu_susfs /system/bin/ksu_susfs; do
                if [ -x "${'$'}sb" ]; then sus_bin="${'$'}sb"; break; fi
            done
            if [ -n "${'$'}sus_bin" ]; then
                echo "susfs_ver=$(${'$'}sus_bin show version 2>/dev/null)"
            elif [ -r /data/adb/modules/susfs4ksu/module.prop ]; then
                echo "susfs_ver=$(grep -m1 '^version=' /data/adb/modules/susfs4ksu/module.prop 2>/dev/null | cut -d= -f2-)"
            else
                echo "susfs_ver="
            fi
            echo "nomount_live=$( (ls -d /data/adb/modules/*nomount* >/dev/null 2>&1 || dmesg 2>/dev/null | grep -qi 'nomount:.*loaded') && echo 1 || echo 0 )"
            echo "cpu_lse=$(grep -m1 -w 'atomics' /proc/cpuinfo >/dev/null 2>&1 && echo 1 || echo 0 )"
            echo "cpu_crc=$(grep -m1 -E 'crc32c?-arm64-ce' /proc/crypto >/dev/null 2>&1 && echo 1 || echo 0 )"
            echo "rq_stats_off=$( [ ! -d /sys/devices/system/cpu/cpu0/rq-stats ] && [ ! -d /sys/devices/system/cpu/rq-stats ] && echo 1 || echo 0 )"
            rd "${KernelPaths.SELINUX_ENFORCE}"; echo "selinux=${'$'}V"
            rd "${KernelPaths.ENTROPY_AVAIL}"; echo "entropy=${'$'}V"
            rd "${KernelPaths.PRINTK}"; echo "printk=${'$'}V"
            rd "${KernelPaths.policyDir(0)}/scaling_available_governors"; echo "govs=${'$'}V"
            rd "${KernelPaths.LPM_SLEEP_DISABLED}"; echo "lpm_dis=${'$'}V"
            rd "${KernelPaths.ADRENO_IDLER_ACTIVE}"; echo "idler=${'$'}V"
            rd "${KernelPaths.SDA_SCHEDULER}"; echo "sda_sched=${'$'}V"
            """.trimIndent()
        )
        val kv = parseKv(res.out)
        val kcfg = RootShell.readKernelConfigText()
        val banner = kv["banner"].orEmpty()
        val uts = kv["uts"].orEmpty()
        val ksuDetected = kv["ksu_dir"] == "1" || kcfg.contains("CONFIG_KSU=y")
        val susfsOut = kcfg.lineSequence()
            .filter { it.startsWith("CONFIG_KSU_SUSFS_") && it.endsWith("=y") }
            .map { it.removeSuffix("=y") }
            .toList()
        val isObsidian = banner.contains("Obsidian", ignoreCase = true) || uts.contains("Obsidian", ignoreCase = true)
        val bannerSpoofed = isObsidian && banner.isNotBlank() && uts.isNotBlank() && !banner.contains(uts)
        val susfsVer = kv["susfs_ver"].orEmpty().ifBlank {
            when {
                susfsOut.isNotEmpty() || kcfg.contains("CONFIG_KSU_SUSFS=y") -> "Enabled (${susfsOut.size} features)"
                bannerSpoofed -> "Active (Stealth Spoof)"
                else -> ""
            }
        }
        val nomount = kv["nomount_live"] == "1" || kcfg.contains("CONFIG_NOMOUNT=y")
        val easActive = kcfg.contains("CONFIG_DEFAULT_USE_ENERGY_AWARE=y") && !kcfg.contains("CONFIG_SCHED_CASS=y")
        val lpmActive = kv["lpm_dis"].orEmpty().trim().let { it.isNotEmpty() && !KernelParsers.parseKernelBool(it, true) }
        val idlerActive = kv["idler"].orEmpty().trim().let { it.isNotEmpty() && KernelParsers.parseKernelBool(it, false) }
        // Probe live hardware/kernel nodes because /proc/config.gz is intentionally spoofed to stock_defconfig for SuSFS stealth
        val lseActive = kv["cpu_lse"] == "1" || kcfg.contains("CONFIG_ARM64_LSE_ATOMICS=y")
        val crc32CeActive = kv["cpu_crc"] == "1" || kcfg.contains("CONFIG_CRYPTO_CRC32_ARM64_CE=y")
        val rqStatsOff = kv["rq_stats_off"] == "1" || (kcfg.isNotBlank() && !kcfg.contains("CONFIG_QCOM_RUN_QUEUE_STATS=y"))
        val (activeIoSched, _) = KernelParsers.parseBracketedList(kv["sda_sched"])
        val suVer = kv["su_ver"].orEmpty().ifBlank { RootShell.diagnostics.value.suVersion }

        ObsidianIntegrityState(
            kernelBanner = banner,
            utsRelease = uts,
            isObsidianKernel = isObsidian,
            rootGranted = RootShell.rootGranted.value,
            suVersion = suVer,
            ksuDetected = ksuDetected,
            susfsVersion = susfsVer,
            susfsFeatures = susfsOut,
            nomountDetected = nomount,
            selinuxEnforcing = kv["selinux"]?.trim() != "0",
            entropyAvail = kv["entropy"]?.toIntOrNull() ?: 0,
            printkLevel = kv["printk"].orEmpty(),
            availableGovernors = kv["govs"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() },
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            socHardware = Build.HARDWARE,
            easActive = easActive,
            lpmDeepSleepActive = lpmActive,
            adrenoIdlerActive = idlerActive,
            lseAtomicsActive = lseActive,
            crc32CeActive = crc32CeActive,
            rqStatsDisabled = rqStatsOff,
            defaultIoScheduler = activeIoSched
        )
    }

    suspend fun loadDmesg(tailLines: Int = 300): List<DmesgLine> = withContext(Dispatchers.IO) {
        val res = RootShell.execBest("dmesg -r 2>/dev/null | tail -n $tailLines || dmesg | tail -n $tailLines")
        KernelParsers.parseDmesgLines(res.out)
    }

    suspend fun captureLiveKnobsSnapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        val cpu = loadCpuFullState()
        val fixedPaths = listOf(
            KernelPaths.LPM_SLEEP_DISABLED,
            "${KernelPaths.KGSL_ROOT}/devfreq/governor",
            "${KernelPaths.KGSL_ROOT}/min_clock_mhz",
            "${KernelPaths.KGSL_ROOT}/max_clock_mhz",
            "${KernelPaths.KGSL_ROOT}/idle_timer",
            KernelPaths.ADRENO_IDLER_ACTIVE,
            KernelPaths.ADRENO_IDLER_DOWNDIFF,
            KernelPaths.ADRENO_IDLER_IDLEWAIT,
            KernelPaths.ADRENO_IDLER_WORKLOAD,
            "${KernelPaths.VM_ROOT}/swappiness",
            "${KernelPaths.VM_ROOT}/vfs_cache_pressure",
            KernelPaths.VM_STAT_INTERVAL,
            KernelPaths.VM_DIRTY_WRITEBACK,
            KernelPaths.TCP_CONG,
            KernelPaths.BOEFFLA_WL_ENABLED,
            KernelPaths.BOEFFLA_WL_SAFETY,
            KernelPaths.BOEFFLA_WL_LIST,
            KernelPaths.SYS_POWER_PM_ASYNC,
            KernelPaths.SYS_POWER_FREEZE_TIMEOUT
        )
        val map = LinkedHashMap<String, String>()
        for (c in cpu.clusters) {
            val pDir = KernelPaths.policyDir(c.policyId)
            map["$pDir/scaling_governor"] = c.governor
            if (c.minFreqKhz > 0) map["$pDir/scaling_min_freq"] = c.minFreqKhz.toString()
            if (c.maxFreqKhz > 0) map["$pDir/scaling_max_freq"] = c.maxFreqKhz.toString()
            for ((k, v) in c.governorParams) {
                if (k != "boost") {
                    map["${KernelPaths.policyGovDir(c.policyId, c.governor)}/$k"] = v
                }
            }
        }
        val extra = RootShell.readMultiple(fixedPaths)
        for (p in fixedPaths) {
            extra[p]?.let { map[p] = it }
        }
        val vib = loadVibrationState()
        if (vib.supported && vib.path.isNotBlank()) {
            if (vib.hasContNumBrk) map["${vib.path}/cont_num_brk"] = vib.contNumBrk.toString()
            if (vib.hasRamVbatComp) map["${vib.path}/ram_vbat_comp"] = if (vib.ramVbatComp) "1" else "0"
            if (vib.hasGain) map["${vib.path}/gain"] = vib.gain.toString()
            if (vib.hasUlevel) map["${vib.path}/ulevel"] = vib.ulevel.toString()
        }
        map
    }
}

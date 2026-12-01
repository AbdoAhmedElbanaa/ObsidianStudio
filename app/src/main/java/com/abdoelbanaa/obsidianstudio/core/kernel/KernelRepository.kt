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

        val misc = parseKv(sections["MISC"].orEmpty())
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
            idleTimer = kv["idle_timer"]?.toIntOrNull() ?: 80,
            pwrscale = kv["pwrscale"]?.trim() != "0",
            throttling = kv["throttling"]?.trim() != "0",
            busSplit = kv["bus_split"]?.trim() != "0",
            forceClkOn = kv["force_clk_on"]?.trim() == "1",
            forceBusOn = kv["force_bus_on"]?.trim() == "1",
            forceRailOn = kv["force_rail_on"]?.trim() == "1",
            forceNoNap = kv["force_no_nap"]?.trim() == "1",
            resetCount = kv["reset_count"]?.toIntOrNull() ?: 0,
            devfreqBuses = buses
        )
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
        RootShell.execBest(cmd).success
    }

    suspend fun compactZram(): Boolean = RootShell.writeNode("${KernelPaths.ZRAM0}/compact", "1", label = "ZRAM Compact")

    suspend fun dropCaches(level: Int = 3): Boolean = withContext(Dispatchers.IO) {
        RootShell.execBest("sync && echo $level > /proc/sys/vm/drop_caches").success
    }

    // --- 4. Display (KCAL & Anti-Flicker) + Haptics (AW8624) (1 single roundtrip!) ---

    suspend fun loadDisplayHapticsState(): DisplayHapticsState = withContext(Dispatchers.IO) {
        val script = """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            echo "===DH==="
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
            for h in ${KernelPaths.HAPTIC_CANDIDATES.joinToString(" ")}; do
                if [ -e "${'$'}h/gain" ] || [ -e "${'$'}h/ulevel" ] || [ -e "${'$'}h/activate" ]; then
                    echo "hap_path=${'$'}h"
                    rd "${'$'}h/gain"; echo "hap_gain=${'$'}V"
                    rd "${'$'}h/ulevel"; echo "hap_ulevel=${'$'}V"
                    rd "${'$'}h/f0"; echo "hap_f0=${'$'}V"
                    rd "${'$'}h/lra_resistance"; echo "hap_lra=${'$'}V"
                    rd "${'$'}h/ram_vbat_comp"; echo "hap_vbat=${'$'}V"
                    break
                fi
            done
        """.trimIndent()

        val res = RootShell.execBest(script)
        val sections = splitSections(res.out)
        val kv = parseKv(sections["DH"].orEmpty())

        val kcalSupported = kv["kcal_ok"] == "1"
        val rgbParts = kv["kcal"].orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        val afSupported = kv["af_ok"] == "1"
        val hapticDir = kv["hap_path"].orEmpty()

        DisplayHapticsState(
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
            maxBrightness = kv["bl_max"]?.toIntOrNull() ?: 4095,
            hapticSupported = hapticDir.isNotEmpty(),
            hapticPath = hapticDir,
            hapticGain = kv["hap_gain"].orEmpty(),
            hapticUlevel = kv["hap_ulevel"].orEmpty(),
            hapticF0 = kv["hap_f0"].orEmpty(),
            hapticLraResistance = kv["hap_lra"].orEmpty(),
            hapticVbatComp = kv["hap_vbat"].orEmpty()
        )
    }

    suspend fun triggerHapticTest(hapticPath: String, durationMs: Int): Boolean = withContext(Dispatchers.IO) {
        if (hapticPath.isBlank()) return@withContext false
        val q = RootShell.shellQuote(hapticPath)
        RootShell.execBest("echo $durationMs > $q/duration && echo 1 > $q/activate").success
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
        val res = RootShell.execBest("for m in /data /cache /system; do [ -d \$m ] && fstrim -v \$m 2>&1; done")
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

    suspend fun setMaxChargeCurrentMa(ma: Int): Boolean {
        val ua = ma.coerceIn(300, 6000) * 1000
        return RootShell.writeNode(
            "${KernelPaths.BATTERY_ROOT}/constant_charge_current_max",
            ua.toString(),
            label = "Max Charge Current (${ma}mA)"
        )
    }

    suspend fun loadTopWakelocks(): List<WakelockEntry> = withContext(Dispatchers.IO) {
        val lines = RootShell.readFile(KernelPaths.WAKEUP_SOURCES)?.lines().orEmpty()
        if (lines.isNotEmpty()) {
            return@withContext KernelParsers.parseWakeupSources(lines)
        }
        val res = RootShell.execBest(
            """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            for w in /sys/class/wakeup/wakeup*; do
                [ -d "${'$'}w" ] || continue
                rd "${'$'}w/name"; n="${'$'}V"
                rd "${'$'}w/active_count"; c="${'$'}V"
                rd "${'$'}w/total_time_ms"; t="${'$'}V"
                [ -n "${'$'}n" ] && [ "${'$'}{t:-0}" -gt 0 ] && echo "${'$'}n|${'$'}{c:-0}|${'$'}{t:-0}"
            done
            """.trimIndent()
        )
        res.out.mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            WakelockEntry(
                name = p[0],
                activeCount = p[1].toLongOrNull() ?: 0L,
                totalTimeMs = p[2].toLongOrNull() ?: 0L
            )
        }.sortedByDescending { it.totalTimeMs }.take(25)
    }

    // --- 8. Obsidian Kernel, KazeSU, SuSFS, NoMount & dmesg (1 roundtrip + cached config!) ---

    suspend fun loadObsidianIntegrity(): ObsidianIntegrityState = withContext(Dispatchers.IO) {
        val res = RootShell.execBest(
            """
            rd() { V=""; [ -r "${'$'}1" ] && read -r V < "${'$'}1" 2>/dev/null; }
            rd "${KernelPaths.PROC_VERSION}"; echo "banner=${'$'}V"
            rd "${KernelPaths.PROC_OSRELEASE}"; echo "uts=${'$'}V"
            echo "su_ver=$(su -v 2>/dev/null || su -V 2>/dev/null)"
            echo "ksu_dir=$( ([ -d /data/adb/ksu ] || [ -x /data/adb/ksud ]) && echo 1 || echo 0 )"
            echo "susfs_ver=$(/data/adb/ksu/bin/ksu_susfs show version 2>/dev/null)"
            rd "${KernelPaths.SELINUX_ENFORCE}"; echo "selinux=${'$'}V"
            rd "${KernelPaths.ENTROPY_AVAIL}"; echo "entropy=${'$'}V"
            rd "${KernelPaths.PRINTK}"; echo "printk=${'$'}V"
            rd "${KernelPaths.policyDir(0)}/scaling_available_governors"; echo "govs=${'$'}V"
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
        val susfsVer = kv["susfs_ver"].orEmpty().ifBlank {
            if (susfsOut.isNotEmpty() || kcfg.contains("CONFIG_KSU_SUSFS=y")) "Enabled (${susfsOut.size} features)" else ""
        }
        val nomount = kcfg.contains("CONFIG_NOMOUNT=y")

        ObsidianIntegrityState(
            kernelBanner = banner,
            utsRelease = uts,
            isObsidianKernel = banner.contains("Obsidian", ignoreCase = true) || uts.contains("Obsidian", ignoreCase = true),
            rootGranted = RootShell.rootGranted.value,
            suVersion = kv["su_ver"].orEmpty(),
            ksuDetected = ksuDetected,
            susfsVersion = susfsVer,
            susfsFeatures = susfsOut,
            nomountDetected = nomount,
            selinuxEnforcing = kv["selinux"]?.trim() != "0",
            entropyAvail = kv["entropy"]?.toIntOrNull() ?: 0,
            printkLevel = kv["printk"].orEmpty(),
            availableGovernors = kv["govs"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() },
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            socHardware = Build.HARDWARE
        )
    }

    suspend fun loadDmesg(tailLines: Int = 300): List<DmesgLine> = withContext(Dispatchers.IO) {
        val res = RootShell.execBest("dmesg -r 2>/dev/null | tail -n $tailLines || dmesg | tail -n $tailLines")
        KernelParsers.parseDmesgLines(res.out)
    }

    suspend fun captureLiveKnobsSnapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        val cpu = loadCpuFullState()
        val fixedPaths = listOf(
            "${KernelPaths.KGSL_ROOT}/devfreq/governor",
            "${KernelPaths.KGSL_ROOT}/min_clock_mhz",
            "${KernelPaths.KGSL_ROOT}/max_clock_mhz",
            "${KernelPaths.VM_ROOT}/swappiness",
            "${KernelPaths.VM_ROOT}/vfs_cache_pressure",
            KernelPaths.MGLRU_ENABLED,
            KernelPaths.TCP_CONG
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
        map
    }
}

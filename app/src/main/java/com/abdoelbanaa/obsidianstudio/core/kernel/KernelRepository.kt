package com.abdoelbanaa.obsidianstudio.core.kernel

import android.os.Build
import com.abdoelbanaa.obsidianstudio.core.model.*
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class KernelRepository {

    // --- 1. CPU & 14 Governors + Boost + Idle + SchedTune / UCLAMP ---

    suspend fun loadCpuFullState(): CpuFullState = withContext(Dispatchers.IO) {
        val policyEntries = RootShell.listDir(KernelPaths.CPUFREQ_ROOT)
            .filter { it.startsWith("policy") }
            .mapNotNull { it.removePrefix("policy").toIntOrNull() }
            .sorted()
            .ifEmpty { listOf(0, 6) }

        val clusters = policyEntries.map { pid ->
            val pDir = KernelPaths.policyDir(pid)
            val gov = RootShell.readFile("$pDir/scaling_governor").orEmpty().ifBlank { "schedutil" }
            val availGovs = RootShell.readFile("$pDir/scaling_available_governors")
                .orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }
            val availFreqs = RootShell.readFile("$pDir/scaling_available_frequencies")
                .orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
            val curFreq = RootShell.readFile("$pDir/scaling_cur_freq")?.toIntOrNull() ?: 0
            val minFreq = RootShell.readFile("$pDir/scaling_min_freq")?.toIntOrNull() ?: (availFreqs.firstOrNull() ?: 0)
            val maxFreq = RootShell.readFile("$pDir/scaling_max_freq")?.toIntOrNull() ?: (availFreqs.lastOrNull() ?: 0)
            val hwMin = RootShell.readFile("$pDir/cpuinfo_min_freq")?.toIntOrNull() ?: minFreq
            val hwMax = RootShell.readFile("$pDir/cpuinfo_max_freq")?.toIntOrNull() ?: maxFreq
            val relatedCores = RootShell.readFile("$pDir/related_cpus")
                .orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
                .ifEmpty { if (pid == 0) listOf(0, 1, 2, 3, 4, 5) else listOf(6, 7) }

            val govParams = readGovernorParams(pid, gov)
            val tisRaw = RootShell.readFile("$pDir/stats/time_in_state")?.lines().orEmpty()
            val tis = KernelParsers.parseTimeInState(tisRaw)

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
                governorParams = govParams,
                timeInState = tis
            )
        }

        val coreOnline = LinkedHashMap<Int, Boolean>()
        for (c in 0..7) {
            val v = RootShell.readFile("${KernelPaths.CPU_ROOT}/cpu$c/online")
            coreOnline[c] = (v == null || v.trim() != "0")
        }

        val cpuidleGov = RootShell.readFile(KernelPaths.CPUIDLE_GOV).orEmpty()
        val cpuidleAvail = RootShell.readFile(KernelPaths.CPUIDLE_AVAIL)
            .orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }

        val boostSupported = RootShell.exists(KernelPaths.CPU_BOOST_MS)
        val boostMs = if (boostSupported) RootShell.readFile(KernelPaths.CPU_BOOST_MS)?.toIntOrNull() ?: 0 else 0
        val boostFreq = if (boostSupported) RootShell.readFile(KernelPaths.CPU_BOOST_FREQ).orEmpty() else ""
        val boostSched = if (boostSupported) RootShell.readFile(KernelPaths.CPU_BOOST_SCHED)?.toIntOrNull() ?: 0 else 0

        val msmPerfSupported = RootShell.exists(KernelPaths.MSM_PERF_MIN)
        val msmMin = if (msmPerfSupported) RootShell.readFile(KernelPaths.MSM_PERF_MIN).orEmpty() else ""
        val msmMax = if (msmPerfSupported) RootShell.readFile(KernelPaths.MSM_PERF_MAX).orEmpty() else ""

        val stuneNames = listOf("top-app", "foreground", "background", "rt")
        val stuneGroups = stuneNames.mapNotNull { name ->
            val dir = "${KernelPaths.STUNE_ROOT}/$name"
            val boostPath = "$dir/schedtune.boost"
            if (!RootShell.exists(boostPath)) return@mapNotNull null
            StuneGroupState(
                name = name,
                path = dir,
                boost = RootShell.readFile(boostPath)?.toIntOrNull() ?: 0,
                preferIdle = RootShell.readFile("$dir/schedtune.prefer_idle")?.trim() == "1"
            )
        }

        val uclampGroups = stuneNames.mapNotNull { name ->
            val dir = "${KernelPaths.CPUCTL_ROOT}/$name"
            val minPath = "$dir/cpu.uclamp.min"
            if (!RootShell.exists(minPath)) return@mapNotNull null
            UclampGroupState(
                name = name,
                path = dir,
                minPct = RootShell.readFile(minPath).orEmpty(),
                maxPct = RootShell.readFile("$dir/cpu.uclamp.max").orEmpty()
            )
        }

        val schedKeys = listOf(
            "sched_child_runs_first",
            "sched_autogroup_enabled",
            "sched_latency_ns",
            "sched_min_granularity_ns",
            "sched_migration_cost_ns",
            "sched_nr_migrate"
        )
        val schedSysctls = LinkedHashMap<String, String>()
        for (k in schedKeys) {
            val v = RootShell.readFile("/proc/sys/kernel/$k")
            if (v != null) schedSysctls[k] = v
        }

        CpuFullState(
            clusters = clusters,
            coreOnline = coreOnline,
            cpuidleGov = cpuidleGov,
            availableCpuidleGovs = cpuidleAvail,
            inputBoostSupported = boostSupported,
            inputBoostMs = boostMs,
            inputBoostFreq = boostFreq,
            schedBoostOnInput = boostSched,
            msmPerfSupported = msmPerfSupported,
            msmPerfMinFreq = msmMin,
            msmPerfMaxFreq = msmMax,
            stuneGroups = stuneGroups,
            uclampGroups = uclampGroups,
            schedSysctls = schedSysctls
        )
    }

    suspend fun readGovernorParams(policyId: Int, governor: String): Map<String, String> = withContext(Dispatchers.IO) {
        val govDir = KernelPaths.policyGovDir(policyId, governor)
        val altDir = "${KernelPaths.CPUFREQ_ROOT}/$governor"
        val targetDir = when {
            RootShell.exists(govDir) -> govDir
            RootShell.exists(altDir) -> altDir
            else -> return@withContext emptyMap()
        }
        val qDir = RootShell.shellQuote(targetDir)
        val res = RootShell.exec(
            """
            for f in $qDir/*; do
                [ -f "${'$'}f" ] || continue
                name="${'$'}{f##*/}"
                val=$(cat "${'$'}f" 2>/dev/null | tr '\n' ' ')
                echo "${'$'}name=${'$'}val"
            done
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
        val ok = RootShell.writeNode(pPath, governor, label = "policy$policyId governor")
        if (ok) return true
        return RootShell.writeNode(
            "${KernelPaths.CPU_ROOT}/cpu$policyId/cpufreq/scaling_governor",
            governor,
            label = "cpu$policyId governor"
        )
    }

    suspend fun setClusterFreqBounds(policyId: Int, minKhz: Int? = null, maxKhz: Int? = null): Boolean {
        var ok = true
        val cores = if (policyId == 0) listOf(0, 1, 2, 3, 4, 5) else listOf(6, 7)
        if (maxKhz != null) {
            if (RootShell.exists(KernelPaths.MSM_PERF_MAX)) {
                val msmStr = cores.joinToString(" ") { "$it:$maxKhz" }
                RootShell.writeNode(KernelPaths.MSM_PERF_MAX, msmStr, label = "msm_perf max", recordAudit = false)
            }
            ok = ok && RootShell.writeNode(
                "${KernelPaths.policyDir(policyId)}/scaling_max_freq",
                maxKhz.toString(),
                label = "policy$policyId max_freq"
            )
        }
        if (minKhz != null) {
            if (RootShell.exists(KernelPaths.MSM_PERF_MIN)) {
                val msmStr = cores.joinToString(" ") { "$it:$minKhz" }
                RootShell.writeNode(KernelPaths.MSM_PERF_MIN, msmStr, label = "msm_perf min", recordAudit = false)
            }
            ok = ok && RootShell.writeNode(
                "${KernelPaths.policyDir(policyId)}/scaling_min_freq",
                minKhz.toString(),
                label = "policy$policyId min_freq"
            )
        }
        return ok
    }

    suspend fun setGovernorParam(policyId: Int, governor: String, param: String, value: String): Boolean {
        val perPolicy = "${KernelPaths.policyGovDir(policyId, governor)}/$param"
        val global = "${KernelPaths.CPUFREQ_ROOT}/$governor/$param"
        val path = if (RootShell.exists(perPolicy)) perPolicy else global
        return RootShell.writeNode(path, value, label = "$governor/$param (policy$policyId)")
    }

    // --- 2. GPU (Adreno 618 KGSL) & Devfreq ---

    suspend fun loadGpuDevfreqState(): GpuDevfreqState = withContext(Dispatchers.IO) {
        val root = KernelPaths.KGSL_ROOT
        if (!RootShell.exists(root)) return@withContext GpuDevfreqState(supported = false)

        val freqsMhz = RootShell.readFile("$root/freq_table_mhz")
            .orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
        val availGovs = RootShell.readFile("$root/devfreq/available_governors")
            .orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }

        val busNames = RootShell.listDir(KernelPaths.DEVFREQ_ROOT)
            .filter {
                it.contains("cpubw") || it.contains("llccbw") || it.contains("gpubw") ||
                    it.contains("memlat") || it.contains("cdspl3") || it.contains("bimc") ||
                    it.contains("kgsl")
            }
        val buses = busNames.map { name ->
            val bPath = "${KernelPaths.DEVFREQ_ROOT}/$name"
            DevfreqBusState(
                name = name,
                path = bPath,
                curFreq = RootShell.readFile("$bPath/cur_freq")?.toLongOrNull() ?: 0L,
                minFreq = RootShell.readFile("$bPath/min_freq")?.toLongOrNull() ?: 0L,
                maxFreq = RootShell.readFile("$bPath/max_freq")?.toLongOrNull() ?: 0L,
                governor = RootShell.readFile("$bPath/governor").orEmpty(),
                availableGovernors = RootShell.readFile("$bPath/available_governors")
                    .orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() },
                availableFreqs = RootShell.readFile("$bPath/available_frequencies")
                    .orEmpty().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.sorted()
            )
        }

        GpuDevfreqState(
            supported = true,
            model = RootShell.readFile("$root/gpu_model").orEmpty().ifBlank { "Adreno 618" },
            curClockMhz = RootShell.readFile("$root/clock_mhz")?.toIntOrNull() ?: 0,
            minClockMhz = RootShell.readFile("$root/min_clock_mhz")?.toIntOrNull() ?: (freqsMhz.firstOrNull() ?: 0),
            maxClockMhz = RootShell.readFile("$root/max_clock_mhz")?.toIntOrNull() ?: (freqsMhz.lastOrNull() ?: 0),
            availableFreqsMhz = freqsMhz,
            busyPct = RootShell.readFile("$root/gpu_busy_percentage")?.replace("%", "")?.trim()?.toFloatOrNull() ?: 0f,
            tempC = KernelParsers.normalizeThermalTempC(RootShell.readFile("$root/temp")?.toLongOrNull()),
            minPwrlevel = RootShell.readFile("$root/min_pwrlevel")?.toIntOrNull() ?: 0,
            maxPwrlevel = RootShell.readFile("$root/max_pwrlevel")?.toIntOrNull() ?: 0,
            thermalPwrlevel = RootShell.readFile("$root/thermal_pwrlevel")?.toIntOrNull() ?: 0,
            numPwrlevels = RootShell.readFile("$root/num_pwrlevels")?.toIntOrNull() ?: freqsMhz.size,
            governor = RootShell.readFile("$root/devfreq/governor").orEmpty(),
            availableGovernors = availGovs,
            idleTimer = RootShell.readFile("$root/idle_timer")?.toIntOrNull() ?: 80,
            pwrscale = RootShell.readFile("$root/pwrscale")?.trim() != "0",
            throttling = RootShell.readFile("$root/throttling")?.trim() != "0",
            busSplit = RootShell.readFile("$root/bus_split")?.trim() != "0",
            forceClkOn = RootShell.readFile("$root/force_clk_on")?.trim() == "1",
            forceBusOn = RootShell.readFile("$root/force_bus_on")?.trim() == "1",
            forceRailOn = RootShell.readFile("$root/force_rail_on")?.trim() == "1",
            forceNoNap = RootShell.readFile("$root/force_no_nap")?.trim() == "1",
            resetCount = RootShell.readFile("$root/reset_count")?.toIntOrNull() ?: 0,
            devfreqBuses = buses
        )
    }

    // --- 3. Memory, ZRAM, MGLRU, PSI, VM ---

    suspend fun loadMemoryZramState(): MemoryZramState = withContext(Dispatchers.IO) {
        val memLines = RootShell.readFile(KernelPaths.PROC_MEMINFO)?.lines().orEmpty()
        val mem = KernelParsers.parseMemInfo(memLines)

        val zramExists = RootShell.exists(KernelPaths.ZRAM0)
        val zramDiskMb = if (zramExists) {
            ((RootShell.readFile("${KernelPaths.ZRAM0}/disksize")?.toLongOrNull() ?: 0L) / (1024L * 1024L)).toInt()
        } else 0
        val (zramAlgo, zramAlgos) = if (zramExists) {
            KernelParsers.parseBracketedList(RootShell.readFile("${KernelPaths.ZRAM0}/comp_algorithm"))
        } else "" to emptyList()
        val mmStat = if (zramExists) KernelParsers.parseZramMmStat(RootShell.readFile("${KernelPaths.ZRAM0}/mm_stat"))
        else ZramMmStatParsed()

        val mglruExists = RootShell.exists(KernelPaths.MGLRU_ENABLED)
        val mglruRaw = if (mglruExists) RootShell.readFile(KernelPaths.MGLRU_ENABLED).orEmpty().trim() else ""
        val mglruMask = when {
            mglruRaw.startsWith("0x", ignoreCase = true) -> mglruRaw.drop(2).toIntOrNull(16) ?: 0
            mglruRaw.equals("y", ignoreCase = true) -> 7
            else -> mglruRaw.toIntOrNull() ?: 0
        }
        val mglruTtl = if (mglruExists) RootShell.readFile(KernelPaths.MGLRU_MIN_TTL)?.toIntOrNull() ?: 0 else 0

        val psiCpu = KernelParsers.parsePsi(RootShell.readFile(KernelPaths.PSI_CPU)?.lines().orEmpty())
        val psiMem = KernelParsers.parsePsi(RootShell.readFile(KernelPaths.PSI_MEM)?.lines().orEmpty())
        val psiIo = KernelParsers.parsePsi(RootShell.readFile(KernelPaths.PSI_IO)?.lines().orEmpty())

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
        val vmMap = LinkedHashMap<String, String>()
        for (k in vmKeys) {
            val v = RootShell.readFile("${KernelPaths.VM_ROOT}/$k")
            if (v != null) vmMap[k] = v
        }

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
        RootShell.exec(cmd).success
    }

    suspend fun compactZram(): Boolean = RootShell.writeNode("${KernelPaths.ZRAM0}/compact", "1", label = "ZRAM Compact")

    suspend fun dropCaches(level: Int = 3): Boolean = withContext(Dispatchers.IO) {
        RootShell.exec("sync && echo $level > /proc/sys/vm/drop_caches").success
    }

    // --- 4. Display (KCAL & Anti-Flicker) + Haptics (AW8624) ---

    suspend fun loadDisplayHapticsState(): DisplayHapticsState = withContext(Dispatchers.IO) {
        val kcalSupported = RootShell.exists(KernelPaths.KCAL_ROOT)
        val rgbParts = if (kcalSupported) {
            RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal").orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        } else emptyList()

        val afSupported = RootShell.exists(KernelPaths.ANTI_FLICKER_ROOT)
        val panelInfo = KernelPaths.PANEL_INFO_CANDIDATES.firstNotNullOfOrNull { RootShell.readFile(it) }.orEmpty()
        val blDir = KernelPaths.BACKLIGHT_CANDIDATES.firstOrNull { RootShell.exists(it) }

        val hapticDir = KernelPaths.HAPTIC_CANDIDATES.firstOrNull {
            RootShell.exists("$it/gain") || RootShell.exists("$it/ulevel") || RootShell.exists("$it/activate")
        }.orEmpty()

        DisplayHapticsState(
            kcalSupported = kcalSupported,
            kcalEnabled = if (kcalSupported) RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal_enable")?.trim() != "0" else false,
            kcalRed = rgbParts.getOrNull(0) ?: 256,
            kcalGreen = rgbParts.getOrNull(1) ?: 256,
            kcalBlue = rgbParts.getOrNull(2) ?: 256,
            kcalMin = if (kcalSupported) RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal_min")?.toIntOrNull() ?: 35 else 35,
            kcalSat = if (kcalSupported) RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal_sat")?.toIntOrNull() ?: 255 else 255,
            kcalVal = if (kcalSupported) RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal_val")?.toIntOrNull() ?: 255 else 255,
            kcalCont = if (kcalSupported) RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal_cont")?.toIntOrNull() ?: 255 else 255,
            kcalHue = if (kcalSupported) RootShell.readFile("${KernelPaths.KCAL_ROOT}/kcal_hue")?.toIntOrNull() ?: 0 else 0,
            antiFlickerSupported = afSupported,
            antiFlickerMode = if (afSupported) RootShell.readFile("${KernelPaths.ANTI_FLICKER_ROOT}/mode")?.toIntOrNull() ?: 0 else 0,
            antiFlickerDc = if (afSupported) RootShell.readFile("${KernelPaths.ANTI_FLICKER_ROOT}/dc")?.toIntOrNull() ?: 0 else 0,
            antiFlickerThreshold = if (afSupported) RootShell.readFile("${KernelPaths.ANTI_FLICKER_ROOT}/threshold")?.toIntOrNull() ?: 0 else 0,
            antiFlickerStatus = if (afSupported) RootShell.readFile("${KernelPaths.ANTI_FLICKER_ROOT}/status").orEmpty() else "",
            panelInfo = panelInfo,
            brightness = if (blDir != null) RootShell.readFile("$blDir/brightness")?.toIntOrNull() ?: 0 else 0,
            maxBrightness = if (blDir != null) RootShell.readFile("$blDir/max_brightness")?.toIntOrNull() ?: 4095 else 4095,
            hapticSupported = hapticDir.isNotEmpty(),
            hapticPath = hapticDir,
            hapticGain = if (hapticDir.isNotEmpty()) RootShell.readFile("$hapticDir/gain").orEmpty() else "",
            hapticUlevel = if (hapticDir.isNotEmpty()) RootShell.readFile("$hapticDir/ulevel").orEmpty() else "",
            hapticF0 = if (hapticDir.isNotEmpty()) RootShell.readFile("$hapticDir/f0").orEmpty() else "",
            hapticLraResistance = if (hapticDir.isNotEmpty()) RootShell.readFile("$hapticDir/lra_resistance").orEmpty() else "",
            hapticVbatComp = if (hapticDir.isNotEmpty()) RootShell.readFile("$hapticDir/ram_vbat_comp").orEmpty() else ""
        )
    }

    suspend fun triggerHapticTest(hapticPath: String, durationMs: Int): Boolean = withContext(Dispatchers.IO) {
        if (hapticPath.isBlank()) return@withContext false
        val q = RootShell.shellQuote(hapticPath)
        RootShell.exec("echo $durationMs > $q/duration && echo 1 > $q/activate").success
    }

    // --- 5. Storage / I/O / F2FS + Network / TCP / WireGuard ---

    suspend fun loadStorageNetworkState(): StorageNetworkState = withContext(Dispatchers.IO) {
        val blocks = KernelPaths.BLOCK_CANDIDATES.mapNotNull { dev ->
            val qPath = "/sys/block/$dev/queue"
            if (!RootShell.exists("$qPath/scheduler")) return@mapNotNull null
            val (activeSched, availScheds) = KernelParsers.parseBracketedList(RootShell.readFile("$qPath/scheduler"))
            BlockDeviceState(
                name = dev,
                path = qPath,
                scheduler = activeSched,
                availableSchedulers = availScheds,
                readAheadKb = RootShell.readFile("$qPath/read_ahead_kb")?.toIntOrNull() ?: 128,
                nrRequests = RootShell.readFile("$qPath/nr_requests")?.toIntOrNull() ?: 128,
                ioStats = RootShell.readFile("$qPath/iostats")?.trim() == "1",
                addRandom = RootShell.readFile("$qPath/add_random")?.trim() == "1",
                rqAffinity = RootShell.readFile("$qPath/rq_affinity")?.toIntOrNull() ?: 1,
                nomerges = RootShell.readFile("$qPath/nomerges")?.toIntOrNull() ?: 0
            )
        }

        val f2fsNodes = RootShell.listDir(KernelPaths.F2FS_ROOT).mapNotNull { entry ->
            val path = "${KernelPaths.F2FS_ROOT}/$entry"
            if (!RootShell.exists("$path/gc_urgent")) return@mapNotNull null
            F2fsNodeState(
                name = entry,
                path = path,
                gcUrgent = RootShell.readFile("$path/gc_urgent")?.toIntOrNull() ?: 0,
                discardGranularity = RootShell.readFile("$path/discard_granularity")?.toIntOrNull() ?: 16,
                cpInterval = RootShell.readFile("$path/cp_interval")?.toIntOrNull() ?: 60
            )
        }

        val tcpCong = RootShell.readFile(KernelPaths.TCP_CONG).orEmpty().ifBlank { "cubic" }
        val tcpAvail = RootShell.readFile(KernelPaths.TCP_AVAIL_CONG)
            .orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }
        val qdisc = RootShell.readFile(KernelPaths.DEFAULT_QDISC).orEmpty()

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
        val netSysctls = LinkedHashMap<String, String>()
        for ((k, p) in netPaths) {
            val v = RootShell.readFile(p)
            if (v != null) netSysctls[k] = v
        }

        val bpfJit = RootShell.readFile(KernelPaths.BPF_JIT_ENABLE).orEmpty()
        val wgIfaces = RootShell.exec("ip -o link show type wireguard 2>/dev/null | awk -F': ' '{print \$2}'").out
            .filter { it.isNotBlank() }
        val (rxB, txB) = KernelParsers.parseNetDevTotals(RootShell.readFile(KernelPaths.PROC_NET_DEV)?.lines().orEmpty())

        StorageNetworkState(
            blockDevices = blocks,
            f2fsNodes = f2fsNodes,
            tcpCongestion = tcpCong,
            availableTcpCongestions = tcpAvail,
            defaultQdisc = qdisc,
            netSysctls = netSysctls,
            bpfJitEnabled = bpfJit,
            wireGuardInterfaces = wgIfaces,
            rxTotalMb = rxB / (1024f * 1024f),
            txTotalMb = txB / (1024f * 1024f)
        )
    }

    suspend fun runFstrim(): String = withContext(Dispatchers.IO) {
        val res = RootShell.exec("for m in /data /cache /system; do [ -d \$m ] && fstrim -v \$m 2>&1; done")
        res.stdout.ifBlank { "FSTRIM completed." }
    }

    // --- 6. Thermal ---

    suspend fun loadThermalFullState(): ThermalFullState = withContext(Dispatchers.IO) {
        val res = RootShell.exec(
            """
            for z in /sys/class/thermal/thermal_zone*; do
                [ -d "${'$'}z" ] || continue
                t=$(cat "${'$'}z/type" 2>/dev/null)
                v=$(cat "${'$'}z/temp" 2>/dev/null)
                p=$(cat "${'$'}z/policy" 2>/dev/null)
                a=$(cat "${'$'}z/available_policies" 2>/dev/null)
                [ -n "${'$'}t" ] && [ -n "${'$'}v" ] && echo "${'$'}{z##*/thermal_zone}|${'$'}t|${'$'}v|${'$'}p|${'$'}a"
            done
            """.trimIndent()
        )
        val zones = res.out.mapNotNull { line ->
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

        val sconfigSupported = RootShell.exists(KernelPaths.XIAOMI_THERMAL_SCONFIG)
        val sconfig = if (sconfigSupported) RootShell.readFile(KernelPaths.XIAOMI_THERMAL_SCONFIG)?.toIntOrNull() ?: 0 else 0

        ThermalFullState(
            zones = zones,
            xiaomiSconfigSupported = sconfigSupported,
            xiaomiSconfig = sconfig
        )
    }

    // --- 7. Battery Controls & Wakelocks ---

    suspend fun setChargeBypass(suspendCharging: Boolean): Boolean {
        val target = if (suspendCharging) "1" else "0"
        val p1 = "${KernelPaths.BATTERY_ROOT}/input_suspend"
        if (RootShell.exists(p1)) {
            return RootShell.writeNode(p1, target, label = "Charge Bypass (input_suspend)")
        }
        val p2 = "${KernelPaths.BATTERY_ROOT}/charging_enabled"
        if (RootShell.exists(p2)) {
            return RootShell.writeNode(p2, if (suspendCharging) "0" else "1", label = "Charging Enabled")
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
        val res = RootShell.exec(
            """
            for w in /sys/class/wakeup/wakeup*; do
                [ -d "${'$'}w" ] || continue
                n=$(cat "${'$'}w/name" 2>/dev/null)
                c=$(cat "${'$'}w/active_count" 2>/dev/null)
                t=$(cat "${'$'}w/total_time_ms" 2>/dev/null)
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

    // --- 8. Obsidian Kernel, KazeSU, SuSFS, NoMount & dmesg ---

    suspend fun loadObsidianIntegrity(): ObsidianIntegrityState = withContext(Dispatchers.IO) {
        val banner = RootShell.readFile(KernelPaths.PROC_VERSION).orEmpty()
        val uts = RootShell.readFile(KernelPaths.PROC_OSRELEASE).orEmpty()
        val suVer = RootShell.exec("su -v 2>/dev/null || su -V 2>/dev/null").stdout.trim()
        val kcfg = RootShell.readKernelConfigText()
        val ksuDetected = RootShell.exec("[ -d /data/adb/ksu ] || [ -x /data/adb/ksud ]").success || kcfg.contains("CONFIG_KSU=y")
        val susfsOut = kcfg.lineSequence()
            .filter { it.startsWith("CONFIG_KSU_SUSFS_") && it.endsWith("=y") }
            .map { it.removeSuffix("=y") }
            .toList()
        val susfsVer = RootShell.exec("/data/adb/ksu/bin/ksu_susfs show version 2>/dev/null").stdout.trim()
            .ifBlank {
                if (susfsOut.isNotEmpty() || kcfg.contains("CONFIG_KSU_SUSFS=y")) "Enabled (${susfsOut.size} features)" else ""
            }
        val nomount = kcfg.contains("CONFIG_NOMOUNT=y")
        val selinux = RootShell.readFile(KernelPaths.SELINUX_ENFORCE)?.trim() != "0"
        val entropy = RootShell.readFile(KernelPaths.ENTROPY_AVAIL)?.toIntOrNull() ?: 0
        val printk = RootShell.readFile(KernelPaths.PRINTK).orEmpty()
        val availGovs = RootShell.readFile("${KernelPaths.policyDir(0)}/scaling_available_governors")
            .orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }

        ObsidianIntegrityState(
            kernelBanner = banner,
            utsRelease = uts,
            isObsidianKernel = banner.contains("Obsidian", ignoreCase = true) || uts.contains("Obsidian", ignoreCase = true),
            rootGranted = RootShell.rootGranted.value,
            suVersion = suVer,
            ksuDetected = ksuDetected,
            susfsVersion = susfsVer,
            susfsFeatures = susfsOut,
            nomountDetected = nomount,
            selinuxEnforcing = selinux,
            entropyAvail = entropy,
            printkLevel = printk,
            availableGovernors = availGovs,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            socHardware = Build.HARDWARE
        )
    }

    suspend fun loadDmesg(tailLines: Int = 300): List<DmesgLine> = withContext(Dispatchers.IO) {
        val res = RootShell.exec("dmesg -r 2>/dev/null | tail -n $tailLines || dmesg | tail -n $tailLines")
        KernelParsers.parseDmesgLines(res.out)
    }

    suspend fun captureLiveKnobsSnapshot(): Map<String, String> = withContext(Dispatchers.IO) {
        val map = LinkedHashMap<String, String>()
        for (pid in listOf(0, 6)) {
            val pDir = KernelPaths.policyDir(pid)
            val gov = RootShell.readFile("$pDir/scaling_governor") ?: continue
            map["$pDir/scaling_governor"] = gov
            RootShell.readFile("$pDir/scaling_min_freq")?.let { map["$pDir/scaling_min_freq"] = it }
            RootShell.readFile("$pDir/scaling_max_freq")?.let { map["$pDir/scaling_max_freq"] = it }
            for ((k, v) in readGovernorParams(pid, gov)) {
                if (k != "boost") {
                    map["${KernelPaths.policyGovDir(pid, gov)}/$k"] = v
                }
            }
        }
        RootShell.readFile(KernelPaths.CPUIDLE_GOV)?.let { map[KernelPaths.CPUIDLE_GOV] = it }
        RootShell.readFile("${KernelPaths.KGSL_ROOT}/devfreq/governor")?.let { map["${KernelPaths.KGSL_ROOT}/devfreq/governor"] = it }
        RootShell.readFile("${KernelPaths.KGSL_ROOT}/min_clock_mhz")?.let { map["${KernelPaths.KGSL_ROOT}/min_clock_mhz"] = it }
        RootShell.readFile("${KernelPaths.KGSL_ROOT}/max_clock_mhz")?.let { map["${KernelPaths.KGSL_ROOT}/max_clock_mhz"] = it }
        RootShell.readFile("${KernelPaths.VM_ROOT}/swappiness")?.let { map["${KernelPaths.VM_ROOT}/swappiness"] = it }
        RootShell.readFile("${KernelPaths.VM_ROOT}/vfs_cache_pressure")?.let { map["${KernelPaths.VM_ROOT}/vfs_cache_pressure"] = it }
        RootShell.readFile(KernelPaths.MGLRU_ENABLED)?.let { map[KernelPaths.MGLRU_ENABLED] = it }
        RootShell.readFile(KernelPaths.TCP_CONG)?.let { map[KernelPaths.TCP_CONG] = it }
        map
    }
}

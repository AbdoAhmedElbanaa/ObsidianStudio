package com.abdoelbanaa.obsidianstudio.core.ai

import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object KernelAiBridge {

    const val ROOT = "/sys/kernel/obsidian_ai"

    suspend fun readTelemetry(): KernelAiTelemetry = withContext(Dispatchers.IO) {
        if (!RootShell.exists("$ROOT/state")) {
            return@withContext KernelAiTelemetry(available = false)
        }
        val res = if (RootShell.rootGranted.value) {
            RootShell.execRoot(
                """
            echo "===CFG==="
            echo "enabled=$(cat $ROOT/enabled 2>/dev/null)"
            echo "mode=$(cat $ROOT/mode 2>/dev/null)"
            echo "interval=$(cat $ROOT/sample_interval_ms 2>/dev/null)"
            echo "hyst=$(cat $ROOT/hysteresis_ms 2>/dev/null)"
            echo "override=$(cat $ROOT/override_class 2>/dev/null)"
            echo "weights=$(cat $ROOT/weights 2>/dev/null)"
            echo "===STATE==="
            cat $ROOT/state 2>/dev/null
            echo "===FEAT==="
            cat $ROOT/features 2>/dev/null
            echo "===STATS==="
            cat $ROOT/stats 2>/dev/null
                """.trimIndent()
            )
        } else {
            RootShell.exec(
                """
            echo "===CFG==="
            echo "enabled=$(cat $ROOT/enabled 2>/dev/null)"
            echo "mode=$(cat $ROOT/mode 2>/dev/null)"
            echo "interval=$(cat $ROOT/sample_interval_ms 2>/dev/null)"
            echo "hyst=$(cat $ROOT/hysteresis_ms 2>/dev/null)"
            echo "override=$(cat $ROOT/override_class 2>/dev/null)"
            echo "weights=$(cat $ROOT/weights 2>/dev/null)"
            echo "===STATE==="
            cat $ROOT/state 2>/dev/null
            echo "===FEAT==="
            cat $ROOT/features 2>/dev/null
            echo "===STATS==="
            cat $ROOT/stats 2>/dev/null
                """.trimIndent()
            )
        }
        val kv = LinkedHashMap<String, String>()
        for (line in res.out) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                kv[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        val weightsList = kv["weights"].orEmpty().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
            .let { if (it.size == 6) it else listOf(0, 0, 0, 0, 0, 0) }

        KernelAiTelemetry(
            available = true,
            enabled = kv["enabled"] == "1",
            mode = kv["mode"]?.toIntOrNull() ?: 3,
            sampleIntervalMs = kv["interval"]?.toIntOrNull() ?: 500,
            hysteresisMs = kv["hyst"]?.toIntOrNull() ?: 2500,
            overrideClass = kv["override"]?.toIntOrNull() ?: -1,
            classId = kv["class_id"]?.toIntOrNull() ?: 1,
            className = kv["class_name"].orEmpty().ifBlank { "daily_smooth" },
            confidencePct = kv["confidence"]?.toIntOrNull() ?: 0,
            inferenceUs = kv["inference_us"]?.toIntOrNull() ?: 0,
            totalInferences = kv["inferences"]?.toLongOrNull() ?: 0L,
            totalTransitions = kv["transitions"]?.toLongOrNull() ?: 0L,
            avgInferenceUs = kv["avg_us"]?.toLongOrNull() ?: 0L,
            seq = kv["seq"]?.toLongOrNull() ?: 0L,
            littleLoad = kv["little_load"]?.toIntOrNull() ?: 0,
            bigLoad = kv["big_load"]?.toIntOrNull() ?: 0,
            littleFreqPct = kv["little_freq_pct"]?.toIntOrNull() ?: 0,
            bigFreqPct = kv["big_freq_pct"]?.toIntOrNull() ?: 0,
            rtRatio = kv["rt_ratio"]?.toIntOrNull() ?: 0,
            gpuBusy = kv["gpu_busy"]?.toIntOrNull() ?: 0,
            gpuMhz = kv["gpu_mhz"]?.toIntOrNull() ?: 0,
            psiCpu = kv["psi_cpu"]?.toIntOrNull() ?: 0,
            psiMem = kv["psi_mem"]?.toIntOrNull() ?: 0,
            psiIo = kv["psi_io"]?.toIntOrNull() ?: 0,
            tempSocC = (kv["temp_soc_mc"]?.toIntOrNull() ?: 0) / 1000f,
            tempBatC = (kv["temp_bat_mc"]?.toIntOrNull() ?: 0) / 1000f,
            tempCpuC = (kv["temp_cpu_mc"]?.toIntOrNull() ?: 0) / 1000f,
            tempGpuC = (kv["temp_gpu_mc"]?.toIntOrNull() ?: 0) / 1000f,
            tempSlopeCPerMin = (kv["temp_slope_d10"]?.toIntOrNull() ?: 0) / 10f,
            touchRate = kv["touch_rate"]?.toIntOrNull() ?: 0,
            screenOn = kv["screen_on"] != "0",
            weights = weightsList
        )
    }

    suspend fun syncConfig(config: AiConfig): Boolean = withContext(Dispatchers.IO) {
        if (!RootShell.exists("$ROOT/enabled")) return@withContext false
        val map = linkedMapOf(
            "$ROOT/enabled" to if (config.enabled) "1" else "0",
            "$ROOT/mode" to config.operatingMode.kernelModeId.toString(),
            "$ROOT/sample_interval_ms" to config.kernelSampleIntervalMs.coerceIn(250, 5000).toString(),
            "$ROOT/hysteresis_ms" to config.kernelHysteresisMs.coerceIn(500, 30000).toString()
        )
        RootShell.writeBatch(map, recordAudit = false).first > 0
    }

    suspend fun syncCalibratedWeights(weights: List<Int>): Boolean = withContext(Dispatchers.IO) {
        if (weights.size != 6 || !RootShell.exists("$ROOT/weights")) return@withContext false
        val formatted = weights.joinToString(" ") { it.coerceIn(-500, 500).toString() }
        RootShell.writeNode("$ROOT/weights", formatted, label = "AI Kernel Weights", recordAudit = false)
    }

    suspend fun setOverrideClass(classId: Int): Boolean = withContext(Dispatchers.IO) {
        if (!RootShell.exists("$ROOT/override_class")) return@withContext false
        RootShell.writeNode("$ROOT/override_class", classId.coerceIn(-1, 5).toString(), label = "AI Kernel Override")
    }
}

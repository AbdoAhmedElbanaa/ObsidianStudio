package com.abdoelbanaa.obsidianstudio.core.ai

import kotlin.math.exp
import kotlin.math.max

/**
 * Pure Kotlin 2-Layer Multi-Layer Perceptron (16 inputs -> 24 ReLU hidden -> 6 Softmax outputs)
 * designed for real-time on-device workload classification (< 25 us per inference, zero cloud, zero FPU/kernel overhead).
 */
object ObsidianNeuralModel {

    private const val INPUT_DIM = 16
    private const val HIDDEN_DIM = 24
    private const val OUTPUT_DIM = 6

    // Input indices:
    // 0:littleLoad  1:bigLoad  2:littleFreq  3:bigFreq  4:gpuBusy  5:gpuFreq
    // 6:psiCpu  7:psiMem  8:psiIo  9:socTemp  10:tempSlope  11:touchRate
    // 12:batLow(1-batPct)  13:isCharging  14:isGameApp  15:isLandscape

    // Layer 1: 24 domain-calibrated ReLU feature detectors (24 x 16)
    private val w1: Array<FloatArray> = arrayOf(
        // H0: Intense 3D GPU + high GPU clock
        floatArrayOf(0.2f, 0.4f, 0.1f, 0.2f, 2.4f, 1.3f, 0.0f, 0.0f, 0.0f, 0.1f, 0.0f, 0.4f, 0.0f, 0.0f, 0.7f, 0.3f),
        // H1: Active interactive gaming (GPU + touch + game category + landscape)
        floatArrayOf(0.3f, 0.6f, 0.2f, 0.3f, 1.8f, 0.8f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.1f, 0.0f, 0.0f, 1.8f, 0.8f),
        // H2: Game app foreground strong prior
        floatArrayOf(0.1f, 0.3f, 0.1f, 0.2f, 0.9f, 0.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.5f, 0.0f, 0.0f, 2.5f, 0.6f),
        // H3: Heavy multi-core CPU build/compile (high BIG+LITTLE, low GPU)
        floatArrayOf(1.6f, 2.1f, 0.7f, 0.9f, -1.6f, -0.8f, 0.9f, 0.4f, 0.6f, 0.1f, 0.0f, -0.2f, 0.0f, 0.0f, -1.4f, 0.0f),
        // H4: Sustained compute pressure (CPU + I/O + Mem PSI without GPU)
        floatArrayOf(1.1f, 1.5f, 0.5f, 0.7f, -1.3f, -0.6f, 1.4f, 0.9f, 1.3f, 0.1f, 0.0f, -0.3f, 0.0f, 0.0f, -1.2f, 0.0f),
        // H5: Media playback (moderate GPU, low BIG CPU, very low touch, landscape)
        floatArrayOf(0.3f, -0.9f, 0.1f, -0.6f, 1.2f, 0.2f, -0.4f, 0.0f, 0.0f, 0.0f, 0.0f, -1.5f, 0.0f, 0.0f, -1.5f, 1.3f),
        // H6: Video streaming steady GPU without high touch
        floatArrayOf(0.2f, -0.7f, 0.0f, -0.4f, 1.5f, -0.3f, -0.3f, 0.0f, 0.2f, 0.0f, 0.0f, -1.3f, 0.0f, 0.0f, -1.4f, 0.9f),
        // H7: Light daily interactive UI scrolling
        floatArrayOf(0.8f, -0.6f, 0.3f, -0.5f, -0.8f, -0.5f, -0.4f, 0.0f, 0.0f, -0.2f, 0.0f, 1.2f, -0.3f, 0.0f, -1.2f, -0.4f),
        // H8: Moderate balanced everyday multitasking
        floatArrayOf(0.9f, 0.3f, 0.3f, 0.1f, -0.9f, -0.5f, -0.2f, 0.1f, 0.0f, -0.2f, 0.0f, 0.7f, -0.4f, 0.0f, -1.1f, -0.3f),
        // H9: Deep idle / minimal load
        floatArrayOf(-2.0f, -2.0f, -1.1f, -1.1f, -2.0f, -1.0f, -0.6f, 0.0f, 0.0f, -0.3f, -0.2f, -1.5f, 0.5f, -0.2f, -1.2f, -0.2f),
        // H10: Low battery conservation urgent detector (not charging)
        floatArrayOf(-0.2f, -0.2f, 0.0f, 0.0f, -0.3f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 3.2f, -2.2f, -0.4f, 0.0f),
        // H11: Critical absolute temperature detector (skin/chassis >= trigger)
        floatArrayOf(0.1f, 0.1f, 0.0f, 0.0f, 0.1f, 0.0f, 0.0f, 0.0f, 0.0f, 3.8f, 0.9f, 0.0f, 0.0f, 0.2f, 0.0f, 0.0f),
        // H12: Rapid thermal rise slope predictor (dT/dt)
        floatArrayOf(0.1f, 0.2f, 0.0f, 0.0f, 0.2f, 0.0f, 0.0f, 0.0f, 0.0f, 1.8f, 3.2f, 0.0f, 0.0f, 0.3f, 0.0f, 0.0f),
        // H13: Charging while genuinely hot (thermal stress amplifier; silent when cool)
        floatArrayOf(0.0f, 0.1f, 0.0f, 0.0f, 0.1f, 0.0f, 0.0f, 0.0f, 0.0f, 2.8f, 1.4f, 0.0f, 0.0f, 1.1f, 0.0f, 0.0f),
        // H14: High BIG freq + GPU clock gaming confirmation
        floatArrayOf(0.2f, 0.9f, 0.2f, 1.2f, 1.5f, 1.4f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.4f, 0.0f, 0.0f, 0.5f, 0.4f),
        // H15: High CPU freq without GPU (DevKit compiler burst)
        floatArrayOf(1.2f, 1.4f, 1.0f, 1.3f, -1.4f, -0.9f, 0.5f, 0.2f, 0.4f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f, 0.0f),
        // H16: Touch burst without heavy GPU (scrolling / typing)
        floatArrayOf(0.5f, 0.1f, 0.2f, 0.0f, -1.2f, -0.7f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.6f, 0.0f, 0.0f, -1.0f, -0.5f),
        // H17: High memory pressure under heavy build
        floatArrayOf(0.6f, 0.8f, 0.2f, 0.4f, -0.8f, -0.4f, 0.8f, 1.6f, 0.8f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -0.7f, 0.0f),
        // H18: Cool device headroom (suppresses thermal false positives)
        floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -2.4f, -1.2f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        // H19: Moderate battery idle drain saver
        floatArrayOf(-1.2f, -1.2f, -0.7f, -0.7f, -1.2f, -0.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f, 1.4f, -1.2f, -0.8f, 0.0f),
        // H20: Sustained touch gaming without category tag (emulators / sideloaded games)
        floatArrayOf(0.4f, 0.8f, 0.2f, 0.5f, 2.0f, 1.1f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.3f, 0.0f, 0.0f, 0.0f, 0.9f),
        // H21: Low GPU + moderate LITTLE (reading / messaging)
        floatArrayOf(0.6f, -0.8f, 0.2f, -0.6f, -1.1f, -0.7f, -0.3f, 0.0f, 0.0f, 0.0f, 0.0f, 0.4f, 0.0f, 0.0f, -0.9f, -0.6f),
        // H22: Charging fast at cool temp (allow smooth performance)
        floatArrayOf(0.1f, 0.1f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f, -0.5f, 0.0f, -0.5f, 1.3f, 0.0f, 0.0f),
        // H23: Extreme GPU overload
        floatArrayOf(0.3f, 0.5f, 0.1f, 0.3f, 2.8f, 1.5f, 0.2f, 0.0f, 0.0f, 0.0f, 0.0f, 0.2f, 0.0f, 0.0f, 0.4f, 0.3f)
    )

    private val b1: FloatArray = floatArrayOf(
        -0.95f, -0.90f, -0.80f, -0.95f, -0.90f, -0.45f,
        -0.40f,  0.10f, -0.05f,  1.60f, -1.95f, -2.45f,
        -2.15f, -2.65f, -1.15f, -0.95f, -0.15f, -0.75f,
         1.30f,  0.40f, -1.25f,  0.25f, -0.40f, -1.45f
    )

    // Layer 2: 6 output classes x 24 hidden neurons
    // Order: 0=IDLE_BATTERY, 1=DAILY_SMOOTH, 2=MEDIA, 3=HEAVY_COMPUTE, 4=GAMING, 5=THERMAL_GUARD
    private val w2: Array<FloatArray> = arrayOf(
        // 0: IDLE_BATTERY
        floatArrayOf(-0.8f, -0.9f, -0.7f, -0.8f, -0.7f, -0.3f, -0.3f, -0.3f, -0.4f, 1.7f, 1.9f, -0.4f, -0.3f, -0.2f, -0.7f, -0.6f, -0.4f, -0.3f, 0.1f, 1.4f, -0.8f, 0.2f, -0.5f, -0.8f),
        // 1: DAILY_SMOOTH
        floatArrayOf(-0.6f, -0.8f, -0.8f, -0.6f, -0.5f, -0.2f, -0.2f, 1.5f, 1.3f, 0.2f, -0.5f, -0.5f, -0.4f, -0.3f, -0.5f, -0.4f, 1.2f, -0.3f, 0.2f, -0.2f, -0.7f, 1.1f, 0.6f, -0.7f),
        // 2: MEDIA
        floatArrayOf(-0.3f, -0.7f, -0.9f, -0.6f, -0.5f, 1.8f, 1.6f, -0.2f, -0.1f, -0.2f, -0.2f, -0.3f, -0.2f, -0.1f, -0.4f, -0.5f, -0.4f, -0.2f, 0.1f, -0.1f, -0.5f, -0.2f, 0.2f, -0.4f),
        // 3: HEAVY_COMPUTE
        floatArrayOf(-0.6f, -0.8f, -0.9f, 1.9f, 1.7f, -0.4f, -0.4f, -0.2f, 0.1f, -0.6f, -0.4f, -0.3f, -0.2f, -0.1f, -0.3f, 1.6f, -0.3f, 1.2f, 0.1f, -0.5f, -0.6f, -0.4f, 0.2f, -0.5f),
        // 4: GAMING
        floatArrayOf(1.6f, 1.8f, 1.7f, -0.7f, -0.6f, -0.4f, -0.3f, -0.4f, -0.3f, -0.8f, -0.5f, -0.4f, -0.3f, -0.2f, 1.4f, -0.5f, -0.5f, -0.3f, 0.1f, -0.7f, 1.7f, -0.5f, 0.1f, 1.5f),
        // 5: THERMAL_GUARD
        floatArrayOf(-0.1f, -0.1f, -0.1f, -0.1f, -0.1f, -0.1f, -0.1f, -0.2f, -0.2f, -0.5f, -0.1f, 2.3f, 2.1f, 1.6f, -0.1f, -0.1f, -0.2f, 0.0f, -1.6f, -0.3f, -0.1f, -0.3f, -0.6f, 0.0f)
    )

    private val b2: FloatArray = floatArrayOf(
        -0.15f, // IDLE_BATTERY
         0.35f, // DAILY_SMOOTH (safe default prior)
        -0.25f, // MEDIA
        -0.30f, // HEAVY_COMPUTE
        -0.35f, // GAMING
        -1.10f  // THERMAL_GUARD
    )

    fun infer(
        features: AiFeatureVector,
        appMemory: AiAppMemoryEntry? = null,
        scheduleBias: FloatArray? = null,
        thermalTempTriggerC: Float = 46f,
        thermalSlopeTrigger: Float = 2.2f,
        lowBatThresholdPct: Int = 18
    ): Pair<AiWorkloadClass, Map<AiWorkloadClass, Float>> {
        val x = FloatArray(INPUT_DIM)
        x[0] = (features.littleLoadPct / 100f).coerceIn(0f, 1f)
        x[1] = (features.bigLoadPct / 100f).coerceIn(0f, 1f)
        x[2] = (features.littleFreqPct / 100f).coerceIn(0f, 1f)
        x[3] = (features.bigFreqPct / 100f).coerceIn(0f, 1f)
        x[4] = (features.gpuBusyPct / 100f).coerceIn(0f, 1f)
        x[5] = (features.gpuFreqMhz / 825f).coerceIn(0f, 1f)
        x[6] = (features.psiCpuPct / 100f).coerceIn(0f, 1f)
        x[7] = (features.psiMemPct / 100f).coerceIn(0f, 1f)
        x[8] = (features.psiIoPct / 100f).coerceIn(0f, 1f)
        // Normalize Skin/Bat thermal relative to configured trigger
        val effTemp = max(features.socTempC, features.batTempC + 4f)
        x[9] = ((effTemp - (thermalTempTriggerC - 14f)) / 20f).coerceIn(0f, 1.5f)
        x[10] = (features.tempSlopeCPerMin / (thermalSlopeTrigger.coerceAtLeast(0.5f) * 1.4f)).coerceIn(0f, 1.5f)
        x[11] = (features.touchRatePerSec / 30f).coerceIn(0f, 1f)
        // Battery urgency feature ramps sharply below lowBatThresholdPct
        x[12] = if (features.batteryPct <= lowBatThresholdPct) {
            0.75f + ((lowBatThresholdPct - features.batteryPct).toFloat() / 30f).coerceIn(0f, 0.5f)
        } else {
            ((100 - features.batteryPct) / 160f).coerceIn(0f, 0.5f)
        }
        x[13] = if (features.isCharging) 1f else 0f
        x[14] = if (features.isGameCategory) 1f else 0f
        x[15] = if (features.isLandscape) 1f else 0f

        // Layer 1: h = ReLU(W1 * x + b1)
        val hidden = FloatArray(HIDDEN_DIM)
        for (i in 0 until HIDDEN_DIM) {
            var acc = b1[i]
            val row = w1[i]
            for (j in 0 until INPUT_DIM) {
                acc += row[j] * x[j]
            }
            hidden[i] = if (acc > 0f) acc else 0f
        }

        // Layer 2: logits = W2 * h + b2 + learned & schedule biases
        val logits = FloatArray(OUTPUT_DIM)
        for (c in 0 until OUTPUT_DIM) {
            var acc = b2[c]
            val row = w2[c]
            for (i in 0 until HIDDEN_DIM) {
                acc += row[i] * hidden[i]
            }
            logits[c] = acc
        }

        // Apply online personalized per-app bias
        if (appMemory != null) {
            logits[AiWorkloadClass.GAMING.kernelId] += appMemory.gamingBias.coerceIn(-2.5f, 2.5f)
            logits[AiWorkloadClass.HEAVY_COMPUTE.kernelId] += appMemory.computeBias.coerceIn(-2.5f, 2.5f)
            logits[AiWorkloadClass.MEDIA.kernelId] += appMemory.mediaBias.coerceIn(-2.5f, 2.5f)
        }

        // Apply Obsidian AI v2.0 cross-subsystem hardware & app-category priors
        if (features.isDevComputeApp && !features.isGameCategory && features.gpuBusyPct < 45f) {
            logits[AiWorkloadClass.HEAVY_COMPUTE.kernelId] += 1.6f
        }
        if (features.isMediaApp && !features.isGameCategory && features.bigLoadPct < 58f && features.touchRatePerSec <= 6f) {
            logits[AiWorkloadClass.GAMING.kernelId] -= 2.2f
            val rivalMax = maxOf(
                logits[AiWorkloadClass.DAILY_SMOOTH.kernelId],
                logits[AiWorkloadClass.GAMING.kernelId],
                logits[AiWorkloadClass.IDLE_BATTERY.kernelId]
            )
            logits[AiWorkloadClass.MEDIA.kernelId] = maxOf(
                logits[AiWorkloadClass.MEDIA.kernelId] + 2.6f,
                rivalMax + 1.8f
            )
        }
        // Safety-priority thermal override: ensure genuine overheating or obsidian_chg SOFT_THERM/CRIT_STOP
        // can ALWAYS rescue the device even against peak 3D gaming logits (strictly silent when cool).
        val thermalOver = effTemp >= (thermalTempTriggerC + 2f) ||
            (effTemp >= thermalTempTriggerC && features.tempSlopeCPerMin >= thermalSlopeTrigger)
        val fastChargeThermalOver = features.fastChargeGuardActive && (features.socTempC >= 38f || features.batTempC >= 38f)
        if (thermalOver || fastChargeThermalOver) {
            val excess = (effTemp - thermalTempTriggerC).coerceAtLeast(0f)
            val slopeExcess = (features.tempSlopeCPerMin - thermalSlopeTrigger).coerceAtLeast(0f)
            val margin = if (thermalOver) {
                1.8f + excess * 0.35f + slopeExcess * 0.45f
            } else {
                1.7f
            }
            val maxNonThermal = maxOf(logits[0], logits[1], logits[2], logits[3], logits[4])
            logits[AiWorkloadClass.THERMAL_GUARD.kernelId] = maxOf(
                logits[AiWorkloadClass.THERMAL_GUARD.kernelId] + margin,
                maxNonThermal + margin
            )
        }

        // Apply smart schedule bias
        if (scheduleBias != null && scheduleBias.size == OUTPUT_DIM) {
            for (c in 0 until OUTPUT_DIM) {
                logits[c] += scheduleBias[c]
            }
        }

        // Numerically stable Softmax
        var maxLogit = logits[0]
        for (c in 1 until OUTPUT_DIM) {
            if (logits[c] > maxLogit) maxLogit = logits[c]
        }
        val exps = FloatArray(OUTPUT_DIM)
        var sumExp = 0.0
        for (c in 0 until OUTPUT_DIM) {
            val e = exp((logits[c] - maxLogit).toDouble())
            exps[c] = e.toFloat()
            sumExp += e
        }

        val probs = LinkedHashMap<AiWorkloadClass, Float>()
        var bestClass = AiWorkloadClass.DAILY_SMOOTH
        var bestProb = -1f
        for (cls in AiWorkloadClass.entries) {
            val p = (exps[cls.kernelId] / sumExp.toFloat()).coerceIn(0f, 1f)
            probs[cls] = p
            if (p > bestProb) {
                bestProb = p
                bestClass = cls
            }
        }
        return bestClass to probs
    }
}

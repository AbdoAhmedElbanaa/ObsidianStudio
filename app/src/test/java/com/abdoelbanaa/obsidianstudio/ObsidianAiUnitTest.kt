package com.abdoelbanaa.obsidianstudio

import com.abdoelbanaa.obsidianstudio.core.ai.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ObsidianAiUnitTest {

    private val compatJson = Json { ignoreUnknownKeys = true }

    @Test
    fun neuralModel_classifiesGamingScenarioAccurately() {
        val gamingFeat = AiFeatureVector(
            littleLoadPct = 65f,
            bigLoadPct = 86f,
            littleFreqPct = 78f,
            bigFreqPct = 92f,
            gpuBusyPct = 84f,
            gpuFreqMhz = 750,
            socTempC = 40f,
            batTempC = 35f,
            touchRatePerSec = 22f,
            batteryPct = 72,
            isCharging = false,
            isGameCategory = true,
            isLandscape = true
        )
        val (winner, probs) = ObsidianNeuralModel.infer(gamingFeat)
        assertEquals(AiWorkloadClass.GAMING, winner)
        assertEquals(1.0f, probs.values.sum(), 0.01f)
        assertTrue((probs[AiWorkloadClass.GAMING] ?: 0f) > 0.65f)
    }

    @Test
    fun neuralModel_classifiesHeavyComputeDevScenarioAccurately() {
        val devFeat = AiFeatureVector(
            littleLoadPct = 90f,
            bigLoadPct = 95f,
            littleFreqPct = 95f,
            bigFreqPct = 96f,
            gpuBusyPct = 4f,
            gpuFreqMhz = 180,
            psiCpuPct = 35f,
            psiIoPct = 28f,
            socTempC = 41f,
            batTempC = 34f,
            touchRatePerSec = 1f,
            batteryPct = 80,
            isCharging = true,
            isGameCategory = false,
            isLandscape = false
        )
        val (winner, probs) = ObsidianNeuralModel.infer(devFeat)
        assertEquals(AiWorkloadClass.HEAVY_COMPUTE, winner)
        assertEquals(1.0f, probs.values.sum(), 0.01f)
        assertTrue((probs[AiWorkloadClass.HEAVY_COMPUTE] ?: 0f) > 0.60f)
    }

    @Test
    fun neuralModel_classifiesPredictiveThermalGuard() {
        val hotFeat = AiFeatureVector(
            littleLoadPct = 55f,
            bigLoadPct = 60f,
            gpuBusyPct = 40f,
            gpuFreqMhz = 450,
            socTempC = 54f,
            batTempC = 44f,
            tempSlopeCPerMin = 3.8f,
            batteryPct = 60,
            isCharging = true
        )
        val (winner, probs) = ObsidianNeuralModel.infer(hotFeat)
        assertEquals(AiWorkloadClass.THERMAL_GUARD, winner)
        assertTrue((probs[AiWorkloadClass.THERMAL_GUARD] ?: 0f) > 0.50f)
    }

    @Test
    fun neuralModel_doesNotFalseTriggerThermalGuard_onCoolUsbChargingDevice() {
        val coolChargingFeat = AiFeatureVector(
            littleLoadPct = 35f,
            bigLoadPct = 22f,
            littleFreqPct = 55f,
            bigFreqPct = 40f,
            gpuBusyPct = 20f,
            gpuFreqMhz = 267,
            socTempC = 36.5f,
            batTempC = 34.8f,
            tempSlopeCPerMin = 0.0f,
            touchRatePerSec = 4f,
            batteryPct = 68,
            isCharging = true,
            isGameCategory = false,
            isLandscape = false
        )
        val (winner, probs) = ObsidianNeuralModel.infer(coolChargingFeat)
        assertNotEquals(AiWorkloadClass.THERMAL_GUARD, winner)
        assertTrue(
            "Expected Thermal Guard probability < 0.08 on cool USB-charging device, got ${probs[AiWorkloadClass.THERMAL_GUARD]}",
            (probs[AiWorkloadClass.THERMAL_GUARD] ?: 1f) < 0.08f
        )
    }

    @Test
    fun scheduleWindow_handlesMidnightWraparoundCorrectly() {
        val night = AiScheduleWindow(enabled = true, startHour = 23, endHour = 7)
        assertTrue(night.isActiveAt(23))
        assertTrue(night.isActiveAt(0))
        assertTrue(night.isActiveAt(6))
        assertFalse(night.isActiveAt(7))
        assertFalse(night.isActiveAt(15))

        val day = AiScheduleWindow(enabled = true, startHour = 9, endHour = 17)
        assertTrue(day.isActiveAt(9))
        assertTrue(day.isActiveAt(16))
        assertFalse(day.isActiveAt(17))
        assertFalse(day.isActiveAt(22))
    }

    @Test
    fun decisionEngine_respectsEntryHold_HybridPrompt_AutonomousSilent_andFeedback() {
        val engine = AiDecisionEngine()
        val gamingFeat = AiFeatureVector(
            littleLoadPct = 68f,
            bigLoadPct = 88f,
            littleFreqPct = 80f,
            bigFreqPct = 95f,
            gpuBusyPct = 85f,
            gpuFreqMhz = 780,
            socTempC = 39f,
            touchRatePerSec = 24f,
            batteryPct = 75,
            isGameCategory = true,
            isLandscape = true,
            foregroundPackage = "com.tencent.ig",
            foregroundLabel = "PUBG Mobile"
        )
        val hybridCfg = AiConfig(
            enabled = true,
            operatingMode = AiOperatingMode.HYBRID,
            confidenceThresholdPct = 65,
            entryHoldSeconds = 4,
            nightQuietWindow = AiScheduleWindow(enabled = false)
        )

        // First sample starts entry hold -> None
        val (_, d1) = engine.evaluate(1000L, 14, hybridCfg, gamingFeat, KernelAiTelemetry(), "daily_smooth", null)
        assertTrue(d1 is AiActionDirective.None)

        // After 5s hold in HYBRID for unknown app -> PromptUser
        val (_, d2) = engine.evaluate(6000L, 14, hybridCfg, gamingFeat, KernelAiTelemetry(), "daily_smooth", null)
        assertTrue(d2 is AiActionDirective.PromptUser)
        assertEquals(AiWorkloadClass.GAMING, (d2 as AiActionDirective.PromptUser).targetClass)

        // Online feedback with alwaysAuto=true upgrades policy to AUTO and raises gamingBias
        val learned = AiDecisionEngine.computeOnlineFeedback(
            existing = null,
            packageName = "com.tencent.ig",
            appLabel = "PUBG Mobile",
            workload = AiWorkloadClass.GAMING,
            accepted = true,
            alwaysAuto = true
        )
        assertEquals(AiAppPolicy.AUTO, learned.policy)
        assertTrue(learned.gamingBias > 0f)

        // Next session with learned AUTO app in HYBRID -> ApplySilent!
        engine.clearCooldowns()
        engine.evaluate(20_000L, 14, hybridCfg, gamingFeat, KernelAiTelemetry(), "daily_smooth", learned)
        val (_, d3) = engine.evaluate(25_000L, 14, hybridCfg, gamingFeat, KernelAiTelemetry(), "daily_smooth", learned)
        assertTrue(d3 is AiActionDirective.ApplySilent)
    }

    @Test
    fun batteryProDefaults_matchKernel1000msSampleInterval() {
        val cfg = AiConfig()
        assertEquals(1000, cfg.kernelSampleIntervalMs)
        assertFalse(cfg.computeEnsureMglru)
        val tel = KernelAiTelemetry()
        assertEquals(1000, tel.sampleIntervalMs)
    }

    @Test
    fun neuralModel_classifiesMediaPlayback_andLearnsMediaBias() {
        val mediaFeat = AiFeatureVector(
            littleLoadPct = 22f,
            bigLoadPct = 14f,
            littleFreqPct = 40f,
            bigFreqPct = 20f,
            gpuBusyPct = 32f,
            gpuFreqMhz = 315,
            socTempC = 34f,
            batTempC = 32f,
            touchRatePerSec = 0.5f,
            batteryPct = 70,
            isLandscape = true,
            isMediaApp = true,
            foregroundPackage = "com.google.android.youtube",
            foregroundLabel = "YouTube"
        )
        val (winner, probs) = ObsidianNeuralModel.infer(mediaFeat)
        assertEquals(AiWorkloadClass.MEDIA, winner)
        assertTrue((probs[AiWorkloadClass.MEDIA] ?: 0f) > 0.50f)

        val learned = AiDecisionEngine.computeOnlineFeedback(
            existing = null,
            packageName = "com.google.android.youtube",
            appLabel = "YouTube",
            workload = AiWorkloadClass.MEDIA,
            accepted = true,
            alwaysAuto = true
        )
        assertEquals(AiAppPolicy.AUTO, learned.policy)
        assertTrue(learned.mediaBias > 0f)
    }

    @Test
    fun decisionEngine_escalatesThermalGuard_whenFastChargeProGuardActive() {
        val engine = AiDecisionEngine()
        val fcHotFeat = AiFeatureVector(
            littleLoadPct = 40f,
            bigLoadPct = 35f,
            gpuBusyPct = 18f,
            socTempC = 43.5f,
            batTempC = 42.5f,
            tempSlopeCPerMin = 1.6f,
            batteryPct = 65,
            isCharging = true,
            fastChargeMode = 2,
            fastChargeGuardActive = true
        )
        val cfg = AiConfig(
            enabled = true,
            operatingMode = AiOperatingMode.HYBRID,
            confidenceThresholdPct = 55,
            entryHoldSeconds = 4,
            thermalTempTriggerC = 46f
        )
        val (r1, d1) = engine.evaluate(1_000L, 14, cfg, fcHotFeat, KernelAiTelemetry(), "daily_smooth", null)
        assertEquals(AiWorkloadClass.THERMAL_GUARD, r1.winner)
        assertTrue(d1 is AiActionDirective.None)

        // Thermal Guard escalates within <=2s hold silently even in HYBRID mode
        val (_, d2) = engine.evaluate(3_500L, 14, cfg, fcHotFeat, KernelAiTelemetry(), "daily_smooth", null)
        assertTrue(d2 is AiActionDirective.ApplySilent)
        assertEquals(AiWorkloadClass.THERMAL_GUARD, (d2 as AiActionDirective.ApplySilent).targetClass)
    }

    @Test
    fun decisionEngine_yieldsToPerAppRule_exceptThermalEmergency() {
        val engine = AiDecisionEngine()
        val gamingFeat = AiFeatureVector(
            littleLoadPct = 65f,
            bigLoadPct = 88f,
            gpuBusyPct = 85f,
            gpuFreqMhz = 750,
            socTempC = 39f,
            touchRatePerSec = 20f,
            isGameCategory = true,
            isLandscape = true,
            foregroundPackage = "com.tencent.ig"
        )
        val cfg = AiConfig(enabled = true, operatingMode = AiOperatingMode.AUTONOMOUS, confidenceThresholdPct = 60, entryHoldSeconds = 2)

        // Per-App rule active -> AI yields non-thermal Gaming boost
        engine.evaluate(1_000L, 15, cfg, gamingFeat, KernelAiTelemetry(), "gaming_pro", null, perAppRuleActive = true)
        val (_, dGame) = engine.evaluate(5_000L, 15, cfg, gamingFeat, KernelAiTelemetry(), "gaming_pro", null, perAppRuleActive = true)
        assertTrue(dGame is AiActionDirective.None)

        // Thermal emergency -> AI MUST still intervene even when Per-App rule is active!
        val hotFeat = gamingFeat.copy(socTempC = 52f, batTempC = 44f, tempSlopeCPerMin = 3.5f, isCharging = true)
        engine.evaluate(10_000L, 15, cfg, hotFeat, KernelAiTelemetry(), "gaming_pro", null, perAppRuleActive = true)
        val (_, dTherm) = engine.evaluate(13_000L, 15, cfg, hotFeat, KernelAiTelemetry(), "gaming_pro", null, perAppRuleActive = true)
        assertTrue(dTherm is AiActionDirective.ApplySilent)
        assertEquals(AiWorkloadClass.THERMAL_GUARD, (dTherm as AiActionDirective.ApplySilent).targetClass)
    }

    @Test
    fun decisionEngine_respectsKernelOverride_andManualRestore() {
        val engine = AiDecisionEngine()
        val cfg = AiConfig(enabled = true, operatingMode = AiOperatingMode.HYBRID, confidenceThresholdPct = 70)
        val kTel = KernelAiTelemetry(available = true, overrideClass = AiWorkloadClass.HEAVY_COMPUTE.kernelId)
        val (res, dir) = engine.evaluate(1_000L, 14, cfg, AiFeatureVector(), kTel, "daily_smooth", null)

        assertEquals(AiWorkloadClass.HEAVY_COMPUTE, res.winner)
        assertEquals(100, res.confidencePct)
        assertTrue(dir is AiActionDirective.ApplySilent)
        assertEquals(AiWorkloadClass.HEAVY_COMPUTE, engine.activeBoostedClass)

        val restored = engine.requestManualRestore()
        assertNotNull(restored)
        assertEquals("daily_smooth", restored?.first)
        assertEquals(AiWorkloadClass.HEAVY_COMPUTE, restored?.second)
        assertNull(engine.activeBoostedClass)
    }

    @Test
    fun aiConfigV2_decodesLegacyV1JsonWithoutErrors() {
        val legacyV1Json = """
            {
              "enabled": true,
              "operatingMode": "AUTONOMOUS",
              "confidenceThresholdPct": 75,
              "gamingAutoBypassCharge": false
            }
        """.trimIndent()
        val decoded = compatJson.decodeFromString<AiConfig>(legacyV1Json)
        assertTrue(decoded.enabled)
        assertEquals(AiOperatingMode.AUTONOMOUS, decoded.operatingMode)
        assertEquals(75, decoded.confidenceThresholdPct)
        assertFalse(decoded.gamingAutoBypassCharge)
        // New v2.0 fields get clean defaults
        assertTrue(decoded.mediaPackEnabled)
        assertTrue(decoded.thermalStepDownFastCharge)
        assertTrue(decoded.lowBatteryWakelockBoost)
        assertTrue(decoded.nightCoolCharging)
        assertFalse(decoded.gamingHapticsBoost)
    }
}

package com.abdoelbanaa.obsidianstudio

import com.abdoelbanaa.obsidianstudio.core.ai.*
import org.junit.Assert.*
import org.junit.Test

class ObsidianAiUnitTest {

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
}

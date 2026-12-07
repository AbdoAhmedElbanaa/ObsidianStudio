package com.abdoelbanaa.obsidianstudio.core.analytics

import com.abdoelbanaa.obsidianstudio.core.model.BatteryAnalyticsSummary
import com.abdoelbanaa.obsidianstudio.core.model.TelemetrySample
import com.abdoelbanaa.obsidianstudio.core.model.WakelockEntry
import kotlin.math.abs

object BatteryAnalyticsEngine {

    fun computeSummary(
        samples: List<TelemetrySample>,
        deepSleepPct: Float,
        wakelocks: List<WakelockEntry>
    ): BatteryAnalyticsSummary {
        if (samples.size < 2) {
            return BatteryAnalyticsSummary(
                deepSleepPct = deepSleepPct,
                peakTempC = samples.maxOfOrNull { it.tempC } ?: 0f,
                avgTempC = if (samples.isNotEmpty()) samples.map { it.tempC }.average().toFloat() else 0f,
                sampleCount = samples.size,
                wakelocks = wakelocks
            )
        }

        var sotMs = 0L
        var offMs = 0L
        var activeDrainPct = 0f
        var activeDischargeMs = 0L
        var idleDrainPct = 0f
        var idleDischargeMs = 0L
        val activeCurrents = mutableListOf<Int>()
        val idleCurrents = mutableListOf<Int>()

        for (i in 1 until samples.size) {
            val prev = samples[i - 1]
            val curr = samples[i]
            val dt = (curr.timestampMs - prev.timestampMs).coerceIn(0L, 15L * 60L * 1000L)
            if (dt == 0L) continue

            if (curr.screenOn) sotMs += dt else offMs += dt

            if (!curr.charging && !prev.charging) {
                val drop = (prev.batteryPct - curr.batteryPct).coerceAtLeast(0)
                val ma = curr.currentMa
                // Only negative currentMa represents genuine battery discharge; positive spikes come
                // from Full/Not-charging/Bypass/unplug transition artifacts and must not inflate drain avg.
                val dischargeMa = if (ma < 0) abs(ma) else 0
                if (curr.screenOn) {
                    activeDrainPct += drop
                    activeDischargeMs += dt
                    if (dischargeMa in 1..4500) {
                        activeCurrents.add(dischargeMa)
                    }
                } else {
                    idleDrainPct += drop
                    idleDischargeMs += dt
                    // Ignore post-unplug/wake fuel-gauge glitches (>1500mA while battery didn't drop >=2%)
                    if (dischargeMa in 1..1500 || (dischargeMa in 1501..3500 && drop >= 2)) {
                        idleCurrents.add(dischargeMa)
                    }
                }
            }
        }

        val activeHrs = activeDischargeMs / 3_600_000f
        val idleHrs = idleDischargeMs / 3_600_000f
        val activeRate = if (activeHrs > 0.05f) activeDrainPct / activeHrs else 0f
        val idleRate = if (idleHrs > 0.05f) idleDrainPct / idleHrs else 0f

        return BatteryAnalyticsSummary(
            sotMinutes = (sotMs / 60_000L).toInt(),
            screenOffMinutes = (offMs / 60_000L).toInt(),
            deepSleepPct = deepSleepPct,
            activeDrainPctPerHr = activeRate,
            idleDrainPctPerHr = idleRate,
            avgActiveCurrentMa = if (activeCurrents.isNotEmpty()) activeCurrents.average().toInt() else 0,
            avgIdleCurrentMa = if (idleCurrents.isNotEmpty()) idleCurrents.average().toInt() else 0,
            peakTempC = samples.maxOf { it.tempC },
            avgTempC = samples.map { it.tempC }.average().toFloat(),
            sampleCount = samples.size,
            wakelocks = wakelocks
        )
    }
}

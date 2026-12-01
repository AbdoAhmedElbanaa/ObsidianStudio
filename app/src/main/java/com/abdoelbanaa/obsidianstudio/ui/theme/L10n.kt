package com.abdoelbanaa.obsidianstudio.ui.theme

import androidx.compose.runtime.Composable
import java.util.Locale

@Composable
fun t(ar: String, en: String): String = if (LocalIsArabic.current) ar else en

fun fmtFreqMhz(khz: Int): String = if (khz <= 0) "—" else "${khz / 1000} MHz"

fun fmtDurationMs(ms: Long, ar: Boolean): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val hrs = totalMin / 60L
    val mins = totalMin % 60L
    return if (ar) {
        if (hrs > 0) "${hrs}س ${mins}د" else "${mins}د"
    } else {
        if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
    }
}

fun fmtTemp(c: Float): String = String.format(Locale.US, "%.1f°C", c)

fun fmtRateKbps(kbps: Float): String = when {
    kbps >= 1024f -> String.format(Locale.US, "%.1f MB/s", kbps / 1024f)
    kbps >= 1f -> String.format(Locale.US, "%.0f KB/s", kbps)
    else -> "0 KB/s"
}

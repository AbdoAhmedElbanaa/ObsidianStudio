package com.abdoelbanaa.obsidianstudio.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abdoelbanaa.obsidianstudio.core.model.CoreTelemetry
import com.abdoelbanaa.obsidianstudio.core.model.FreqResidency
import com.abdoelbanaa.obsidianstudio.ui.theme.ObsidianPalette
import com.abdoelbanaa.obsidianstudio.ui.theme.fmtFreqMhz
import java.util.Locale

@Composable
fun LiveLineChart(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    minY: Float = 0f,
    maxY: Float = 100f,
    height: Dp = 110.dp,
    unitSuffix: String = "%"
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val safeValues = if (values.size < 2) listOf(0f, values.firstOrNull() ?: 0f) else values
    val actualMin = minOf(minY, safeValues.minOrNull() ?: minY)
    val actualMax = maxOf(maxY, (safeValues.maxOrNull() ?: maxY) * 1.05f, actualMin + 1f)

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
        ) {
            val w = size.width
            val h = size.height
            val padY = 8.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(1f)

            // 3 subtle horizontal guide lines
            for (g in 0..2) {
                val y = padY + (usableH * g / 2f)
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
            }

            val stepX = w / (safeValues.size - 1).coerceAtLeast(1)
            val points = safeValues.mapIndexed { idx, v ->
                val norm = ((v - actualMin) / (actualMax - actualMin)).coerceIn(0f, 1f)
                Offset(idx * stepX, h - padY - norm * usableH)
            }

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val p0 = points[i - 1]
                    val p1 = points[i]
                    val cx = (p0.x + p1.x) / 2f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, h)
                lineTo(points.first().x, h)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.32f), lineColor.copy(alpha = 0.0f)),
                    startY = 0f,
                    endY = h
                )
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Live terminal glow dot
            val last = points.last()
            drawCircle(lineColor.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = last)
            drawCircle(lineColor, radius = 3.5.dp.toPx(), center = last)
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val minV = safeValues.minOrNull() ?: 0f
            val avgV = safeValues.average().toFloat()
            val maxV = safeValues.maxOrNull() ?: 0f
            Text(
                text = "Min ${String.format(Locale.US, "%.1f", minV)}$unitSuffix",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Avg ${String.format(Locale.US, "%.1f", avgV)}$unitSuffix",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Peak ${String.format(Locale.US, "%.1f", maxV)}$unitSuffix",
                style = MaterialTheme.typography.labelSmall,
                color = lineColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun RadialGauge(
    progress: Float,
    valueText: String,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 94.dp
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(450),
        label = "gauge"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier.size(sizeDp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(accentColor.copy(alpha = 0.7f), accentColor, accentColor)
                ),
                startAngle = 135f,
                sweepAngle = 270f * animated,
                useCenter = false,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ClusterCoreBars(
    cores: List<CoreTelemetry>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (cores.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (core in cores) {
            val freqRatio = if (core.maxFreqKhz > 0 && core.online) {
                (core.curFreqKhz.toFloat() / core.maxFreqKhz.toFloat()).coerceIn(0.08f, 1f)
            } else 0.05f
            val animRatio by animateFloatAsState(freqRatio, tween(350), label = "core_${core.cpuId}")
            val barColor = when {
                !core.online -> MaterialTheme.colorScheme.outlineVariant
                core.loadPercent > 80f -> ObsidianPalette.Coral
                core.loadPercent > 50f -> ObsidianPalette.Amber
                else -> accentColor
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animRatio)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(barColor, barColor.copy(alpha = 0.55f))
                                )
                            )
                    )
                    Text(
                        text = if (core.online) "${core.loadPercent.toInt()}%" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "C${core.cpuId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (core.online && core.curFreqKhz > 0) "${core.curFreqKhz / 1000}" else "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = barColor
                )
            }
        }
    }
}

@Composable
fun FrequencyResidencyChart(
    items: List<FreqResidency>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val nonZero = items.filter { it.percent >= 0.3f }.take(8)
    if (nonZero.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (item in nonZero) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = fmtFreqMhz(item.freqKhz),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(64.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((item.percent / 100f).coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor)
                    )
                }
                Text(
                    text = String.format(Locale.US, "%.1f%%", item.percent),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(42.dp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun KcalColorPreviewCard(
    red: Int,
    green: Int,
    blue: Int,
    sat: Int,
    value: Int,
    contrast: Int,
    modifier: Modifier = Modifier
) {
    val rScale = (red / 256f).coerceIn(0.15f, 1f)
    val gScale = (green / 256f).coerceIn(0.15f, 1f)
    val bScale = (blue / 256f).coerceIn(0.15f, 1f)
    val vScale = (value / 255f).coerceIn(0.5f, 1.35f)
    val satBoost = ((sat - 255) / 128f).coerceIn(-0.4f, 0.5f)
    val contBoost = ((contrast - 255) / 128f).coerceIn(-0.3f, 0.4f)

    fun tint(base: Color): Color {
        val r = (base.red * rScale * vScale * (1f + contBoost * 0.25f)).coerceIn(0f, 1f)
        val g = (base.green * gScale * vScale * (1f + contBoost * 0.25f)).coerceIn(0f, 1f)
        val b = (base.blue * bScale * vScale * (1f + contBoost * 0.25f)).coerceIn(0f, 1f)
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        val sr = (luma + (r - luma) * (1f + satBoost)).coerceIn(0f, 1f)
        val sg = (luma + (g - luma) * (1f + satBoost)).coerceIn(0f, 1f)
        val sb = (luma + (b - luma) * (1f + satBoost)).coerceIn(0f, 1f)
        return Color(sr, sg, sb, 1f)
    }

    val swatches = listOf(
        Color(0xFFEF4444),
        Color(0xFFF59E0B),
        Color(0xFF10B981),
        Color(0xFF06B6D4),
        Color(0xFF3B82F6),
        Color(0xFF8B5CF6),
        Color(0xFFE8B49A),
        Color(0xFFFFFFFF)
    ).map { tint(it) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
    ) {
        val sw = size.width / swatches.size
        swatches.forEachIndexed { idx, col ->
            drawRoundRect(
                color = col,
                topLeft = Offset(idx * sw + 2.dp.toPx(), 2.dp.toPx()),
                size = Size(sw - 4.dp.toPx(), size.height - 4.dp.toPx()),
                cornerRadius = CornerRadius(10.dp.toPx())
            )
        }
    }
}

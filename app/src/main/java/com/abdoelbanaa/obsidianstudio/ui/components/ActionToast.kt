package com.abdoelbanaa.obsidianstudio.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdoelbanaa.obsidianstudio.ui.theme.LocalIsArabic
import com.abdoelbanaa.obsidianstudio.ui.theme.ObsidianPalette

enum class ActionToastPhase {
    LOADING,
    SUCCESS,
    WARNING,
    ERROR
}

data class ActionToastState(
    val id: Long,
    val phase: ActionToastPhase,
    val titleAr: String,
    val titleEn: String,
    val detailAr: String = "",
    val detailEn: String = "",
    val verifiedValue: String = "",
    val elapsedMs: Long? = null,
    val pendingCount: Int = 0
)

object ActionToastClassifier {
    fun classifyLegacyMessage(msg: String): ActionToastPhase {
        val low = msg.lowercase()
        return when {
            "saved locally" in low || "تم الحفظ محلياً" in low ->
                ActionToastPhase.WARNING
            "fail" in low || "error" in low || "denied" in low || "invalid" in low ||
                "cannot" in low || "unavailable" in low || "not found" in low || "فشل" in low ->
                ActionToastPhase.ERROR
            "protected" in low || "refused" in low ||
                "check root" in low || "missing" in low || "unsupported" in low ||
                "switch to" in low || "unplug" in low || "warning" in low ||
                "تحذير" in low || "محمي" in low ->
                ActionToastPhase.WARNING
            else -> ActionToastPhase.SUCCESS
        }
    }

    fun dismissDelayMs(phase: ActionToastPhase): Long = when (phase) {
        ActionToastPhase.LOADING -> Long.MAX_VALUE
        ActionToastPhase.SUCCESS -> 2100L
        ActionToastPhase.WARNING -> 3000L
        ActionToastPhase.ERROR -> 3600L
    }

    fun formatElapsed(ms: Long?): String {
        if (ms == null || ms < 0L) return ""
        return if (ms >= 1000L) String.format(java.util.Locale.US, "%.1fs", ms / 1000f)
        else "${ms}ms"
    }
}

/**
 * Non-blocking, GPU-accelerated floating live Action Toast overlay.
 *
 * Appears immediately at 0ms in LOADING phase with a spinner + indeterminate edge bar,
 * then morphs smoothly in-place into SUCCESS (verified ✓ + real kernel execution ms),
 * WARNING (!), or ERROR (✕). Never blocks user taps/scrolling elsewhere on screen.
 */
@Composable
fun ObsidianActionToastOverlay(
    state: ActionToastState?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = LocalIsArabic.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = state != null,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                initialOffsetY = { it / 2 + 40 }
            ) + fadeIn(tween(140)) + scaleIn(initialScale = 0.94f, animationSpec = tween(140)),
            exit = slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it / 2 + 30 }
            ) + fadeOut(tween(160)) + scaleOut(targetScale = 0.95f, animationSpec = tween(160))
        ) {
            if (state != null) {
                val targetAccent = when (state.phase) {
                    ActionToastPhase.LOADING -> ObsidianPalette.Cyan
                    ActionToastPhase.SUCCESS -> ObsidianPalette.Emerald
                    ActionToastPhase.WARNING -> ObsidianPalette.Amber
                    ActionToastPhase.ERROR -> ObsidianPalette.Coral
                }
                val accent by animateColorAsState(
                    targetValue = targetAccent,
                    animationSpec = tween(180),
                    label = "toast_accent"
                )
                val title = if (isAr) state.titleAr.ifBlank { state.titleEn } else state.titleEn.ifBlank { state.titleAr }
                val detail = if (isAr) state.detailAr.ifBlank { state.detailEn } else state.detailEn.ifBlank { state.detailAr }
                val elapsedLabel = ActionToastClassifier.formatElapsed(state.elapsedMs)

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = accent.copy(alpha = 0.25f), spotColor = accent.copy(alpha = 0.35f))
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(enabled = state.phase != ActionToastPhase.LOADING) {
                            onDismiss()
                        },
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.97f),
                    border = BorderStroke(1.2.dp, accent.copy(alpha = 0.62f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Animated Phase Glyph Capsule
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = state.phase,
                                    transitionSpec = { fadeIn(tween(130)) togetherWith fadeOut(tween(90)) },
                                    label = "toast_glyph"
                                ) { phase ->
                                    when (phase) {
                                        ActionToastPhase.LOADING -> CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.3.dp,
                                            color = ObsidianPalette.Cyan
                                        )
                                        ActionToastPhase.SUCCESS -> Text(
                                            text = "✓",
                                            color = ObsidianPalette.Emerald,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        ActionToastPhase.WARNING -> Text(
                                            text = "!",
                                            color = ObsidianPalette.Amber,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        ActionToastPhase.ERROR -> Text(
                                            text = "✕",
                                            color = ObsidianPalette.Coral,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.width(11.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (detail.isNotBlank() || state.verifiedValue.isNotBlank()) {
                                    Spacer(Modifier.height(1.dp))
                                    val sub = buildString {
                                        if (detail.isNotBlank()) append(detail)
                                        if (state.verifiedValue.isNotBlank()) {
                                            if (isNotEmpty()) append(" · ")
                                            append(state.verifiedValue.take(28))
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(Modifier.width(8.dp))

                            // Right Badge: Active ops count while loading OR real execution time on completion
                            when {
                                state.phase == ActionToastPhase.LOADING -> {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = ObsidianPalette.Cyan.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = if (state.pendingCount > 1) {
                                                if (isAr) "${state.pendingCount} نشطة" else "${state.pendingCount} active"
                                            } else {
                                                if (isAr) "تحقق…" else "LIVE"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ObsidianPalette.Cyan,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                elapsedLabel.isNotBlank() -> {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = accent.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = elapsedLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Sleek bottom progress bar while LOADING, solid subtle glow bar on completion
                        if (state.phase == ActionToastPhase.LOADING) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp),
                                color = ObsidianPalette.Cyan,
                                trackColor = ObsidianPalette.Cyan.copy(alpha = 0.16f)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .background(accent.copy(alpha = 0.55f))
                            )
                        }
                    }
                }
            }
        }
    }
}

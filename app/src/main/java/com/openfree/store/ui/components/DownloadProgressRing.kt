package com.openfree.store.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openfree.store.model.DownloadState
import com.openfree.store.ui.theme.LocalOpenFreeColors

/**
 * Animated circular progress ring wrapped cleanly around an app icon.
 * - Resolving: subtle pulsing ring while contacting GitHub
 * - Downloading (determinate %): smooth eased sweep arc matching real DownloadManager progress
 * - Downloading (indeterminate): rotating arc when total size is unknown
 * - Paused: steady amber ring + pause badge
 * - ReadyToInstall: animated success checkmark badge transitioning to direct Install
 * - Failed / Cancelled: clear error ring badge
 * Respects system reduced-motion setting (`ValueAnimator.areAnimatorsEnabled()`).
 */
@Composable
fun DownloadProgressRingFrame(
    state: DownloadState,
    ringSize: Dp,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 3.dp,
    content: @Composable () -> Unit
) {
    val showRing = state is DownloadState.Resolving ||
        state is DownloadState.Downloading ||
        state is DownloadState.Verifying ||
        state is DownloadState.ReadyToInstall ||
        state is DownloadState.Failed

    if (!showRing) {
        content()
        return
    }

    ActiveDownloadRingFrame(
        state = state,
        ringSize = ringSize,
        modifier = modifier,
        strokeWidth = strokeWidth,
        content = content
    )
}

@Composable
private fun ActiveDownloadRingFrame(
    state: DownloadState,
    ringSize: Dp,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 3.dp,
    content: @Composable () -> Unit
) {
    val colors = LocalOpenFreeColors.current
    val animationsEnabled = rememberAnimationsEnabled()

    val isResolving = state is DownloadState.Resolving || state is DownloadState.Verifying
    val isDownloading = state is DownloadState.Downloading
    val isPaused = (state as? DownloadState.Downloading)?.paused == true
    val isReady = state is DownloadState.ReadyToInstall
    val isFailed = state is DownloadState.Failed

    val rawPercent = (state as? DownloadState.Downloading)?.progressPercent
    val targetSweep = if (rawPercent != null) (rawPercent.coerceIn(0, 100) / 100f) * 360f else 0f
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = if (animationsEnabled) tween(durationMillis = 380, easing = FastOutSlowInEasing) else tween(0),
        label = "downloadSweep"
    )

    val needsSpin = animationsEnabled && (isResolving || (isDownloading && rawPercent == null))
    val needsPulse = animationsEnabled && isResolving
    val sharedInf = if (needsSpin || needsPulse) rememberInfiniteTransition(label = "downloadRingInf") else null
    val spinAngle = if (needsSpin && sharedInf != null) {
        val v by sharedInf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "downloadSpin"
        )
        v
    } else -90f
    val pulseAlpha = if (needsPulse && sharedInf != null) {
        val v by sharedInf.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "downloadPulse"
        )
        v
    } else 0.85f

    val a11yDesc = when (state) {
        is DownloadState.Resolving -> "Connecting to download"
        is DownloadState.Downloading -> {
            val pct = state.progressPercent?.let { "$it percent" } ?: "in progress"
            if (state.paused) "Download paused, $pct" else "Downloading, $pct"
        }
        is DownloadState.Verifying -> "Verifying APK integrity"
        is DownloadState.ReadyToInstall -> "Download complete, ready to install"
        is DownloadState.Failed -> "Download failed"
        DownloadState.Cancelled -> "Download cancelled"
        is DownloadState.NeedsPermission -> "Install permission required"
        DownloadState.Idle -> ""
    }

    val showRing = true

    Box(
        modifier = modifier
            .size(ringSize)
            .semantics { contentDescription = a11yDesc },
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.padding(if (showRing) strokeWidth + 2.dp else 0.dp)) {
            content()
        }

        if (showRing) {
            val trackColor = colors.cardBorder.copy(alpha = 0.65f)
            val activeColor = when {
                isFailed -> colors.error
                isPaused -> colors.warning
                isReady -> colors.accentTeal
                state is DownloadState.Verifying -> colors.accentTeal.copy(alpha = if (animationsEnabled) pulseAlpha else 0.85f)
                isResolving -> colors.accent.copy(alpha = if (animationsEnabled) pulseAlpha else 0.7f)
                else -> colors.accentTeal
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke
                )
                when {
                    isReady -> {
                        drawArc(
                            color = activeColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke
                        )
                    }
                    isFailed -> {
                        drawArc(
                            color = activeColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke
                        )
                    }
                    isResolving -> {
                        drawArc(
                            color = activeColor,
                            startAngle = if (animationsEnabled) spinAngle else -90f,
                            sweepAngle = 110f,
                            useCenter = false,
                            style = stroke
                        )
                    }
                    isDownloading && rawPercent != null -> {
                        drawArc(
                            color = activeColor,
                            startAngle = -90f,
                            sweepAngle = animatedSweep.coerceAtLeast(10f),
                            useCenter = false,
                            style = stroke
                        )
                    }
                    isDownloading -> {
                        drawArc(
                            color = activeColor,
                            startAngle = if (animationsEnabled) spinAngle else -90f,
                            sweepAngle = 96f,
                            useCenter = false,
                            style = stroke
                        )
                    }
                }
            }
        }

        // Animated status corner badge (success checkmark / paused / failed)
        AnimatedVisibility(
            visible = isReady || isPaused || isFailed,
            enter = if (animationsEnabled) scaleIn() + fadeIn() else fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 2.dp, y = 2.dp)
        ) {
            val badgeBg = when {
                isReady -> colors.accentTeal
                isPaused -> colors.warning
                else -> colors.error
            }
            val badgeIcon = when {
                isReady -> Icons.Default.Check
                isPaused -> Icons.Default.Pause
                else -> Icons.Default.Close
            }
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                if (isReady) {
                    AnimatedCompletionCheck(
                        color = if (colors.isDark) Color(0xFF03231D) else Color.White,
                        size = 13.dp,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

/** Compact inline progress ring suited for buttons and status rows. */
@Composable
fun CompactDownloadRing(
    state: DownloadState,
    size: Dp = 20.dp,
    strokeWidth: Dp = 2.5.dp,
    activeColor: Color = LocalOpenFreeColors.current.accentTeal,
    trackColor: Color = Color.White.copy(alpha = 0.25f)
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val pct = (state as? DownloadState.Downloading)?.progressPercent
    val sweep by animateFloatAsState(
        targetValue = if (pct != null) (pct.coerceIn(0, 100) / 100f) * 360f else 0f,
        animationSpec = if (animationsEnabled) tween(300, easing = FastOutSlowInEasing) else tween(0),
        label = "compactSweep"
    )
    val needsSpin = animationsEnabled && !(state is DownloadState.Downloading && pct != null)
    val spin = if (needsSpin) {
        val v by rememberInfiniteTransition(label = "compactSpin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "compactAngle"
        )
        v
    } else -90f

    Canvas(modifier = Modifier.size(size)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        drawArc(trackColor, 0f, 360f, false, style = stroke)
        if (state is DownloadState.Downloading && pct != null) {
            drawArc(activeColor, -90f, sweep.coerceAtLeast(14f), false, style = stroke)
        } else {
            drawArc(activeColor, if (animationsEnabled) spin else -90f, 100f, false, style = stroke)
        }
    }
}

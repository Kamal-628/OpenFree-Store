package com.openfree.store.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.openfree.store.ui.theme.LocalOpenFreeColors
import kotlinx.coroutines.delay

object MotionPrefs {
    private val animationsEnabledState = mutableStateOf(readSystemEnabled())
    private val lowRamDeviceState = mutableStateOf(false)

    private fun readSystemEnabled(): Boolean = try {
        ValueAnimator.areAnimatorsEnabled()
    } catch (_: Exception) {
        true
    }

    val animationsEnabled: Boolean
        get() = animationsEnabledState.value

    val decorativeMotionEnabled: Boolean
        get() = animationsEnabledState.value && !lowRamDeviceState.value

    fun init(context: android.content.Context) {
        lowRamDeviceState.value = try {
            val am = context.applicationContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            am?.isLowRamDevice == true
        } catch (_: Exception) {
            false
        }
        refresh()
    }

    fun refresh() {
        animationsEnabledState.value = readSystemEnabled()
    }
}

/** Checks Android's animator duration scale so reduced-motion users get instant transitions. */
@Composable
fun rememberAnimationsEnabled(): Boolean = MotionPrefs.animationsEnabled

/** Disables purely decorative infinite loops when reduced motion or low-RAM mode is active. */
@Composable
fun rememberDecorativeMotionEnabled(): Boolean = MotionPrefs.decorativeMotionEnabled

/** Tactile spring press scale modifier for cards and hero elements. */
@Composable
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f
): Modifier {
    val enabled = rememberAnimationsEnabled()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Subtle staggered entrance for list rows and cards (capped delay so fast scrolling never stalls). */
@Composable
fun StaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val enabled = rememberAnimationsEnabled()
    var visible by remember { mutableStateOf(!enabled || index > 7) }
    LaunchedEffect(Unit) {
        if (!visible) {
            delay((index.coerceAtMost(7) * 28L))
            visible = true
        }
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (enabled) {
            fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 6 }
        } else {
            fadeIn(tween(0))
        },
        exit = fadeOut(tween(150))
    ) {
        content()
    }
}

/** Joyful spring-pop favorite/heart toggle button with accessible label. */
@Composable
fun AnimatedHeartButton(
    isFavorite: Boolean,
    label: String,
    tintActive: Color = Color(0xFFFF5C8A),
    tintInactive: Color = LocalOpenFreeColors.current.textMuted,
    size: Dp = 38.dp,
    iconSize: Dp = 19.dp,
    onClick: () -> Unit
) {
    val enabled = rememberAnimationsEnabled()
    var pop by remember { mutableStateOf(false) }
    LaunchedEffect(isFavorite) {
        if (isFavorite && enabled) {
            pop = true
            delay(180)
            pop = false
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pop) 1.32f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "heartPop"
    )
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = label }
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = null,
            tint = if (isFavorite) tintActive else tintInactive,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        )
    }
}

/** Animated counter text sliding smoothly whenever an integer stat changes. */
@Composable
fun AnimatedCounterText(
    count: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val enabled = rememberAnimationsEnabled()
    AnimatedContent(
        targetState = count,
        modifier = modifier,
        transitionSpec = {
            if (!enabled) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (slideInVertically { it / 2 } + fadeIn(tween(180))) togetherWith
                    (slideOutVertically { -it / 2 } + fadeOut(tween(140)))
            }
        },
        label = "counter"
    ) { value ->
        Text(text = value.toString(), style = style, color = color)
    }
}

/** Smooth diagonal shimmer skeleton box for loading states. */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp
) {
    val colors = LocalOpenFreeColors.current
    val enabled = rememberDecorativeMotionEnabled()
    val base = if (colors.isDark) Color(0xFF1D2036) else Color(0xFFE6E9F5)
    val highlight = if (colors.isDark) Color(0xFF2B3050) else Color(0xFFF3F5FC)

    val brush = if (enabled) {
        val transition = rememberInfiniteTransition(label = "shimmer")
        val shift by transition.animateFloat(
            initialValue = 0f,
            targetValue = 900f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmerShift"
        )
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(shift - 300f, 0f),
            end = Offset(shift, 120f)
        )
    } else {
        Brush.linearGradient(listOf(base, base))
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush)
    )
}

/** Skeleton card shown while fetching latest release details on DetailScreen. */
@Composable
fun ReleaseSkeletonCard() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShimmerBox(modifier = Modifier.fillMaxWidth(0.55f).height(18.dp), cornerRadius = 8.dp)
        ShimmerBox(modifier = Modifier.fillMaxWidth(0.85f).height(13.dp), cornerRadius = 6.dp)
        Spacer(Modifier.height(2.dp))
        ShimmerBox(modifier = Modifier.fillMaxWidth().height(54.dp), cornerRadius = 14.dp)
    }
}

/** Animated pill-scale entrance helper for badges. */
@Composable
fun PopInBadge(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    val enabled = rememberAnimationsEnabled()
    AnimatedVisibility(
        visible = visible,
        enter = if (enabled) scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn() else fadeIn(tween(0)),
        exit = fadeOut(tween(140))
    ) {
        content()
    }
}

/** Original OpenFree concentric pulsing Canvas halo for empty states (respects reduced motion). */
@Composable
fun AnimatedOrbHalo(
    tint: Color,
    size: Dp = 96.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val enabled = rememberDecorativeMotionEnabled()
    val pulse = if (enabled) {
        val transition = rememberInfiniteTransition(label = "orbHalo")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbPulse"
        )
        p
    } else {
        0.5f
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
            val baseR = this.size.minDimension * 0.31f
            val maxR = this.size.minDimension * 0.49f
            val r1 = baseR + (maxR - baseR) * pulse
            val r2 = baseR + (maxR - baseR) * ((pulse + 0.5f) % 1f)
            drawCircle(
                color = tint.copy(alpha = (1f - pulse) * 0.22f),
                radius = r1,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = tint.copy(alpha = (1f - ((pulse + 0.5f) % 1f)) * 0.16f),
                radius = r2,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = tint.copy(alpha = 0.12f),
                radius = baseR
            )
        }
        content()
    }
}

/** Shimmer skeleton card matching AppRow geometry so loading transitions never jump. */
@Composable
fun AppRowSkeleton(modifier: Modifier = Modifier) {
    val colors = LocalOpenFreeColors.current
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            ShimmerBox(modifier = Modifier.size(54.dp), cornerRadius = 15.dp)
            androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShimmerBox(modifier = Modifier.fillMaxWidth(0.55f).height(15.dp), cornerRadius = 6.dp)
                ShimmerBox(modifier = Modifier.fillMaxWidth(0.38f).height(11.dp), cornerRadius = 5.dp)
                ShimmerBox(modifier = Modifier.fillMaxWidth(0.88f).height(12.dp), cornerRadius = 5.dp)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
            ShimmerBox(modifier = Modifier.size(width = 56.dp, height = 34.dp), cornerRadius = 12.dp)
        }
    }
}

/** Subtle spring scale+fade entrance for modal dialogs and popups. */
@Composable
fun DialogEntrance(content: @Composable () -> Unit) {
    val enabled = rememberAnimationsEnabled()
    var shown by remember { mutableStateOf(!enabled) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = if (enabled) {
            scaleIn(
                initialScale = 0.92f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(tween(180))
        } else {
            fadeIn(tween(0))
        },
        exit = fadeOut(tween(120))
    ) {
        content()
    }
}

/**
 * Original OpenFree dual-phase Canvas sine-wave loader for initial/detail loading states.
 * Never used per-row in scrolling lists; renders a static wave when reduced motion is enabled.
 */
@Composable
fun OpenFreeWaveLoader(
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    primaryColor: Color = LocalOpenFreeColors.current.accentTeal,
    secondaryColor: Color = LocalOpenFreeColors.current.accent,
    cycles: Float = 2.5f
) {
    val enabled = rememberDecorativeMotionEnabled()
    val phase = if (enabled) {
        val transition = rememberInfiniteTransition(label = "waveLoader")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * kotlin.math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
        p
    } else {
        0f
    }
    val mainPath = remember { androidx.compose.ui.graphics.Path() }
    val echoPath = remember { androidx.compose.ui.graphics.Path() }
    val waveBrush = remember(primaryColor, secondaryColor) {
        Brush.horizontalGradient(listOf(secondaryColor, primaryColor, secondaryColor))
    }

    androidx.compose.foundation.Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = "Loading" }
    ) {
        val w = size.width
        val midY = size.height / 2f
        val amp = (size.height * 0.30f).coerceAtLeast(2f)
        val steps = 36

        mainPath.reset()
        echoPath.reset()
        for (i in 0..steps) {
            val nx = i.toFloat() / steps
            val x = nx * w
            val y1 = midY + com.openfree.store.data.CatalogUtils.computeWaveY(nx, phase, amp, cycles)
            val y2 = midY + com.openfree.store.data.CatalogUtils.computeWaveY(nx, phase + 1.35f, amp * 0.65f, cycles)
            if (i == 0) {
                mainPath.moveTo(x, y1)
                echoPath.moveTo(x, y2)
            } else {
                mainPath.lineTo(x, y1)
                echoPath.lineTo(x, y2)
            }
        }
        drawPath(
            path = echoPath,
            color = secondaryColor.copy(alpha = 0.28f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
        drawPath(
            path = mainPath,
            brush = waveBrush,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = 2.8.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
    }
}

/**
 * Original OpenFree wavy download progress bar for DetailScreen active downloads only.
 * Smoothly morphs to a straight completed line when progress reaches 100% or paused.
 * Zero cost when idle because it is only composed inside active DownloadState branches.
 */
@Composable
fun WavyProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    height: Dp = 14.dp,
    activeColor: Color = if (paused) LocalOpenFreeColors.current.warning else LocalOpenFreeColors.current.accentTeal,
    trackColor: Color = LocalOpenFreeColors.current.surfaceElevated
) {
    val enabled = rememberAnimationsEnabled()
    val clampedTarget = (progress ?: 0f).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedTarget,
        animationSpec = if (enabled) tween(320, easing = FastOutSlowInEasing) else tween(0),
        label = "wavyBarProgress"
    )
    val shouldWave = enabled && !paused && (progress == null || clampedTarget < 0.999f)
    val phase = if (shouldWave) {
        val transition = rememberInfiniteTransition(label = "wavyBar")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * kotlin.math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavyBarPhase"
        )
        p
    } else {
        0f
    }
    val wavePath = remember { androidx.compose.ui.graphics.Path() }

    androidx.compose.foundation.Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = if (progress != null) {
                    "Download progress ${(clampedTarget * 100).toInt()} percent"
                } else {
                    "Downloading"
                }
            }
    ) {
        val w = size.width
        val midY = size.height / 2f
        val strokeW = 4.dp.toPx()
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = strokeW,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )

        // Track line
        drawLine(
            color = trackColor,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = strokeW,
            cap = androidx.compose.ui.graphics.StrokeCap.Round
        )

        val amp = if (shouldWave) (size.height * 0.28f).coerceAtMost(4.dp.toPx()) else 0f
        val startX: Float
        val endX: Float
        if (progress == null) {
            val segW = w * 0.36f
            val travel = (phase / (2.0 * kotlin.math.PI).toFloat()) * (w + segW) - segW
            startX = travel.coerceIn(0f, w)
            endX = (travel + segW).coerceIn(0f, w)
        } else {
            startX = 0f
            endX = w * animatedProgress.coerceAtLeast(0.02f)
        }

        if (endX <= startX) return@Canvas
        if (amp <= 0.1f) {
            drawLine(
                color = activeColor,
                start = Offset(startX, midY),
                end = Offset(endX, midY),
                strokeWidth = strokeW,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            return@Canvas
        }

        wavePath.reset()
        val span = endX - startX
        val steps = 28
        for (i in 0..steps) {
            val local = i.toFloat() / steps
            val x = startX + local * span
            val nx = (x / w).coerceIn(0f, 1f)
            val y = midY + com.openfree.store.data.CatalogUtils.computeWaveY(nx, -phase, amp, cycles = 4.5f)
            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }
        drawPath(path = wavePath, color = activeColor, style = stroke)
    }
}

/** Crisp original Canvas checkmark draw-in + pop animation for completed downloads. */
@Composable
fun AnimatedCompletionCheck(
    color: Color,
    size: Dp = 14.dp,
    strokeWidth: Dp = 2.dp
) {
    val enabled = rememberAnimationsEnabled()
    var started by remember { mutableStateOf(!enabled) }
    LaunchedEffect(Unit) { started = true }
    val raw by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = if (enabled) tween(durationMillis = 360, easing = FastOutSlowInEasing) else tween(0),
        label = "checkDraw"
    )
    val eased = com.openfree.store.data.CatalogUtils.computeCheckmarkProgress(raw)
    val checkPath = remember { androidx.compose.ui.graphics.Path() }

    androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p1 = Offset(w * 0.18f, h * 0.54f)
        val p2 = Offset(w * 0.42f, h * 0.78f)
        val p3 = Offset(w * 0.84f, h * 0.26f)

        checkPath.reset()
        checkPath.moveTo(p1.x, p1.y)
        if (eased <= 0.42f) {
            val t = (eased / 0.42f).coerceIn(0f, 1f)
            checkPath.lineTo(p1.x + (p2.x - p1.x) * t, p1.y + (p2.y - p1.y) * t)
        } else {
            val t = ((eased - 0.42f) / 0.58f).coerceIn(0f, 1f)
            checkPath.lineTo(p2.x, p2.y)
            checkPath.lineTo(p2.x + (p3.x - p2.x) * t, p2.y + (p3.y - p2.y) * t)
        }
        drawPath(
            path = checkPath,
            color = color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = strokeWidth.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )
    }
}

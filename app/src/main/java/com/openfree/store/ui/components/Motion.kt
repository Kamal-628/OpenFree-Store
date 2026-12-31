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

private object MotionPrefs {
    val animationsEnabled: Boolean by lazy {
        try { ValueAnimator.areAnimatorsEnabled() } catch (_: Exception) { true }
    }
}

/** Checks Android's animator duration scale so reduced-motion users get instant transitions. */
@Composable
fun rememberAnimationsEnabled(): Boolean = MotionPrefs.animationsEnabled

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
    val enabled = rememberAnimationsEnabled()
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
    val enabled = rememberAnimationsEnabled()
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

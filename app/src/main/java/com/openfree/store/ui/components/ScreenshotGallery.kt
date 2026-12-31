package com.openfree.store.ui.components

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openfree.store.data.ScreenshotLoader
import com.openfree.store.model.StoreApp
import com.openfree.store.ui.theme.LocalOpenFreeColors
import java.util.concurrent.atomic.AtomicBoolean

private val galleryMainHandler = Handler(Looper.getMainLooper())

/**
 * Horizontal screenshot carousel for DetailScreen ONLY (never rendered inside catalog list rows).
 * Lazy-loaded, downsampled, cached, with shimmer skeleton + error placeholder and full-screen zoom viewer.
 */
@Composable
fun ScreenshotGallery(
    app: StoreApp,
    modifier: Modifier = Modifier
) {
    val screenshots = app.screenshots
    if (screenshots.isEmpty()) return

    val colors = LocalOpenFreeColors.current
    var viewerInitialIndex by remember(app.packageName) { mutableIntStateOf(-1) }
    val sourceLabel = remember(screenshots) { app.screenshotsSourceLabel }

    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(
            text = "Screenshots",
            subtitle = "Official via $sourceLabel (${screenshots.size}) • Tap to enlarge",
            modifier = Modifier.padding(horizontal = 0.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            itemsIndexed(screenshots, key = { idx, url -> "${idx}_$url" }) { index, url ->
                ScreenshotThumbnailCard(
                    url = url,
                    appName = app.name,
                    index = index,
                    total = screenshots.size,
                    borderColor = colors.cardBorder,
                    surfaceColor = colors.surfaceElevated,
                    onClick = { viewerInitialIndex = index }
                )
            }
        }
    }

    if (viewerInitialIndex in screenshots.indices) {
        FullscreenScreenshotDialog(
            appName = app.name,
            screenshots = screenshots,
            initialIndex = viewerInitialIndex,
            sourceLabel = sourceLabel,
            onDismiss = { viewerInitialIndex = -1 }
        )
    }
}

@Composable
private fun ScreenshotThumbnailCard(
    url: String,
    appName: String,
    index: Int,
    total: Int,
    borderColor: Color,
    surfaceColor: Color,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    var bitmap by remember(url) {
        mutableStateOf(ScreenshotLoader.getCachedBitmap(url, ScreenshotLoader.PREVIEW_MAX_PX)?.asImageBitmap())
    }
    var failed by remember(url) { mutableStateOf(false) }

    DisposableEffect(url) {
        val cancelled = AtomicBoolean(false)
        if (bitmap == null) {
            failed = false
            ScreenshotLoader.loadScreenshotAsync(context, url, ScreenshotLoader.PREVIEW_MAX_PX, cancelled) { loaded ->
                galleryMainHandler.post {
                    if (!cancelled.get()) {
                        if (loaded != null) {
                            bitmap = loaded.asImageBitmap()
                        } else {
                            failed = true
                        }
                    }
                }
            }
        }
        onDispose { cancelled.set(true) }
    }

    val bmp = bitmap
    val aspect = if (bmp != null && bmp.height > 0) {
        (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.45f, 1.85f)
    } else {
        0.56f
    }
    val cardHeight = 220.dp
    val cardWidth = (cardHeight * aspect).coerceIn(108.dp, 310.dp)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !failed, onClick = onClick)
    ) {
        when {
            bmp != null -> {
                Image(
                    bitmap = bmp,
                    contentDescription = "$appName screenshot ${index + 1} of $total",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            failed -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrokenImage,
                        contentDescription = "Screenshot unavailable",
                        tint = colors.textMuted,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Unavailable", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                }
            }
            else -> {
                ShimmerBox(modifier = Modifier.fillMaxSize(), cornerRadius = 16.dp)
            }
        }
    }
}

@Composable
private fun FullscreenScreenshotDialog(
    appName: String,
    screenshots: List<String>,
    initialIndex: Int,
    sourceLabel: String,
    onDismiss: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { screenshots.size })
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                ZoomableScreenshotPage(
                    url = screenshots[page],
                    contentDescription = "$appName screenshot ${page + 1} of ${screenshots.size}"
                )
            }

            // Top overlay bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${screenshots.size}  •  $sourceLabel",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close screenshots", tint = Color.White)
                }
            }

            // Bottom subtle hint
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
            ) {
                Text(
                    text = "Swipe to browse • Double-tap or pinch to zoom",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun ZoomableScreenshotPage(
    url: String,
    contentDescription: String
) {
    val context = LocalContext.current
    var bitmap by remember(url) {
        mutableStateOf(
            ScreenshotLoader.getCachedBitmap(url, ScreenshotLoader.FULLSCREEN_MAX_PX)?.asImageBitmap()
                ?: ScreenshotLoader.getCachedBitmap(url, ScreenshotLoader.PREVIEW_MAX_PX)?.asImageBitmap()
        )
    }
    var failed by remember(url) { mutableStateOf(false) }
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }

    DisposableEffect(url) {
        val cancelled = AtomicBoolean(false)
        ScreenshotLoader.loadScreenshotAsync(context, url, ScreenshotLoader.FULLSCREEN_MAX_PX, cancelled) { loaded ->
            galleryMainHandler.post {
                if (!cancelled.get()) {
                    if (loaded != null) {
                        bitmap = loaded.asImageBitmap()
                    } else if (bitmap == null) {
                        failed = true
                    }
                }
            }
        }
        onDispose { cancelled.set(true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(url) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(url) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = nextScale
                    offset = if (nextScale <= 1.01f) {
                        Offset.Zero
                    } else {
                        val maxX = (size.width * (nextScale - 1f)) / 2f
                        val maxY = (size.height * (nextScale - 1f)) / 2f
                        Offset(
                            x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                            y = (offset.y + pan.y).coerceIn(-maxY, maxY)
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        when {
            bmp != null -> {
                Image(
                    bitmap = bmp,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
            failed -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.BrokenImage, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Could not load screenshot", color = Color.White.copy(alpha = 0.75f))
                }
            }
            else -> {
                CircularProgressIndicator(color = Color.White)
            }
        }
    }
}

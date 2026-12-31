package com.openfree.store.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openfree.store.ui.theme.LocalOpenFreeColors

@Composable
fun WhatsNewDialog(
    versionName: String,
    onDismiss: () -> Unit
) {
    val colors = LocalOpenFreeColors.current
    val highlights = listOf(
        "Original OpenFree animations (Canvas wave loader, wavy download progress bar, completion checkmark draw-in, GPU slide/scale tab & Detail transitions, and hero aurora ribbon) — zero cost when idle and paused while scrolling",
        "Initial/detail shimmer skeletons & wave loaders with reduced-motion refresh on resume",
        "Stopped idle download-ring animations: idle rows no longer run continuous frame loops or extra Canvas layers",
        "Eliminated per-row PackageManager Binder IPC & NameNotFoundException storms with a single startup scan and negative cache",
        "Downsampled icon decoding to 160 px (down from 512 px), added fast cached hex keys, off-screen load cancellation, and stopped wiping the icon cache on resume",
        "Added windowed list pagination (60 apps per page with auto-load near the bottom) on Home, Categories, and Search while keeping full counts, sorting, and search",
        "Moved catalog JSON parsing, installed-app scanning, and cached APK reconciliation off the main thread on startup and resume",
        "Precomputed row labels, cached colors/shapes, and removed animateItem() on the 1,295-app list (APK remains debug-signed; please recheck scroll & animation smoothness on device)"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, null, tint = colors.accentTeal)
                Spacer(Modifier.width(8.dp))
                Text("What's new in v$versionName", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            DialogEntrance {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    highlights.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                Icons.Default.CheckCircle,
                                null,
                                tint = colors.accentTeal,
                                modifier = Modifier.padding(top = 2.dp).size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(item, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Awesome", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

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
        "Real app icons for all 25 catalog apps with LRU + disk caching and multi-level fallbacks",
        "Animated circular download progress rings on icons, action buttons, and detail cards",
        "APK download caching with direct Install (no re-download if installer was cancelled)",
        "In-app self-update popup with Update now, Later (24h snooze), and Skip version",
        "Wi-Fi-only downloads toggle and offline release metadata disk cache",
        "Recently viewed apps strip, search history chips, and Similar apps carousel",
        "Backup & restore JSON export/import for favorites, settings, and history"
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
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Awesome", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

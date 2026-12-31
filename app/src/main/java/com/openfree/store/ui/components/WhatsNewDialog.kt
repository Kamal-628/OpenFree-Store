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
        "Catalog expanded from 25 to 1,295 verified open-source Android apps across 14 categories",
        "Official multi-source downloads: GitHub, F-Droid, IzzyOnDroid, GitLab, and Codeberg (restoring Aurora Store, VLC, OsmAnd, AntennaPod, Joplin, KDE Connect, and Standard Notes)",
        "Real GitHub stars and latest-release download counts baked into the catalog with rate-limit backoff",
        "New sort options: Most starred and Most downloaded on Home and Search",
        "20 MB byte-bounded LRU icon cache with request deduplication, smooth fade-ins, pressScale, and animateItem() list transitions",
        "Added VAULTX and Mitra plus multi-source CI verification across all 1,295 apps"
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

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
        "Huge catalog expansion: 1,294 → 6,019 verified open-source apps (+4,725 net new) across F-Droid (4,185), GitHub (1,239), IzzyOnDroid (578), and Codeberg (17)",
        "Official app screenshots on detail pages: 4,507 / 6,019 apps (74.9%) with 20,641 URLs from F-Droid & IzzyOnDroid Fastlane metadata — lazy-loaded, downsampled, cached separately, with full-screen swipe/zoom viewer",
        "Strict legal & safety exclusions enforced: Morphe, ReVanced, modded/patched clones, unofficial YT Music/streaming clients, Xposed modules, piracy/debrid/booru/nhentai, and social downloaders blocked (89 removed total incl. Aurora Store, OsmAnd & Thor anti-features)",
        "Honest trust labels & anti-feature disclosure: 794 apps with NonFreeNet/TetheredNet are clearly flagged (incl. 107 legacy GitHub apps backfilled from F-Droid/IzzyOnDroid), missing stats show 'unknown', and verification scope is stated honestly",
        "Smooth performance at 6k+ scale: streaming JsonReader catalog parse, precomputed search index with 120 ms debounce, 60-item windowed pagination, and reduced-motion / low-RAM aware animations",
        "Security & CI hardening: HTTPS-only redirects, collision-proof APK filenames, HTTP 206 Content-Range verification, pinned RSA 4096 self-update cert check, and split read/write GitHub Actions release pipeline"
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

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
        "Fixed in-app self-update 0% / \"Unknown size\" download bug by replacing Android DownloadManager with a direct HTTPS streaming downloader",
        "Properly follows GitHub cross-origin redirects with User-Agent/Accept headers, supports HTTP Range resume, uses GitHub API asset size when Content-Length is missing, and handles 403/429 rate limits cleanly with Retry",
        "Added Verifying stage checking non-empty size, ZIP APK header (PK\\x03\\x04), and SHA-256 digest when provided by GitHub API",
        "Includes original OpenFree animations (Canvas wave loader, wavy download bar, checkmark draw-in, GPU transitions, hero aurora ribbon) with all v1.4.1 scroll safeguards intact",
        "Added optional CI-secrets-based release signing config and Fastlane metadata for IzzyOnDroid submission readiness",
        "Please retest in-app update, scrolling, and animations on your phone"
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

package com.openfree.store.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.openfree.store.data.CatalogRepository
import com.openfree.store.model.StoreApp
import com.openfree.store.ui.theme.LocalOpenFreeColors

fun appBrandColor(app: StoreApp, fallback: Color): Color = try {
    Color(android.graphics.Color.parseColor(app.color))
} catch (_: Exception) {
    fallback
}

fun categoryIcon(category: String): ImageVector = when (category.lowercase()) {
    "communication" -> Icons.Default.Forum
    "media" -> Icons.Default.PlayCircle
    "security" -> Icons.Default.Shield
    "productivity" -> Icons.Default.EditNote
    "travel" -> Icons.Default.Map
    "tools" -> Icons.Default.Build
    "social" -> Icons.Default.Groups
    "photos" -> Icons.Default.PhotoLibrary
    else -> Icons.Default.Apps
}

fun categoryColor(category: String, fallback: Color): Color = when (category.lowercase()) {
    "communication" -> Color(0xFF2C6BED)
    "media" -> Color(0xFFE53935)
    "security" -> Color(0xFF6D4AFF)
    "productivity" -> Color(0xFF1E88E5)
    "travel" -> Color(0xFF2E7D32)
    "tools" -> Color(0xFF00897B)
    "social" -> Color(0xFFEF6C00)
    "photos" -> Color(0xFF7B1FA2)
    else -> fallback
}

@Composable
fun AppIcon(
    app: StoreApp,
    size: Dp = 56.dp,
    cornerRadius: Dp = (size * 0.28f).coerceAtLeast(10.dp),
    refreshKey: Int = 0
) {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    val base = appBrandColor(app, colors.accent)
    val installedBitmap = remember(app.packageName, refreshKey) {
        try {
            CatalogRepository.installedAppIcon(context, app.packageName)?.toBitmap()?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    if (installedBitmap != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .border(0.75.dp, colors.cardBorder, shape)
        ) {
            Image(
                bitmap = installedBitmap,
                contentDescription = "${app.name} icon",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        val secondary = Color(
            red = (base.red * 0.45f + colors.accentTeal.red * 0.55f).coerceIn(0f, 1f),
            green = (base.green * 0.45f + colors.accentTeal.green * 0.55f).coerceIn(0f, 1f),
            blue = (base.blue * 0.45f + colors.accentTeal.blue * 0.55f).coerceIn(0f, 1f)
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Brush.linearGradient(listOf(base, secondary)))
                .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape),
            contentAlignment = Alignment.Center
        ) {
            val fontSize = (size.value * 0.46f).sp
            Text(
                text = app.name.take(1).uppercase(),
                color = if (base.luminance() > 0.72f) Color(0xFF12121E) else Color.White,
                fontSize = fontSize,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun AppRow(
    app: StoreApp,
    installedVersion: String?,
    isFavorite: Boolean,
    updateTag: String? = null,
    knownLatestTag: String? = null,
    refreshKey: Int = 0,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    onPrimaryAction: () -> Unit = onClick
) {
    val colors = LocalOpenFreeColors.current
    val isInstalled = installedVersion != null
    val hasUpdate = !updateTag.isNullOrBlank()
    val catTint = categoryColor(app.category, colors.accent)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, if (hasUpdate) colors.accentTeal.copy(alpha = 0.6f) else colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(app = app, size = 54.dp, refreshKey = refreshKey)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Default.Verified,
                        contentDescription = "Verified open-source repository",
                        tint = colors.accentTeal,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(catTint)
                    )
                    Text(
                        text = "${app.category} • ${app.license}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when {
                        hasUpdate -> {
                            PillBadge(
                                text = "Update → $updateTag",
                                containerColor = colors.accentTeal.copy(alpha = 0.22f),
                                contentColor = colors.accentTeal
                            )
                        }
                        isInstalled -> {
                            PillBadge(
                                text = "Installed $installedVersion",
                                containerColor = colors.accentTeal.copy(alpha = 0.14f),
                                contentColor = colors.accentTeal
                            )
                        }
                        !knownLatestTag.isNullOrBlank() -> {
                            PillBadge(
                                text = "Recommended $knownLatestTag",
                                containerColor = colors.accent.copy(alpha = 0.16f),
                                contentColor = colors.accent
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .size(38.dp)
                        .semantics {
                            contentDescription = if (isFavorite) "Remove ${app.name} from saved" else "Save ${app.name}"
                        }
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) Color(0xFFFF5C8A) else colors.textMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                val actionBg = when {
                    hasUpdate -> colors.accentTeal
                    isInstalled -> colors.surfaceElevated
                    else -> colors.accent
                }
                val actionFg = when {
                    hasUpdate -> if (colors.isDark) Color(0xFF03231D) else Color.White
                    isInstalled -> colors.textPrimary
                    else -> colors.onAccent
                }
                val actionText = when {
                    hasUpdate -> "Update"
                    isInstalled -> "Open"
                    else -> "Get"
                }
                Button(
                    onClick = onPrimaryAction,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = actionBg, contentColor = actionFg),
                    border = if (isInstalled && !hasUpdate) BorderStroke(1.dp, colors.cardBorder) else null,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) {
                    Text(actionText, style = MaterialTheme.typography.labelLarge, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun PillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun TrustBadge(
    modifier: Modifier = Modifier,
    expandable: Boolean = true
) {
    val colors = LocalOpenFreeColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.trustBg,
        border = BorderStroke(1.dp, colors.trustBorder),
        modifier = modifier
            .fillMaxWidth()
            .then(if (expandable) Modifier.clickable { expanded = !expanded } else Modifier)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.accentTeal.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Verified trust badge",
                        tint = colors.accentTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verified open-source sources",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.trustTitle,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Public, non-archived GitHub repos — APKs install straight from the developer's release.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.trustSubtitle
                    )
                }
                if (expandable) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Hide trust details" else "Show trust details",
                        tint = colors.trustSubtitle
                    )
                }
            }
            AnimatedVisibility(visible = expandable && expanded) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = colors.trustBorder)
                    Spacer(Modifier.height(2.dp))
                    TrustBullet("CI runs scripts/verify_sources.py to verify every repo is public, active, and licensed.")
                    TrustBullet("APKs are downloaded straight from GitHub releases — never repackaged or modified.")
                    TrustBullet("Android enforces signing-key matching on updates; source & license are shown on every page.")
                    TrustBullet("Note: OpenFree Store does not run a cloud antivirus scan — inspect any source repo anytime.")
                }
            }
        }
    }
}

@Composable
private fun TrustBullet(text: String) {
    val colors = LocalOpenFreeColors.current
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = colors.accentTeal,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(14.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.trustSubtitle
        )
    }
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val colors = LocalOpenFreeColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun StatusBanner(
    icon: ImageVector,
    title: String,
    tint: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = tint)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalOpenFreeColors.current.textSecondary)
                }
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onAction) {
                    Text(actionLabel, color = tint, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = LocalOpenFreeColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.surfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

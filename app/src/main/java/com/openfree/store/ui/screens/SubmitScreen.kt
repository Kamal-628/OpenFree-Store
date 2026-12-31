package com.openfree.store.ui.screens

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openfree.store.data.CatalogRepository
import com.openfree.store.data.CatalogUtils
import com.openfree.store.model.SubmissionCheckResult
import com.openfree.store.ui.components.StatusBanner
import com.openfree.store.ui.components.categoryIcon
import com.openfree.store.ui.theme.LocalOpenFreeColors
import kotlin.concurrent.thread

private val submitCategories = listOf(
    "Tools", "Media", "Security", "Communication", "Productivity", "Reading",
    "Photos", "Browsers", "Education", "Health", "Games", "Travel", "Development", "Social"
)

@Composable
fun SubmitScreen() {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var name by remember { mutableStateOf("") }
    var repo by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }
    var license by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Tools") }
    var desc by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }

    var verifying by remember { mutableStateOf(false) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    var verifyResult by remember { mutableStateOf<SubmissionCheckResult?>(null) }

    val repoTrimmed = CatalogUtils.normalizeRepoInput(repo)
    val isRepoValid = CatalogUtils.validateRepoSlug(repoTrimmed)
    val isNameValid = name.trim().length >= 2
    val isDescValid = desc.trim().length >= 10
    val isFormValid = isNameValid && isRepoValid

    // Clear stale verification result when repo slug changes
    LaunchedEffect(repoTrimmed) {
        if (verifyResult?.repoHealth?.fullName?.equals(repoTrimmed, ignoreCase = true) == false) {
            verifyResult = null
        }
        verifyError = null
    }

    fun runVerification() {
        val targetRepo = repoTrimmed
        if (!isRepoValid || verifying) return
        verifying = true
        verifyError = null
        verifyResult = null
        thread(name = "openfree-submit-verify") {
            try {
                val res = CatalogRepository.verifySubmissionRepo(targetRepo)
                mainHandler.post {
                    if (repoTrimmed != targetRepo) return@post
                    verifyResult = res
                    verifying = false
                    // Auto-fill fields from verified GitHub metadata where blank
                    if (name.isBlank()) {
                        name = res.repoHealth.fullName.substringAfter('/')
                            .replace('-', ' ').replace('_', ' ')
                            .replaceFirstChar { it.uppercase() }
                    }
                    if (license.isBlank() && !res.repoHealth.licenseSpdx.isNullOrBlank() && res.repoHealth.licenseSpdx != "NOASSERTION") {
                        license = res.repoHealth.licenseSpdx
                    }
                    if (desc.isBlank() && res.repoHealth.description.isNotBlank()) {
                        desc = res.repoHealth.description
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    if (repoTrimmed != targetRepo) return@post
                    verifyError = e.message ?: "Failed to verify repository on GitHub."
                    verifying = false
                }
            }
        }
    }

    fun buildIssueBody(): String = buildString {
        append("**App name:** ${name.trim()}\n")
        append("**GitHub repo:** $repoTrimmed\n")
        append("**Category:** $category\n")
        if (packageName.isNotBlank()) append("**Package name:** ${packageName.trim()}\n")
        if (license.isNotBlank()) append("**License:** ${license.trim()}\n")
        append("\n**Description:**\n${desc.trim().ifBlank { "(Add short description)" }}\n")
        verifyResult?.let { res ->
            append("\n**Automated pre-flight check (from app):**\n")
            res.checks.forEach { c ->
                val mark = if (c.passed) "x" else " "
                append("- [$mark] ${c.label}: ${c.detail}\n")
            }
        }
    }

    fun buildCatalogSnippet(): String = CatalogUtils.buildCatalogJsonEntry(
        name = name.ifBlank { repoTrimmed.substringAfter('/') },
        packageName = packageName,
        repo = repoTrimmed,
        category = category,
        description = desc,
        license = license
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp)
    ) {
        Text(
            text = "Submit your app",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Submit any legal open-source Android app (GitHub pre-flight check below; F-Droid, IzzyOnDroid, Codeberg & GitLab links can also be submitted via issue).",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted
        )

        Spacer(Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.trustBg,
            border = BorderStroke(1.dp, colors.trustBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Listing requirements",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.trustTitle
                )
                RequirementRow("Public, non-archived GitHub repository")
                RequirementRow("Open-source license detected in the repo")
                RequirementRow("At least one .apk attached to the latest GitHub release")
                RequirementRow("No modded/patched clones, piracy, NSFW, Xposed, tracking, or ads")
            }
        }

        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = repo,
            onValueChange = { repo = it },
            label = { Text("GitHub repo (owner/name or URL) *") },
            placeholder = { Text("e.g. organicmaps/organicmaps") },
            leadingIcon = { Icon(Icons.Default.Code, null) },
            isError = (repo.isNotBlank() || attempted) && !isRepoValid,
            supportingText = {
                Text(
                    if ((repo.isNotBlank() || attempted) && !isRepoValid)
                        "Use owner/repo format or paste a github.com URL."
                    else "Normalized: ${if (isRepoValid) repoTrimmed else "owner/name"}"
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))
        FilledTonalButton(
            onClick = ::runVerification,
            enabled = isRepoValid && !verifying,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            if (verifying) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Checking GitHub repository...")
            } else {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Verify repository on GitHub")
            }
        }

        if (verifyError != null) {
            Spacer(Modifier.height(10.dp))
            StatusBanner(
                icon = Icons.Default.ErrorOutline,
                title = "Verification failed",
                subtitle = verifyError,
                tint = colors.error,
                containerColor = colors.errorBg,
                actionLabel = "Retry",
                onAction = ::runVerification
            )
        }

        verifyResult?.let { res ->
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (res.passedAll) colors.trustBg else colors.warning.copy(alpha = 0.1f),
                border = BorderStroke(
                    1.dp,
                    if (res.passedAll) colors.trustBorder else colors.warning.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (res.passedAll) "All checks passed" else "Needs attention before listing",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (res.passedAll) colors.trustTitle else colors.warning
                        )
                        Text(
                            text = if (res.repoHealth.stars > 0) "★ ${CatalogUtils.formatCount(res.repoHealth.stars)}" else "Stars: unknown",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                    res.checks.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = if (item.passed) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                contentDescription = null,
                                tint = if (item.passed) colors.accentTeal else colors.error,
                                modifier = Modifier.padding(top = 1.dp).size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(item.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("App name *") },
            placeholder = { Text("e.g. Organic Maps") },
            leadingIcon = { Icon(Icons.Default.Apps, null) },
            isError = attempted && !isNameValid,
            supportingText = if (attempted && !isNameValid) ({ Text("Enter at least 2 characters.") }) else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))
        Text("Category", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            submitCategories.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat) },
                    leadingIcon = { Icon(categoryIcon(cat), null, modifier = Modifier.size(16.dp)) },
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = packageName,
                onValueChange = { packageName = it },
                label = { Text("Package (optional)") },
                placeholder = { Text("com.example.app") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1.3f)
            )
            OutlinedTextField(
                value = license,
                onValueChange = { license = it },
                label = { Text("License") },
                placeholder = { Text("GPL-3.0") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(0.9f)
            )
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = desc,
            onValueChange = { desc = it },
            label = { Text("Short description") },
            placeholder = { Text("What does your app do and why do users love it?") },
            minLines = 3,
            maxLines = 5,
            supportingText = if (!isDescValid && desc.isNotBlank()) ({ Text("Add a bit more detail (10+ characters recommended).") }) else null,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                attempted = true
                if (!isFormValid) return@Button
                val title = CatalogUtils.encodeQueryParam("[App submission] ${name.trim()}")
                val body = CatalogUtils.encodeQueryParam(buildIssueBody())
                val opened = CatalogRepository.openUrl(
                    context,
                    "https://github.com/Kamal-628/OpenFree-Store/issues/new?title=$title&body=$body"
                )
                if (!opened) {
                    Toast.makeText(context, "Could not open browser. Draft copied instead.", Toast.LENGTH_SHORT).show()
                    CatalogRepository.copyToClipboard(context, "App submission", buildIssueBody())
                }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(Icons.Default.Publish, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Submit via GitHub issue", fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    CatalogRepository.copyToClipboard(context, "catalog.json entry", buildCatalogSnippet())
                    Toast.makeText(context, "catalog.json snippet copied", Toast.LENGTH_SHORT).show()
                },
                enabled = isRepoValid,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Default.DataObject, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy JSON")
            }
            OutlinedButton(
                onClick = {
                    CatalogRepository.copyToClipboard(context, "App submission draft", buildIssueBody())
                    Toast.makeText(context, "Submission draft copied", Toast.LENGTH_SHORT).show()
                },
                enabled = name.isNotBlank() || repo.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy draft")
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { CatalogRepository.openUrl(context, "https://github.com/Kamal-628/OpenFree-Store/issues") }
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Browse submissions")
            }
            TextButton(
                onClick = {
                    name = ""; repo = ""; packageName = ""; license = ""; category = "Tools"; desc = ""
                    attempted = false; verifyResult = null; verifyError = null
                }
            ) {
                Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset form")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RequirementRow(text: String) {
    val colors = LocalOpenFreeColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.CheckCircle, null, tint = colors.accentTeal, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = colors.trustSubtitle)
    }
}

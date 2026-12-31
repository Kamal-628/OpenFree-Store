package com.openfree.store.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import com.openfree.store.ui.components.categoryIcon
import com.openfree.store.ui.theme.LocalOpenFreeColors

private val submitCategories = listOf(
    "Tools", "Media", "Security", "Communication", "Productivity", "Travel", "Photos", "Social"
)

@Composable
fun SubmitScreen() {
    val context = LocalContext.current
    val colors = LocalOpenFreeColors.current

    var name by remember { mutableStateOf("") }
    var repo by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }
    var license by remember { mutableStateOf("GPL-3.0") }
    var category by remember { mutableStateOf("Tools") }
    var desc by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }

    val repoTrimmed = repo.trim().removePrefix("https://github.com/").removePrefix("http://github.com/").trimEnd('/')
    val isRepoValid = CatalogUtils.validateRepoSlug(repoTrimmed)
    val isNameValid = name.trim().length >= 2
    val isDescValid = desc.trim().length >= 10
    val isFormValid = isNameValid && isRepoValid

    fun buildIssueBody(): String = buildString {
        append("**App name:** ${name.trim()}\n")
        append("**GitHub repo:** $repoTrimmed\n")
        append("**Category:** $category\n")
        if (packageName.isNotBlank()) append("**Package name:** ${packageName.trim()}\n")
        if (license.isNotBlank()) append("**License:** ${license.trim()}\n")
        append("\n**Description:**\n${desc.trim().ifBlank { "(Add short description)" }}")
    }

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
            text = "Built a free, open-source Android app with APKs on GitHub releases? Submit it via a pre-filled GitHub issue — no account with us, no fees.",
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
                RequirementRow("Open-source license reported in the repo")
                RequirementRow("Signed .apk attached to the latest GitHub release")
            }
        }

        Spacer(Modifier.height(18.dp))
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

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = repo,
            onValueChange = { repo = it },
            label = { Text("GitHub repo (owner/name) *") },
            placeholder = { Text("e.g. organicmaps/organicmaps") },
            leadingIcon = { Icon(Icons.Default.Code, null) },
            isError = (repo.isNotBlank() || attempted) && !isRepoValid,
            supportingText = {
                Text(
                    if ((repo.isNotBlank() || attempted) && !isRepoValid)
                        "Use owner/repo format (you can also paste a github.com URL)."
                    else "Normalized to: ${if (isRepoValid) repoTrimmed else "owner/name"}"
                )
            },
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
                placeholder = { Text("MIT") },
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
            OutlinedButton(
                onClick = {
                    name = ""; repo = ""; packageName = ""; license = "GPL-3.0"; category = "Tools"; desc = ""; attempted = false
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset form")
            }
        }

        Spacer(Modifier.height(12.dp))
        TextButton(
            onClick = { CatalogRepository.openUrl(context, "https://github.com/Kamal-628/OpenFree-Store/issues") },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("View existing submissions on GitHub")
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

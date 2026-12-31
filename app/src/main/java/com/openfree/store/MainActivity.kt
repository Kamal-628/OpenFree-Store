package com.openfree.store

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder

private val Bg = Color(0xFF0B0B14)
private val CardBg = Color(0xFF171724)
private val Accent = Color(0xFF8B5CFF)
private val Accent2 = Color(0xFF00C2A8)
private val Muted = Color(0xFF9A9AB0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = CardBg)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) { OpenFreeApp() }
            }
        }
    }
}

enum class Tab(val label: String) { Home("Home"), Categories("Categories"), Search("Search"), Updates("Updates"), Submit("Submit") }

fun appColor(app: StoreApp): Color =
    try { Color(android.graphics.Color.parseColor(app.color)) } catch (e: Exception) { Accent }

@Composable
fun OpenFreeApp() {
    val context = LocalContext.current
    val apps = remember { loadCatalog(context) }
    var tab by remember { mutableStateOf(Tab.Home) }
    var selected by remember { mutableStateOf<StoreApp?>(null) }
    var category by remember { mutableStateOf("All") }
    Scaffold(bottomBar = {
        if (selected == null) NavigationBar(containerColor = Color(0xFF12121E)) {
            val icons = listOf(Icons.Default.Home, Icons.Default.GridView, Icons.Default.Search, Icons.Default.SystemUpdate, Icons.Default.AddCircle)
            Tab.entries.forEachIndexed { i, t ->
                NavigationBarItem(selected = tab == t, onClick = { tab = t },
                    icon = { Icon(icons[i], contentDescription = t.label) }, label = { Text(t.label) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val sel = selected
            if (sel != null) DetailScreen(sel) { selected = null }
            else when (tab) {
                Tab.Home -> HomeScreen(apps, category, { category = it }, { selected = it })
                Tab.Categories -> CategoriesScreen(apps) { selected = it }
                Tab.Search -> SearchScreen(apps) { selected = it }
                Tab.Updates -> UpdatesScreen(apps) { selected = it }
                Tab.Submit -> SubmitScreen()
            }
        }
    }
}

@Composable
fun AppIcon(app: StoreApp, size: Int = 56) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(16.dp))
        .background(Brush.linearGradient(listOf(appColor(app), Accent2))),
        contentAlignment = Alignment.Center) {
        Text(app.name.take(1), color = Color.White, fontSize = (size / 2).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AppRow(app: StoreApp, onClick: () -> Unit) {
    val context = LocalContext.current
    val installed = remember(app.packageName) { installedVersion(context, app.packageName) }
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.Verified, null, tint = Accent2, modifier = Modifier.size(16.dp))
                }
                Text("${app.category} - ${app.license}", color = Muted, fontSize = 13.sp)
                Text(app.description, color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onClick, shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (installed != null) Accent2 else Accent)) {
                Text(if (installed != null) "Open" else "Get")
            }
        }
    }
}

@Composable
fun TrustBadge() {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E2A24)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Shield, null, tint = Accent2, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("No spyware. No malware.", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                Text("Trusted open source apps only. Every app source repo is verified, licensed and linked before it is listed.",
                    color = Color(0xFFBFE8DD), fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 18.dp, 16.dp, 8.dp))
}

@Composable
fun HomeScreen(apps: List<StoreApp>, category: String, onCategory: (String) -> Unit, onApp: (StoreApp) -> Unit) {
    val categories = listOf("All") + apps.map { it.category }.distinct()
    val shown = if (category == "All") apps else apps.filter { it.category == category }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3B1D8F), Color(0xFF0E7C86))))
                .padding(24.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storefront, null, tint = Color.White, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("OpenFree Store", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("The best open-source Android apps, straight from GitHub releases. Free forever. No ads, no tracking.",
                        color = Color(0xFFE6E6FF), fontSize = 15.sp)
                    Spacer(Modifier.height(14.dp))
                    Row {
                        AssistChip(onClick = {}, label = { Text("${apps.size} curated apps") },
                            leadingIcon = { Icon(Icons.Default.Apps, null, Modifier.size(16.dp)) })
                        Spacer(Modifier.width(8.dp))
                        AssistChip(onClick = {}, label = { Text("100% open source") },
                            leadingIcon = { Icon(Icons.Default.LockOpen, null, Modifier.size(16.dp)) })
                    }
                }
            }
        }
        item { TrustBadge() }
        item { SectionTitle("Featured") }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(apps.filter { it.featured }) { app ->
                    Card(onClick = { onApp(app) }, colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(24.dp), modifier = Modifier.width(170.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            AppIcon(app, 64)
                            Spacer(Modifier.height(12.dp))
                            Text(app.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.category, color = Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Star, null, tint = Color(0xFFFFC107), modifier = Modifier.size(16.dp))
                                Text(" Editor's choice", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        item { SectionTitle("Browse by category") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { c ->
                    FilterChip(selected = category == c, onClick = { onCategory(c) }, label = { Text(c) })
                }
            }
        }
        item { SectionTitle(if (category == "All") "Best open-source apps" else category) }
        items(shown) { AppRow(it) { onApp(it) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun CategoriesScreen(apps: List<StoreApp>, onApp: (StoreApp) -> Unit) {
    var category by remember { mutableStateOf(apps.firstOrNull()?.category ?: "Tools") }
    val categories = apps.map { it.category }.distinct()
    Column(Modifier.fillMaxSize()) {
        SectionTitle("Categories")
        LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.height(300.dp)) {
            items(categories) { c ->
                val count = apps.count { it.category == c }
                Card(onClick = { category = c }, shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = if (category == c) Accent else CardBg)) {
                    Column(Modifier.padding(18.dp)) {
                        Icon(Icons.Default.Category, null, tint = Color.White)
                        Spacer(Modifier.height(8.dp))
                        Text(c, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("$count apps", color = Color(0xFFCCCCE0), fontSize = 13.sp)
                    }
                }
            }
        }
        SectionTitle(category)
        LazyColumn { items(apps.filter { it.category == category }) { AppRow(it) { onApp(it) } } }
    }
}

@Composable
fun SearchScreen(apps: List<StoreApp>, onApp: (StoreApp) -> Unit) {
    var query by remember { mutableStateOf("") }
    val results = apps.filter {
        query.isBlank() || it.name.contains(query, true) || it.category.contains(query, true) ||
            it.description.contains(query, true) || it.repo.contains(query, true)
    }
    Column(Modifier.fillMaxSize()) {
        SectionTitle("Search")
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("Search apps, categories, GitHub repos...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        if (results.isEmpty()) Text("No apps match your search. Try another search.", color = Muted,
            modifier = Modifier.padding(16.dp))
        LazyColumn { items(results) { AppRow(it) { onApp(it) } } }
    }
}

@Composable
fun UpdatesScreen(apps: List<StoreApp>, onApp: (StoreApp) -> Unit) {
    val context = LocalContext.current
    val installed = remember { apps.filter { installedVersion(context, it.packageName) != null } }
    var results by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var checking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        SectionTitle("Updates")
        Text("OpenFree Store checks the latest GitHub release of every installed catalog app, including itself.",
            color = Muted, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(12.dp))
        Button(onClick = {
            checking = true; results = emptyMap()
            if (installed.isEmpty()) checking = false
            installed.forEach { app ->
                checkUpdate(context, app) { msg ->
                    results = results + (app.packageName to msg)
                    if (results.size >= installed.size) checking = false
                }
            }
        }, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp))
            Text(if (checking) "Checking GitHub releases..." else "Check for updates")
        }
        if (checking) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        Spacer(Modifier.height(8.dp))
        if (installed.isEmpty()) Text("No catalog apps are installed yet. Install one from Home.",
            color = Muted, modifier = Modifier.padding(16.dp))
        LazyColumn {
            items(installed) { app ->
                Column {
                    AppRow(app) { onApp(app) }
                    results[app.packageName]?.let {
                        Text(it, color = if (it.startsWith("Update")) Accent2 else Muted,
                            fontSize = 13.sp, modifier = Modifier.padding(24.dp, 0.dp, 16.dp, 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun SubmitScreen() {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var repo by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Tools") }
    var desc by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Submit your app", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Built an open-source Android app with APKs on GitHub releases? Submit it to the OpenFree catalog. This opens a pre-filled GitHub issue - no account with us, no fees.", color = Muted)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(name, { name = it }, label = { Text("App name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(repo, { repo = it }, label = { Text("GitHub repo (owner/name)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(desc, { desc = it }, label = { Text("Short description") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(18.dp))
        Button(onClick = {
            val title = URLEncoder.encode("[App submission] $name", "UTF-8")
            val body = URLEncoder.encode("App: $name\nRepo: $repo\nCategory: $category\n\n$desc", "UTF-8")
            openUrl(context, "https://github.com/Kamal-628/OpenFree-Store/issues/new?title=$title&body=$body")
        }, enabled = name.isNotBlank() && repo.contains("/"),
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Default.Publish, null); Spacer(Modifier.width(8.dp)); Text("Submit via GitHub issue")
        }
        Spacer(Modifier.height(12.dp))
        Text("Requirement: a public GitHub repo with an .apk attached to its latest release. Sources are verified before listing.", color = Muted, fontSize = 13.sp)
    }
}

@Composable
fun DetailScreen(app: StoreApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val installed = remember(app.packageName) { installedVersion(context, app.packageName) }
    var status by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(appColor(app), Color(0xFF12121E))))
            .padding(16.dp)) {
            Column {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 84)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(app.name, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                        Text("${app.category} - ${app.license}", color = Color(0xFFDDDDFF))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Code, null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Text(" ${app.repo}", color = Color.White, fontSize = 13.sp)
                        }
                        Text(deviceLabel(), color = Color(0xFFBFE8DD), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Recommended version is selected for you automatically.", color = Color.White, fontSize = 12.sp)
                        if (installed != null) Text("Installed: $installed", color = Accent2, fontSize = 13.sp)
                    }
                }
            }
        }
        Column(Modifier.padding(16.dp)) {
            if (installed != null) {
                Button(onClick = {
                    context.packageManager.getLaunchIntentForPackage(app.packageName)?.let { context.startActivity(it) }
                }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent2)) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Open app")
                }
                Spacer(Modifier.height(10.dp))
            }
            Button(onClick = { downloadAndInstall(context, app) { status = it } },
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp))
                Text(if (installed != null) "Download Recommended update" else "Download Recommended version")
            }
            if (status.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(status, color = Accent2, fontSize = 14.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { checkUpdate(context, app) { status = it } },
                    modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.SystemUpdate, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Check update")
                }
                OutlinedButton(onClick = { openUrl(context, "https://github.com/${app.repo}") },
                    modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("GitHub")
                }
            }
            SectionTitle("About this app")
            Text(app.description, color = Color(0xFFD8D8E8), fontSize = 16.sp, lineHeight = 23.sp)
            Spacer(Modifier.height(14.dp))
            Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    InfoRow(Icons.Default.Shield, "Trust", "No spyware, no malware - verified open source")
                    InfoRow(Icons.Default.Security, "License", app.license)
                    InfoRow(Icons.Default.Code, "Source", "github.com/${app.repo}")
                    InfoRow(Icons.Default.Android, "Package", app.packageName)
                    InfoRow(Icons.Default.PhoneAndroid, "Your device", deviceLabel())
                    InfoRow(Icons.Default.Download, "Install source", "Recommended APK from latest GitHub release")
                }
            }
            Spacer(Modifier.height(14.dp))
            TrustBadge()
            SectionTitle("Why OpenFree?")
            Text("Every app here is open source, free, and installed directly from its developer's GitHub release - no middleman, no ads, no tracking.",
                color = Muted, lineHeight = 22.sp)
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun InfoRow(icon: ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, color = Muted, fontSize = 12.sp)
            Text(value, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

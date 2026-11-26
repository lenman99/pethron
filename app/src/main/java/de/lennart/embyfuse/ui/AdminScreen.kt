package de.lennart.embyfuse.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lennart.embyfuse.AppContainer
import de.lennart.embyfuse.container
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import coil.compose.AsyncImage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun JsonObject.s(key: String): String =
    this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()

private fun JsonObject.b(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private val adminTabs = listOf("Übersicht", "Aufgaben", "Benutzer", "Bibliotheken", "Aktivität")

@Composable
fun AdminScreen(onBack: () -> Unit) {
    val c = LocalContext.current.container
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
            ScreenTitle("Administration", Modifier.weight(1f))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(adminTabs.size) { i -> FilterChip(tab == i, { tab = i }, { Text(adminTabs[i]) }) }
        }
        when (tab) {
            0 -> OverviewTab(c)
            1 -> TasksTab(c)
            2 -> UsersTab(c)
            3 -> LibrariesTab(c)
            else -> ActivityTab(c)
        }
    }
}

@Composable
private fun Row2(title: String, sub: String?, trailing: @Composable (() -> Unit)? = null) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                if (!sub.isNullOrBlank()) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing?.invoke()
        }
    }
}

@Composable
private fun OverviewTab(c: AppContainer) {
    val context = LocalContext.current
    var retry by remember { mutableIntStateOf(0) }
    var confirmRestart by remember { mutableStateOf(false) }
    // Refreshes every few seconds and keeps the last data on screen if a refresh fails.
    val state by produceState<Load<Pair<JsonObject, List<JsonObject>>>>(Load.Loading, retry) {
        while (true) {
            value = try {
                Load.Ok(Pair(c.api.systemInfo(), c.api.activeSessions()))
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (value is Load.Ok) value else Load.Err(e)
            }
            delay(5000)
        }
    }
    LoadView(state, onRetry = { retry++ }) { (info, allSessions) ->
        val watching = allSessions.filter { it.obj("NowPlayingItem") != null }
        val idle = allSessions.filter { it.obj("NowPlayingItem") == null }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row2(
                    info.s("ServerName").ifEmpty { "Emby Server" },
                    listOfNotNull(
                        "Version ${info.s("Version")}", info.s("OperatingSystemDisplayName").takeIf { it.isNotEmpty() },
                        info.s("LocalAddress").takeIf { it.isNotEmpty() },
                        "Update verfügbar".takeIf { info.b("HasUpdateAvailable") },
                        "Neustart ausstehend".takeIf { info.b("HasPendingRestart") },
                    ).joinToString("\n"),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        c.scope.launch {
                            runCatching { c.api.scanLibrary() }
                                .onSuccess { Toast.makeText(context, "Bibliotheks-Scan gestartet", Toast.LENGTH_SHORT).show() }
                                .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                        }
                    }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Bibliothek scannen") }
                    OutlinedButton(onClick = { confirmRestart = true }) { Text("Server neu starten") }
                }
            }
            item { Text("Schaut gerade (${watching.size})", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
            if (watching.isEmpty()) item { Text("Gerade schaut niemand etwas", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(watching, key = { it.s("Id") }) { NowPlayingCard(it, c) }
            if (idle.isNotEmpty()) item { Text("Weitere verbundene Geräte", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
            items(idle, key = { it.s("Id") }) { se ->
                Row2(
                    listOf(se.s("UserName"), se.s("DeviceName")).filter { it.isNotEmpty() }.joinToString(" · "),
                    listOf(se.s("Client"), se.s("RemoteEndPoint").substringBeforeLast(':')).filter { it.isNotEmpty() }.joinToString(" · "),
                )
            }
        }
    }
    if (confirmRestart) AlertDialog(
        onDismissRequest = { confirmRestart = false },
        title = { Text("Server neu starten?") },
        text = { Text("Alle laufenden Wiedergaben werden unterbrochen.") },
        confirmButton = {
            TextButton(onClick = {
                confirmRestart = false
                c.scope.launch {
                    runCatching { c.api.restartServer() }
                        .onSuccess { Toast.makeText(context, "Neustart ausgelöst", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                }
            }) { Text("Neu starten") }
        },
        dismissButton = { TextButton(onClick = { confirmRestart = false }) { Text("Abbrechen") } },
    )
}

@Composable
private fun TasksTab(c: AppContainer) {
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(retry) { c.api.scheduledTasks() }
    val context = LocalContext.current
    LoadView(state, onRetry = { retry++ }) { tasks ->
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tasks, key = { it.s("Id") }) { t ->
                val running = t.s("State") == "Running"
                val pct = (t["CurrentProgressPercentage"] as? JsonPrimitive)?.doubleOrNull
                Column {
                    Row2(
                        t.s("Name"),
                        listOf(t.s("Category"), t.obj("LastExecutionResult")?.s("Status").orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "),
                    ) {
                        TextButton(onClick = {
                            c.scope.launch {
                                runCatching { if (running) c.api.stopTask(t.s("Id")) else c.api.startTask(t.s("Id")) }
                                    .onSuccess { retry++ }
                                    .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                            }
                        }) { Text(if (running) "Stoppen" else "Starten") }
                    }
                    if (running && pct != null) LinearProgressIndicator(
                        progress = { (pct / 100).toFloat().coerceIn(0f, 1f) }, color = Accent,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UsersTab(c: AppContainer) {
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(retry) { c.api.users() }
    val context = LocalContext.current
    LoadView(state, onRetry = { retry++ }) { users ->
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(users, key = { it.s("Id") }) { u ->
                val policy = u.obj("Policy")
                val admin = policy?.b("IsAdministrator") == true
                val disabled = policy?.b("IsDisabled") == true
                val self = u.s("Id") == c.session.userId
                Row2(
                    u.s("Name") + if (admin) "  (Admin)" else "",
                    listOf(
                        u.s("LastActivityDate").takeIf { it.isNotEmpty() }?.let { "Zuletzt aktiv: ${it.take(16).replace('T', ' ')}" },
                        "Deaktiviert".takeIf { disabled },
                    ).filterNotNull().joinToString("\n"),
                ) {
                    if (!self) Switch(!disabled, { enabled ->
                        c.scope.launch {
                            runCatching { c.api.setUserDisabled(u.s("Id"), !enabled) }
                                .onSuccess { retry++ }
                                .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun LibrariesTab(c: AppContainer) {
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(retry) { c.api.virtualFolders() }
    val context = LocalContext.current
    LoadView(state, onRetry = { retry++ }) { libs ->
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Button(onClick = {
                    c.scope.launch {
                        runCatching { c.api.scanLibrary() }
                            .onSuccess { Toast.makeText(context, "Bibliotheks-Scan gestartet", Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                    }
                }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Alle Bibliotheken scannen") }
            }
            items(libs.size) { i ->
                val l = libs[i]
                val paths = (l["Locations"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
                Row2(l.s("Name"), (listOf(l.s("CollectionType")) + paths).filter { it.isNotEmpty() }.joinToString("\n"))
            }
        }
    }
}

@Composable
private fun ActivityTab(c: AppContainer) {
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(retry) { c.api.activityLog(60) }
    LoadView(state, onRetry = { retry++ }) { entries ->
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries.size) { i ->
                val e = entries[i]
                Row2(e.s("Name"), listOf(e.s("Date").take(16).replace('T', ' '), e.s("ShortOverview")).filter { it.isNotEmpty() }.joinToString("\n"))
            }
        }
    }
}

private fun fmt(ticks: Long): String {
    val sec = ticks / 10_000_000
    return if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
}

@Composable
private fun NowPlayingCard(se: JsonObject, c: AppContainer) {
    val np = se.obj("NowPlayingItem")!!
    val ps = se.obj("PlayState")
    val pos = (ps?.get("PositionTicks") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
    val total = (np["RunTimeTicks"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
    val paused = ps?.b("IsPaused") == true
    val transcoding = se.obj("TranscodingInfo") != null || ps?.s("PlayMethod") == "Transcode"
    val method = when {
        transcoding -> "Transcodierung"
        ps?.s("PlayMethod") == "DirectStream" -> "Direct Stream"
        else -> "Direct Play"
    }
    val series = np.s("SeriesName")
    val title = if (series.isNotEmpty()) {
        val s = (np["ParentIndexNumber"] as? JsonPrimitive)?.contentOrNull
        val e = (np["IndexNumber"] as? JsonPrimitive)?.contentOrNull
        "$series" + if (s != null && e != null) " · S${s}E$e" else ""
    } else np.s("Name")
    val subtitle = if (series.isNotEmpty()) np.s("Name") else np.s("ProductionYear")
    val tag = np.obj("ImageTags")?.s("Primary").orEmpty()
    val poster = when {
        tag.isNotEmpty() -> c.api.imageUrl(np.s("Id"), "Primary", tag, 240)
        np.s("SeriesId").isNotEmpty() && np.s("SeriesPrimaryImageTag").isNotEmpty() ->
            c.api.imageUrl(np.s("SeriesId"), "Primary", np.s("SeriesPrimaryImageTag"), 240)
        else -> null
    }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp)) {
            Box(Modifier.width(64.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                AsyncImage(poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(se.s("UserName"), fontWeight = FontWeight.Bold, color = Accent)
                Text(title, fontWeight = FontWeight.Medium, maxLines = 2)
                if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { (pos.toFloat() / total).coerceIn(0f, 1f) }, color = Accent,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Text("${if (paused) "⏸" else "▶"} ${fmt(pos)} / ${fmt(total)}", fontSize = 12.sp)
                }
                Text(
                    listOf(method, se.s("DeviceName"), se.s("Client"), se.s("RemoteEndPoint").substringBeforeLast(':'))
                        .filter { it.isNotEmpty() }.joinToString(" · "),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

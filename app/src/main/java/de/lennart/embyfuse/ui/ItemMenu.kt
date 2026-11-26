package de.lennart.embyfuse.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import de.lennart.embyfuse.AppContainer
import de.lennart.embyfuse.container
import de.lennart.embyfuse.data.BaseItem
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Navigation callbacks that the context menu needs; provided by [AppNav]. */
class ItemActions(val play: (id: String, fromStart: Boolean) -> Unit, val open: (BaseItem) -> Unit, val person: (id: String, name: String) -> Unit = { _, _ -> })

val LocalItemActions = staticCompositionLocalOf<ItemActions?> { null }

private enum class Dlg { None, Playlist, Collection, Edit, Identify, Refresh, Delete }

private val menuTypes = setOf("Movie", "Episode", "Series", "Season", "BoxSet")

/** Emby-style context menu for an item (long press); admin entries only show for administrators. */
@Composable
fun ItemMenu(item: BaseItem, expanded: Boolean, onDismiss: () -> Unit, inResume: Boolean = false, onChanged: () -> Unit = {}) {
    if (item.type !in menuTypes) return
    val context = LocalContext.current
    val c = context.container
    val actions = LocalItemActions.current
    val admin by c.isAdmin.collectAsState()
    var dlg by remember { mutableStateOf(Dlg.None) }
    val played = item.userData?.played == true
    val favorite = item.userData?.isFavorite == true

    // Runs on the app scope so the action survives the card leaving composition after a refresh.
    fun act(done: String? = null, block: suspend () -> Unit) {
        c.scope.launch {
            runCatching { block() }
                .onSuccess { if (done != null) Toast.makeText(context, done, Toast.LENGTH_SHORT).show(); onChanged(); c.refresh.value++ }
                .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    DropdownMenu(expanded, onDismiss) {
        @Composable
        fun entry(label: String, onClick: () -> Unit) =
            DropdownMenuItem(text = { Text(label) }, onClick = { onDismiss(); onClick() })

        if (item.isPlayable && actions != null) {
            entry(if (item.progress > 0f) "Fortsetzen" else "Abspielen") { actions.play(item.id, false) }
            if (item.progress > 0f) entry("Von Anfang abspielen") { actions.play(item.id, true) }
        }
        if (actions != null) {
            entry("Details öffnen") { actions.open(item) }
            if (item.type == "Episode" && item.seriesId != null) entry("Zur Serie") {
                actions.open(BaseItem(id = item.seriesId, type = "Series", name = item.seriesName.orEmpty()))
            }
        }
        entry(if (played) "Als ungesehen markieren" else "Als gesehen markieren") {
            act(if (played) "Als ungesehen markiert" else "Als gesehen markiert") { c.api.setPlayed(item.id, !played) }
        }
        entry(if (favorite) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen") {
            act { c.api.setFavorite(item.id, !favorite) }
        }
        if (item.isPlayable && (inResume || item.progress > 0f)) entry("Aus „Weiterschauen“ entfernen") {
            act("Aus „Weiterschauen“ entfernt") { c.api.removeFromResume(item.id, played) }
        }
        if (item.type != "Season") {
            entry("Zu Playlist hinzufügen") { dlg = Dlg.Playlist }
            if (item.type != "BoxSet") entry("Zu Sammlung hinzufügen") { dlg = Dlg.Collection }
        }
        if (admin) {
            HorizontalDivider()
            entry("Metadaten bearbeiten") { dlg = Dlg.Edit }
            if (item.type in setOf("Movie", "Series", "BoxSet")) entry("Identifizieren") { dlg = Dlg.Identify }
            entry("Metadaten aktualisieren") { dlg = Dlg.Refresh }
            entry("Löschen") { dlg = Dlg.Delete }
        }
    }

    val close = { dlg = Dlg.None }
    when (dlg) {
        Dlg.None -> {}
        Dlg.Playlist -> AddToListDialog(item, playlist = true, c, close) { onChanged(); c.refresh.value++ }
        Dlg.Collection -> AddToListDialog(item, playlist = false, c, close) { onChanged(); c.refresh.value++ }
        Dlg.Edit -> EditDialog(item, c, close) { onChanged(); c.refresh.value++ }
        Dlg.Identify -> IdentifyDialog(item, c, close) { onChanged(); c.refresh.value++ }
        Dlg.Refresh -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Metadaten aktualisieren") },
            text = { Text("„${item.name}“ vom Server neu einlesen.") },
            confirmButton = {
                Column {
                    TextButton(onClick = { close(); act("Aktualisierung gestartet") { c.api.refreshItem(item.id, false) } }) {
                        Text("Nach neuen Informationen suchen")
                    }
                    TextButton(onClick = { close(); act("Aktualisierung gestartet") { c.api.refreshItem(item.id, true) } }) {
                        Text("Alle Metadaten & Bilder ersetzen")
                    }
                }
            },
            dismissButton = { TextButton(onClick = close) { Text("Abbrechen") } },
        )
        Dlg.Delete -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Löschen?") },
            text = { Text("„${item.name}“ wird vom Server samt Mediendatei gelöscht. Das kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                TextButton(onClick = { close(); act("Gelöscht") { c.api.deleteItem(item.id) } }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun AddToListDialog(
    item: BaseItem, playlist: Boolean, c: AppContainer, onClose: () -> Unit, onDone: () -> Unit,
) {
    val context = LocalContext.current
    val lists by rememberLoad(playlist) { if (playlist) c.api.playlists() else c.api.collections() }
    var newName by remember { mutableStateOf("") }
    val noun = if (playlist) "Playlist" else "Sammlung"

    fun run(block: suspend () -> Unit) {
        onClose()
        c.scope.launch {
            runCatching { block() }
                .onSuccess { Toast.makeText(context, "Zu $noun hinzugefügt", Toast.LENGTH_SHORT).show(); onDone() }
                .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Zu $noun hinzufügen") },
        text = {
            Column {
                when (val l = lists) {
                    Load.Loading -> CircularProgressIndicator(Modifier.padding(8.dp), color = Accent)
                    is Load.Err -> Text("Fehler: ${l.error.message}")
                    is Load.Ok -> LazyColumn(Modifier.heightIn(max = 220.dp)) {
                        items(l.value, key = { it.id }) { t ->
                            Text(
                                t.name, Modifier.fillMaxWidth().tvFocus().clickable {
                                    run { if (playlist) c.api.addToPlaylist(t.id, item.id) else c.api.addToCollection(t.id, item.id) }
                                }.padding(vertical = 12.dp, horizontal = 4.dp),
                            )
                        }
                    }
                }
                OutlinedTextField(
                    newName, { newName = it }, label = { Text("Neue $noun") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank(),
                onClick = { run { if (playlist) c.api.createPlaylist(newName.trim(), item.id) else c.api.createCollection(newName.trim(), item.id) } },
            ) { Text("Erstellen") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Abbrechen") } },
    )
}

private fun JsonObject.text(key: String) = this[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.list(key: String) =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

private fun csv(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
private fun names(l: List<String>) = JsonArray(l.map { JsonObject(mapOf("Name" to JsonPrimitive(it))) })

@Composable
private fun EditDialog(item: BaseItem, c: AppContainer, onClose: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val loaded by rememberLoad(item.id) { c.api.rawItem(item.id) }
    when (val l = loaded) {
        Load.Loading -> AlertDialog(
            onDismissRequest = onClose, confirmButton = {}, text = { CircularProgressIndicator(color = Accent) },
        )
        is Load.Err -> AlertDialog(
            onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
            text = { Text("Fehler: ${l.error.message}") },
        )
        is Load.Ok -> {
            val raw = l.value
            var name by remember { mutableStateOf(raw.text("Name")) }
            var sort by remember { mutableStateOf(raw.text("ForcedSortName")) }
            var overview by remember { mutableStateOf(raw.text("Overview")) }
            var year by remember { mutableStateOf(raw.text("ProductionYear")) }
            var official by remember { mutableStateOf(raw.text("OfficialRating")) }
            var community by remember { mutableStateOf(raw.text("CommunityRating")) }
            var genres by remember { mutableStateOf(raw.list("Genres").joinToString(", ")) }
            var tags by remember { mutableStateOf(raw.list("Tags").joinToString(", ")) }
            var locked by remember { mutableStateOf((raw["LockData"] as? JsonPrimitive)?.booleanOrNull == true) }

            fun save() {
                val out = raw.toMutableMap()
                out["Name"] = JsonPrimitive(name.trim())
                out["ForcedSortName"] = JsonPrimitive(sort.trim())
                out["Overview"] = JsonPrimitive(overview)
                out["ProductionYear"] = year.trim().toIntOrNull()?.let { JsonPrimitive(it) } ?: JsonNull
                out["OfficialRating"] = official.trim().takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) } ?: JsonNull
                out["CommunityRating"] = community.trim().replace(',', '.').toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonNull
                val g = csv(genres); val t = csv(tags)
                out["Genres"] = JsonArray(g.map { JsonPrimitive(it) }); out["GenreItems"] = names(g)
                out["Tags"] = JsonArray(t.map { JsonPrimitive(it) }); out["TagItems"] = names(t)
                out["LockData"] = JsonPrimitive(locked)
                onClose()
                c.scope.launch {
                    runCatching { c.api.updateItem(item.id, JsonObject(out)) }
                        .onSuccess { Toast.makeText(context, "Gespeichert", Toast.LENGTH_SHORT).show(); onDone() }
                        .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                }
            }

            AlertDialog(
                onDismissRequest = onClose,
                title = { Text("Metadaten bearbeiten") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(name, { name = it }, label = { Text("Titel") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(sort, { sort = it }, label = { Text("Sortiertitel") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(overview, { overview = it }, label = { Text("Beschreibung") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            year, { year = it }, label = { Text("Jahr") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(official, { official = it }, label = { Text("Altersfreigabe (z. B. FSK 12)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            community, { community = it }, label = { Text("Bewertung (0–10)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(genres, { genres = it }, label = { Text("Genres (Komma-getrennt)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(tags, { tags = it }, label = { Text("Tags (Komma-getrennt)") }, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Metadaten sperren", Modifier.weight(1f), fontSize = 14.sp)
                            Switch(locked, { locked = it })
                        }
                    }
                },
                confirmButton = { TextButton(onClick = ::save) { Text("Speichern") } },
                dismissButton = { TextButton(onClick = onClose) { Text("Abbrechen") } },
            )
        }
    }
}

@Composable
private fun IdentifyDialog(item: BaseItem, c: AppContainer, onClose: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(item.name) }
    var year by remember { mutableStateOf(item.year?.toString().orEmpty()) }
    var results by remember { mutableStateOf<Load<List<JsonObject>>?>(null) }

    fun search() {
        results = Load.Loading
        c.scope.launch {
            results = try { Load.Ok(c.api.remoteSearch(item, name.trim(), year.trim().toIntOrNull())) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { Load.Err(e) }
        }
    }

    fun apply(r: JsonObject) {
        onClose()
        c.scope.launch {
            runCatching { c.api.applyRemoteResult(item.id, r) }
                .onSuccess { Toast.makeText(context, "Treffer übernommen", Toast.LENGTH_SHORT).show(); onDone() }
                .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Identifizieren") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Titel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    year, { year = it }, label = { Text("Jahr") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                when (val r = results) {
                    null -> {}
                    Load.Loading -> CircularProgressIndicator(Modifier.padding(12.dp), color = Accent)
                    is Load.Err -> Text("Fehler: ${r.error.message}", Modifier.padding(top = 8.dp))
                    is Load.Ok -> if (r.value.isEmpty()) Text("Keine Treffer", Modifier.padding(top = 8.dp)) else LazyColumn(Modifier.heightIn(max = 240.dp).padding(top = 8.dp)) {
                        items(r.value.size) { i ->
                            val t = r.value[i]
                            Column(Modifier.fillMaxWidth().tvFocus().clickable { apply(t) }.padding(vertical = 8.dp, horizontal = 4.dp)) {
                                Text(listOf(t.text("Name"), t.text("ProductionYear")).filter { it.isNotEmpty() }.joinToString(" (") + if (t.text("ProductionYear").isNotEmpty()) ")" else "")
                                val src = t.text("SearchProviderName")
                                if (src.isNotEmpty()) Text(src, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = ::search) { Text("Suchen") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Schließen") } },
    )
}

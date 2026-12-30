package de.pethron.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.pethron.AppContainer
import de.pethron.container
import de.pethron.data.SeerrItem
import de.pethron.data.SeerrRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

private val kinds = listOf(
    "trending" to "Angesagt", "movies" to "Filme", "tv" to "Serien", "upcoming" to "Demnächst", "requests" to "Meine Anfragen",
)

@Composable
fun SeerrScreen(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val c = context.container
    val scope = rememberCoroutineScope()

    // Titles that already exist in the library open directly; otherwise [fallback] runs.
    fun openLocal(type: String, tmdbId: Int, available: Boolean, fallback: () -> Unit) {
        if (!available) return fallback()
        scope.launch {
            val local = runCatching { c.api.findByTmdb(type, tmdbId) }.getOrNull()
            if (local != null) onOpen(local.id) else fallback()
        }
    }
    var kind by remember { mutableStateOf("trending") }
    var query by remember { mutableStateOf("") }
    var active by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<SeerrItem?>(null) }
    var menu by remember { mutableStateOf(false) }

    val ins = LocalTabInsets.current
    Column(Modifier.fillMaxSize().padding(top = ins.calculateTopPadding())) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Anfragen", Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menü") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Seerr im Browser öffnen") }, onClick = {
                        menu = false
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.seerr.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    })
                    DropdownMenuItem(text = { Text("Verbindung trennen") }, onClick = {
                        menu = false; c.seerr.disconnect(); c.seerrOn.value = false
                    })
                }
            }
        }
        OutlinedTextField(
            query, { query = it }, singleLine = true, label = { Text("Film oder Serie suchen") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { active = query.trim() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(kinds) { (k, label) ->
                FilterChip(kind == k && active.isEmpty(), { kind = k; active = ""; query = "" }, { Text(label) })
            }
        }

        if (active.isEmpty() && kind == "requests") RequestsList(c, retry, onOpenLocal = ::openLocal) { retry++ }
        else {
            val state by rememberLoad(kind, active, retry) {
                if (active.isNotEmpty()) c.seerr.search(active) else c.seerr.discover(kind)
            }
            LoadView(state, onRetry = { retry++ }) { list ->
                if (list.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text("Keine Ergebnisse", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 16.dp + ins.calculateBottomPadding()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(list, key = { it.type + it.id }) { SeerrCard(it) { openLocal(it.type, it.id, it.status >= 4) { selected = it } } }
                }
            }
        }
    }
    selected?.let { item ->
        DetailDialog(item, c, onClose = { selected = null }, onRequested = { retry++ })
    }
}

@Composable
private fun SeerrCard(item: SeerrItem, onClick: () -> Unit) {
    Column(Modifier.appear().tvFocus().clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(item.posterUrl, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            item.statusLabel?.let {
                Text(
                    it, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    color = if (item.status == 4) Color.Black else Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Color(item.statusColor))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Text(
            listOfNotNull(if (item.type == "tv") "Serie" else "Film", item.year).joinToString(" · "),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DetailDialog(item: SeerrItem, c: AppContainer, onClose: () -> Unit, onRequested: () -> Unit) {
    val context = LocalContext.current
    val state by rememberLoad(item.id) { c.seerr.details(item.type, item.id) }
    var chosen by remember { mutableStateOf(setOf<Int>()) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(item.title + (item.year?.let { " ($it)" } ?: "")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when (val st = state) {
                    Load.Loading -> CircularProgressIndicator(color = Accent)
                    is Load.Err -> Text("Fehler: ${st.error.message}")
                    is Load.Ok -> {
                        val d = st.value
                        d.item.statusLabel?.let { Text(it, color = Color(d.item.statusColor), fontWeight = FontWeight.Bold) }
                        if (d.requestedBy.isNotEmpty()) Text(
                            "Angefragt von " + d.requestedBy.joinToString(", "), fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        d.item.overview?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                        if (item.type == "tv" && d.seasons.isNotEmpty()) {
                            Text("Staffeln", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                            val open = d.seasons.filter { it.status <= 1 }
                            if (open.size > 1) TextButton(onClick = {
                                chosen = if (chosen.size == open.size) emptySet() else open.map { it.number }.toSet()
                            }) { Text(if (chosen.size == open.size) "Keine auswählen" else "Alle auswählen") }
                            d.seasons.forEach { s ->
                                val available = s.status > 1
                                FilterChip(
                                    s.number in chosen, {
                                        chosen = if (s.number in chosen) chosen - s.number else chosen + s.number
                                    },
                                    { Text(s.name + (if (s.episodes > 0) " · ${s.episodes} Ep." else "") + if (available) " ✓" else "") },
                                    enabled = !available, modifier = Modifier.padding(end = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val d = (state as? Load.Ok)?.value
            val tv = item.type == "tv"
            val can = d != null && !busy && if (tv) chosen.isNotEmpty() else d.item.status <= 1
            Button(
                enabled = can, colors = ButtonDefaults.buttonColors(containerColor = Accent),
                onClick = {
                    busy = true
                    c.scope.launch {
                        runCatching { c.seerr.request(item.type, item.id, if (tv) chosen.sorted() else null) }
                            .onSuccess {
                                Toast.makeText(context, "„${item.title}“ angefragt", Toast.LENGTH_SHORT).show()
                                onRequested(); onClose()
                            }
                            .onFailure {
                                busy = false
                                Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show()
                            }
                    }
                },
            ) { Text(if (tv) "Auswahl anfragen" else "Anfragen") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Schließen") } },
    )
}

@Composable
private fun RequestsList(c: AppContainer, retry: Int, onOpenLocal: (String, Int, Boolean, () -> Unit) -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val admin by c.isAdmin.collectAsState()
    val state by rememberLoad(retry) {
        coroutineScope {
            val reqs = c.seerr.myRequests()
            reqs.map { r ->
                async {
                    val item = runCatching { c.seerr.details(r.type, r.tmdbId).item }.getOrNull()
                    SeerrRequest(r.id, r.status, r.type, r.tmdbId, r.user, item, r.mediaStatus)
                }
            }.map { it.await() }
        }
    }
    LoadView(state, onRetry = onChanged) { list ->
        if (list.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
            Text("Noch keine Anfragen", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth().clickable { onOpenLocal(r.type, r.tmdbId, r.mediaStatus >= 4 && r.status != 3) {} }) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(56.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            AsyncImage(r.item?.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(r.item?.title ?: "TMDB ${r.tmdbId}", fontWeight = FontWeight.Medium, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    r.statusLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    color = if (r.mediaStatus == 4 && r.status != 3) Color.Black else Color.White,
                                    modifier = Modifier.clip(CircleShape).background(Color(r.statusColor)).padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                                Text(
                                    "  " + listOf(if (r.type == "tv") "Serie" else "Film", r.user).filter { it.isNotEmpty() }.joinToString(" · "),
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (admin && r.status == 1) Column {
                            fun decide(ok: Boolean) = c.scope.launch {
                                runCatching { c.seerr.decide(r.id, ok) }
                                    .onSuccess { onChanged() }
                                    .onFailure { Toast.makeText(context, "Fehler: ${it.message}", Toast.LENGTH_LONG).show() }
                            }
                            TextButton(onClick = { decide(true) }) { Text("Freigeben") }
                            TextButton(onClick = { decide(false) }) { Text("Ablehnen") }
                        }
                    }
                }
            }
        }
    }
}

/** Connect form (shown in settings) – every Emby user can link their own Seerr account. */
@Composable
fun SeerrConnect(c: AppContainer, onDone: () -> Unit) {
    val context = LocalContext.current
    var url by remember { mutableStateOf("") }
    var useKey by remember { mutableStateOf(false) }
    var user by remember { mutableStateOf(c.session.userName) }
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            url, { url = it }, singleLine = true, label = { Text("Seerr-Adresse (z. B. http://nas:5055)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!useKey, { useKey = false }, { Text("Emby-Login") })
            FilterChip(useKey, { useKey = true }, { Text("API-Key") })
        }
        if (!useKey) OutlinedTextField(user, { user = it }, singleLine = true, label = { Text("Emby-Benutzername") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            secret, { secret = it }, singleLine = true,
            label = { Text(if (useKey) "API-Key (Seerr → Einstellungen)" else "Emby-Passwort") },
            visualTransformation = if (useKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        Button(
            enabled = !busy && url.isNotBlank() && (useKey && secret.isNotBlank() || !useKey && user.isNotBlank()),
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            onClick = {
                busy = true; error = null
                c.scope.launch {
                    runCatching {
                        if (useKey) c.seerr.connectWithKey(url, secret) else c.seerr.connectWithLogin(url, user.trim(), secret)
                    }.onSuccess {
                        c.seerrOn.value = true
                        Toast.makeText(context, "Mit Seerr verbunden", Toast.LENGTH_SHORT).show()
                        onDone()
                    }.onFailure { error = it.message ?: "Verbindung fehlgeschlagen" }
                    busy = false
                }
            },
        ) { Text(if (busy) "Verbinde…" else "Verbinden") }
    }
}

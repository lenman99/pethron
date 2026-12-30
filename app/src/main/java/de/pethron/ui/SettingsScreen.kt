package de.pethron.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pethron.container

@Composable
fun SettingsScreen(onLogout: () -> Unit, onAdmin: () -> Unit, onDownloads: () -> Unit) {
    val context = LocalContext.current
    val ins = LocalTabInsets.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = ins.calculateTopPadding(), bottom = ins.calculateBottomPadding())) {
        ScreenTitle("Einstellungen")
        SectionTitle("Downloads")
        OutlinedButton(onClick = onDownloads, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Offline-Downloads öffnen") }
        val admin by LocalContext.current.container.isAdmin.collectAsState()
        if (admin) {
            SectionTitle("Administration")
            OutlinedButton(onClick = onAdmin, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Admin-Panel öffnen") }
        }
        SectionTitle("Bibliotheken")
        LibraryPrefs()
        SectionTitle("Akzentfarbe")
        Swatches(accentChoices, AppColors.accent) { AppColors.accent = it; AppColors.save(context) }
        SectionTitle("Hintergrund")
        Swatches(backgroundChoices, AppColors.background) { AppColors.background = it; AppColors.save(context) }
        SectionTitle("Bevorzugte Tonspur")
        LangChips("Automatisch", AppColors.audioLang) { AppColors.audioLang = it; AppColors.save(context) }
        SectionTitle("Bevorzugte Untertitel")
        LangChips("Aus", AppColors.subLang) { AppColors.subLang = it; AppColors.save(context) }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Untertitel nur, wenn die Tonspur eine andere Sprache hat", Modifier.weight(1f), fontSize = 14.sp)
            Switch(AppColors.subsOnlyIfDifferent, { AppColors.subsOnlyIfDifferent = it; AppColors.save(context) })
        }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Titelmusik auf Film-/Serienseiten", Modifier.weight(1f))
            Switch(AppColors.themeMusic, { AppColors.themeMusic = it; AppColors.save(context) })
        }
        UpdateSettings()
        SectionTitle("Seerr (Filme & Serien anfragen)")
        val seerrOn by context.container.seerrOn.collectAsState()
        if (seerrOn) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Verbunden mit ${context.container.seerr.url}", Modifier.weight(1f), fontSize = 13.sp)
            OutlinedButton(onClick = { context.container.seerr.disconnect(); context.container.seerrOn.value = false }) { Text("Trennen") }
        } else SeerrConnect(context.container, onDone = {})
        ExtrasSettings()
        SectionTitle("Android Auto")
        var aaLog by remember { mutableStateOf<String?>(null) }
        OutlinedButton(onClick = { aaLog = de.pethron.audio.AaLog.read(context).ifBlank { "Noch keine Anfragen von Android Auto." } }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Protokoll anzeigen") }
        aaLog?.let { text ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { aaLog = null },
                title = { Text("Android-Auto-Protokoll") },
                text = { Text(text, fontSize = 11.sp, modifier = Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { aaLog = null }) { Text("Schließen") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { de.pethron.audio.AaLog.clear(context); aaLog = null }) { Text("Leeren") } },
            )
        }
        Text(
            "Angemeldet als ${context.container.session.userName}",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            modifier = Modifier.padding(start = 16.dp, top = 24.dp),
        )
        OutlinedButton(onClick = onLogout, modifier = Modifier.padding(16.dp)) { Text("Abmelden") }
    }
}

@Composable
private fun Swatches(choices: List<NamedColor>, selected: Color, onPick: (Color) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(choices) { n ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(52.dp).tvFocus(CircleShape).clip(CircleShape).background(n.color)
                        .then(if (n.color == Color.Black) Modifier.background(Color(0xFF222222), CircleShape).padding(2.dp).background(n.color, CircleShape) else Modifier)
                        .clickable { onPick(n.color) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (n.color == selected) Icon(Icons.Default.Check, null, tint = Color.White)
                }
                Text(n.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun LangChips(noneLabel: String, selected: String, onPick: (String) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { FilterChip(selected.isEmpty(), { onPick("") }, { Text(noneLabel) }) }
        items(languages) { l -> FilterChip(selected == l.code, { onPick(l.code) }, { Text(l.name) }) }
    }
}

@Composable
private fun LibraryPrefs() {
    val c = LocalContext.current.container
    val state by rememberLoad(Unit) { c.api.views().filter { it.collectionType in setOf("movies", "tvshows", "homevideos", "boxsets", "musicvideos") } }
    val libs = (state as? Load.Ok)?.value ?: return
    var order by remember {
        mutableStateOf(libs.sortedBy { l -> c.session.libOrder.indexOf(l.id).let { if (it < 0) Int.MAX_VALUE else it } }.map { it.id })
    }
    var hidden by remember { mutableStateOf(c.session.libHidden) }
    fun save() { c.session.libOrder = order; c.session.libHidden = hidden; c.refresh.value++ }
    fun move(i: Int, d: Int) {
        val j = i + d
        if (j !in order.indices) return
        order = order.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
        save()
    }
    val byId = libs.associateBy { it.id }
    order.forEachIndexed { i, id ->
        val lib = byId[id] ?: return@forEachIndexed
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Switch(id !in hidden, { on -> hidden = if (on) hidden - id else hidden + id; save() })
            Text(lib.name, Modifier.weight(1f).padding(start = 12.dp))
            IconButton({ move(i, -1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Nach oben") }
            IconButton({ move(i, 1) }, enabled = i < order.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, "Nach unten") }
        }
    }
}

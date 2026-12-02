package de.pethron.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pethron.container
import de.pethron.data.UpdateState
import kotlinx.coroutines.launch

/** Checks for a new release on start; shows the prompt (or progress when auto-install is on). */
@Composable
fun UpdateDialog() {
    val u = LocalContext.current.container.updater
    val scope = rememberCoroutineScope()
    val state by u.state.collectAsState()
    var dismissed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { u.checkOnStart() }
    when (val s = state) {
        is UpdateState.Available -> if (dismissed != s.info.version) AlertDialog(
            onDismissRequest = { dismissed = s.info.version },
            title = { Text("Update ${s.info.version} verfügbar") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Installiert ist ${u.currentVersion}.", fontSize = 13.sp)
                    if (s.info.notes.isNotBlank()) Text(s.info.notes, Modifier.padding(top = 8.dp), fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton({ scope.launch { u.downloadAndInstall(s.info) } }) { Text("Jetzt installieren") } },
            dismissButton = { TextButton({ dismissed = s.info.version }) { Text("Später") } },
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {}, confirmButton = {},
            title = { Text("Update ${s.info.version} wird geladen") },
            text = { LinearProgressIndicator(progress = { s.progress }, Modifier.padding(top = 8.dp)) },
        )
        is UpdateState.Installing -> AlertDialog(
            onDismissRequest = {}, confirmButton = {},
            title = { Text("Update wird installiert …") },
            text = { Text("Falls das System nachfragt, bitte bestätigen.") },
        )
        is UpdateState.Failed -> if (dismissed != s.message) AlertDialog(
            onDismissRequest = { dismissed = s.message },
            confirmButton = { TextButton({ dismissed = s.message }) { Text("OK") } },
            title = { Text("Update") }, text = { Text(s.message) },
        )
        else -> {}
    }
}

@Composable
fun UpdateSettings() {
    val u = LocalContext.current.container.updater
    val scope = rememberCoroutineScope()
    val state by u.state.collectAsState()
    var auto by remember { mutableStateOf(u.autoInstall) }
    SectionTitle("App-Updates")
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Neue Versionen automatisch installieren", Modifier.weight(1f))
        Switch(auto, { auto = it; u.autoInstall = it })
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Version ${u.currentVersion} · " + when (val s = state) {
                is UpdateState.Checking -> "suche …"
                is UpdateState.UpToDate -> "aktuell"
                is UpdateState.Available -> "${s.info.version} verfügbar"
                is UpdateState.Failed -> s.message
                else -> ""
            },
            Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton({ scope.launch { u.check(manual = true); (u.state.value as? UpdateState.Available)?.let { if (auto) u.downloadAndInstall(it.info) } } }) {
            Text("Nach Updates suchen")
        }
    }
}

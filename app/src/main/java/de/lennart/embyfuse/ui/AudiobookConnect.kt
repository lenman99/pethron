package de.lennart.embyfuse.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lennart.embyfuse.container
import kotlinx.coroutines.launch

/** Settings block: connect Audiobookshelf (per user). */
@Composable
fun ExtrasSettings() {
    val context = LocalContext.current
    val c = context.container
    val absOn by c.absOn.collectAsState()
    var url by remember { mutableStateOf("") }
    var useToken by remember { mutableStateOf(false) }
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    SectionTitle("Audiobookshelf (Hörbücher)")
    if (absOn) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Verbunden mit ${c.abs.url}", Modifier.weight(1f), fontSize = 13.sp)
        OutlinedButton(onClick = { c.audio.stop(); c.abs.disconnect(); c.absOn.value = false }) { Text("Trennen") }
    } else Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            url, { url = it }, singleLine = true, label = { Text("Adresse (z. B. http://nas:13378)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!useToken, { useToken = false }, { Text("Benutzer & Passwort") })
            FilterChip(useToken, { useToken = true }, { Text("API-Token") })
        }
        if (!useToken) OutlinedTextField(user, { user = it }, singleLine = true, label = { Text("Benutzername") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            secret, { secret = it }, singleLine = true, label = { Text(if (useToken) "API-Token" else "Passwort") },
            visualTransformation = if (useToken) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        Button(
            enabled = !busy && url.isNotBlank() && (useToken && secret.isNotBlank() || !useToken && user.isNotBlank()),
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            onClick = {
                busy = true; error = null
                c.scope.launch {
                    runCatching {
                        if (useToken) c.abs.connectWithToken(url, secret) else c.abs.connectWithLogin(url, user.trim(), secret)
                    }.onSuccess {
                        c.absOn.value = true
                        Toast.makeText(context, "Mit Audiobookshelf verbunden", Toast.LENGTH_SHORT).show()
                    }.onFailure { error = it.message ?: "Verbindung fehlgeschlagen" }
                    busy = false
                }
            },
        ) { Text(if (busy) "Verbinde…" else "Verbinden") }
    }
}

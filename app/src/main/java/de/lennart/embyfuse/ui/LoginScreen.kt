package de.lennart.embyfuse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.lennart.embyfuse.container
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(onLoggedIn: () -> Unit) {
    val c = LocalContext.current.container
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(c.session.server) }
    var user by remember { mutableStateOf(c.session.userName) }
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (busy || server.isBlank() || user.isBlank()) return
        busy = true; error = null
        scope.launch {
            try {
                c.api.login(server, user.trim(), pw)
                onLoggedIn()
            } catch (e: Exception) {
                error = if (e.message?.contains("401") == true) "Benutzername oder Passwort falsch"
                else "Verbindung fehlgeschlagen: ${e.message}"
            }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Pethron", style = MaterialTheme.typography.displaySmall, color = Accent)
        Text(
            "Mit deinem Emby-Server verbinden",
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 24.dp),
        )
        val field = Modifier.fillMaxWidth().widthIn(max = 420.dp).padding(vertical = 4.dp)
        OutlinedTextField(
            server, { server = it }, field, label = { Text("Server (z. B. 192.168.1.10:8096)") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(user, { user = it }, field, label = { Text("Benutzername") }, singleLine = true)
        OutlinedTextField(
            pw, { pw = it }, field, label = { Text("Passwort") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Button(onClick = ::submit, enabled = !busy, modifier = Modifier.padding(top = 16.dp)) {
            if (busy) CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp) else Text("Anmelden")
        }
    }
}

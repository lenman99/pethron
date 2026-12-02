package de.pethron

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import de.pethron.ui.AppNav
import de.pethron.ui.EmbyTheme
import de.pethron.ui.Splash
import de.pethron.ui.SplashState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            EmbyTheme {
                var splash by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(!SplashState.played) }
                androidx.compose.foundation.layout.Box {
                    AppNav()
                    if (splash) Splash { splash = false }
                    de.pethron.ui.UpdateDialog()
                }
            }
        }
    }
}

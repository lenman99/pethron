package de.lennart.embyfuse.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

class NamedColor(val name: String, val color: Color)

val accentChoices = listOf(
    NamedColor("Orange", Color(0xFFFF8A00)),
    NamedColor("Rot", Color(0xFFE53935)),
    NamedColor("Pink", Color(0xFFEC407A)),
    NamedColor("Lila", Color(0xFF9C6BFF)),
    NamedColor("Blau", Color(0xFF3D8BFF)),
    NamedColor("Türkis", Color(0xFF1DC8C8)),
    NamedColor("Grün", Color(0xFF52C41A)),
    NamedColor("Gelb", Color(0xFFFFC107)),
)

val backgroundChoices = listOf(
    NamedColor("Schwarz", Color(0xFF000000)),
    NamedColor("Anthrazit", Color(0xFF121212)),
    NamedColor("Dunkelblau", Color(0xFF0A1020)),
    NamedColor("Dunkelgrün", Color(0xFF08130E)),
    NamedColor("Aubergine", Color(0xFF140A18)),
)

/** Persisted, observable app colours. */
object AppColors {
    var accent by mutableStateOf(accentChoices[0].color)
    var background by mutableStateOf(backgroundChoices[0].color)
    var themeMusic by mutableStateOf(true)
    private var loaded = false

    var audioLang by mutableStateOf("")
    var subLang by mutableStateOf("")
    var subsOnlyIfDifferent by mutableStateOf(true)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val sp = context.getSharedPreferences("theme", Context.MODE_PRIVATE)
        accent = Color(sp.getInt("accent_argb", accent.toArgb()))
        background = Color(sp.getInt("background_argb", background.toArgb()))
        themeMusic = sp.getBoolean("themeMusic", true)
        audioLang = sp.getString("audioLang", "") ?: ""
        subLang = sp.getString("subLang", "") ?: ""
        subsOnlyIfDifferent = sp.getBoolean("subsOnlyIfDifferent", true)
    }

    fun save(context: Context) {
        context.getSharedPreferences("theme", Context.MODE_PRIVATE).edit()
            .putInt("accent_argb", accent.toArgb())
            .putInt("background_argb", background.toArgb())
            .putBoolean("themeMusic", themeMusic)
            .putString("audioLang", audioLang)
            .putString("subLang", subLang)
            .putBoolean("subsOnlyIfDifferent", subsOnlyIfDifferent).apply()
    }
}

val Accent: Color get() = AppColors.accent
val Bg: Color get() = AppColors.background

/** Slightly lighter than the background, for cards and bars. */
private fun Color.lift(f: Float) = Color(
    red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f, 1f,
)

@Composable
fun EmbyTheme(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { AppColors.load(context) }
    val bg = Bg
    val scheme = darkColorScheme(
        primary = Accent,
        onPrimary = Color.Black,
        background = bg,
        onBackground = Color.White,
        surface = bg.lift(0.04f),
        onSurface = Color.White,
        surfaceVariant = bg.lift(0.10f),
        onSurfaceVariant = Color(0xFFB0B0B0),
        surfaceContainer = bg.lift(0.06f),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

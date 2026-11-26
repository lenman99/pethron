# EmbyFuse

Moderner Emby-Client für Android im Stil von Infuse (Kotlin, Jetpack Compose, Media3/ExoPlayer).

## Funktionen
- Login per Server-URL/Benutzer/Passwort
- Startseite: Hero, Weiterschauen, Als Nächstes, Bibliotheken, „Neu in …“
- Bibliotheks-Grid mit Sortierung und Nachladen, Detailseiten (Staffeln/Episoden), Gesehen-Markierung
- Suche
- Player: Direct Play, Fallback auf Server-Transcoding (HLS), Doppeltipp ±10 s,
  Audio-/Untertitelspuren (inkl. externer Untertitel), Geschwindigkeit, Resume und Fortschritts-Sync
- Offline-Downloads (WorkManager) mit Offline-Wiedergabe

## Bauen
```
./gradlew :app:assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`. Benötigt Android SDK 35 (`local.properties` mit `sdk.dir`).

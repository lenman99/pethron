# Pethron

Moderner Emby-Client für Android und Fire TV im Stil von Infuse
(Kotlin, Jetpack Compose, Media3/ExoPlayer). Paket: `de.lennart.embyfuse`.
Bindet zusätzlich Seerr (Anfragen) und Audiobookshelf (Hörbücher) ein.

## Funktionen

### Emby
- Login per Server-URL/Benutzer/Passwort (Zugangsdaten verschlüsselt per Android Keystore)
- Startseite: Hero-Diashow, Weiterschauen, Als Nächstes, Bibliotheken, „Neu in …“
- Bibliotheks-Grid mit Sortierung und Nachladen, Suche, Personen mit Filmografie
- Detailseiten mit Staffeln/Episoden (Episoden zeigen ihr eigenes Bild), Gesehen-Markierung, Kontextmenü
- Poster-zu-Detail-Animation (Shared Element), Detailseiten liegen als Ebene über der Startseite
- Live TV
- Admin-Bereich (Server-Verwaltung)
- Themenmusik auf Detailseiten

### Player
- Direct Play, Fallback auf Server-Transcoding (HLS)
- Doppeltipp ±10 s, Scrubbing mit Vorschaubildern (BIF), Geschwindigkeit
- Audio-/Untertitelspuren inkl. externer Untertitel
- Resume und Fortschritts-Sync
- Wiedergabe-Statistiken (Methode, Codec, Bitrate)

### Offline
- Downloads über WorkManager mit Offline-Wiedergabe

### Seerr
- Anfragen stellen, Anfragenliste

### Hörbücher (Audiobookshelf)
- Tabs „Aktuelles“, „Bibliothek“, „Serien“; Serienseiten, Serien-Link auf der Detailseite
- Detailseite mit einklappbaren Kapiteln
- Mini-Player in der unteren Leiste, per Wischen zum großen Player erweiterbar (Cover-Animation)
- Hörbuch startet direkt im Mini-Player
- Hintergrundwiedergabe über `AudioService` (Media3 MediaLibraryService), Mediennotification, Sperrbildschirm
- Android Auto: Medien-Browser über `AudioService`, Cover über `CoverProvider`

### Fire TV / Android TV
- Eigene TV-Oberfläche mit Navigationsleiste links und D-Pad-Bedienung
- Sichtbarer oranger Fokusrahmen auf Karten, Kacheln und Buttons
- Hero mit einem Fokusziel (Links/Rechts wechselt die Folie, OK öffnet)
- Fester Scroll-Pivot (30 %) gegen springende Seiten
- Zeitleiste im Player per D-Pad (±10 s, gehalten bis 60 s)

### Sicherheit
- `http://` nur in lokalen/privaten Netzen, sonst `https://` (siehe `data/Net.kt`)
- Gespeicherte Zugangsdaten verschlüsselt (AES-GCM, Android Keystore)

## Projektstruktur
```
app/src/main/java/de/lennart/embyfuse/
  EmbyApp.kt, MainActivity.kt   Einstieg
  data/    EmbyApi, SeerrApi, AbsApi, Net (Netzwerk/Verschlüsselung), Downloads, Bif, Models
  audio/   AudioService, AudioController, CoverProvider (Hörbuch-Wiedergabe, Android Auto)
  ui/      AppNav (Navigation, Mini-Player, Leisten), Home/Detail/Library/Search/Person,
           PlayerScreen, PlayerStats, AudiobookScreens, SeerrScreen, AdminScreen,
           LiveTvScreen, Settings, Components (Karten, Fokus, Animationen), Theme
```

## Bauen
```
./gradlew :app:assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`. Benötigt Android SDK 35 (`local.properties` mit `sdk.dir`).

## Bekannte Einschränkungen
- Audiobookshelf-Bibliotheken: pro Abfrage max. 200 Einträge
- Handy-Animationen und TV-Player-Zeitleiste sind nur teilweise auf echter Hardware getestet

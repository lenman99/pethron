# Pethron

Moderner Emby-Client für Android und Fire TV im Stil von Infuse
(Kotlin, Jetpack Compose, Media3/ExoPlayer). Paket: `de.pethron`.
Bindet zusätzlich Seerr (Anfragen) und Audiobookshelf (Hörbücher) ein.

Eine App für Handy/Tablet und Fire TV/Android TV. Die Oberfläche passt sich automatisch an das Gerät an.

## Funktionen

### Start und Navigation
- Startsplash: Das „P“ des Logos zeichnet sich und wird zum Schriftzug „Pethron“ (einmal pro App-Start)
- Startseite mit Hero-Diashow, Weiterschauen, Als Nächstes, Bibliotheken und „Neu in …“
- Navigation unten (Handy) oder links (TV) mit Start, Suche, Live TV, Anfragen und Hörbüchern.
  Anfragen, Hörbücher und Live TV erscheinen nur, wenn sie verbunden bzw. verfügbar sind
- Die Leiste bleibt auf allen Seiten sichtbar, außer im Player. Ein Tipp auf einen Tab bringt zur bestehenden Seite zurück
- Detailseiten liegen als Ebene über der vorherigen Seite. Die Startseite wird beim Zurückgehen nicht neu geladen
- Poster-zu-Detail-Animation: Das Poster wächst, wird zum Backdrop, dann erscheinen Logo und Details (auch rückwärts)
- Akzentfarbe und Hintergrund frei wählbar

### Emby
- Login per Server-URL, Benutzer und Passwort
- Bibliotheks-Grid mit Sortierung und Nachladen, Suche mit Verlauf (zuletzt angeklickte Titel, lokal gespeichert, löschbar), Personen mit Filmografie
- Detailseiten für Filme, Serien, Staffeln und Episoden (Episoden zeigen ihr eigenes Bild, Staffelwechsel, Besetzung, Versionsauswahl)
- Gesehen-Markierung, Von-vorn-Abspielen, Themenmusik auf Detailseiten (abschaltbar)
- Live TV mit Kanalliste, Favoriten und Programminfos
- Kontextmenü auf Titeln: Details, Zur Serie, Aus „Weiterschauen“ entfernen, Zu Playlist oder Sammlung hinzufügen,
  Metadaten bearbeiten, Identifizieren, Metadaten aktualisieren und Löschen (für Admins)
- Admin-Bereich: Bibliotheken scannen, Server neu starten, laufende Wiedergaben und verbundene Geräte

### Player
- Direct Play (Datei direkt, mit Containerendung in der Stream-URL), Fallback auf Server-Transcoding (HLS)
- Automatischer Wechsel auf Transcoding bei Fehler sowie bei nicht unterstütztem Ton oder Video (kein Zeitlimit: langsam startendes Direct Play wird nicht abgebrochen)
- Button „Probleme bei Video oder Ton?“ startet das Transcoding von Hand
- Audio- und Untertitelspuren (auch externe), gebrannte Untertitel über den Server, Wiedergabegeschwindigkeit
- „Intro überspringen“, wenn der Server Intro-Marker (Kapitel `IntroStart`/`IntroEnd`) liefert
- Scrubbing mit Vorschaubildern (BIF), Doppeltipp ±10 s, Kapitel, Besetzung, nächste und vorherige Folge
- Resume und Fortschritts-Sync zum Server
- Statistik-Overlay: Methode, Status, Codec, Bitrate, Decoder, Puffer, Netzwerk, verworfene Frames

### Updates
- Prüft beim Start auf neue GitHub-Releases (`lenman99/pethron`, Repo muss öffentlich sein), zeigt eine Benachrichtigung und lädt und installiert die APK (automatisch oder nach Rückfrage). Handy und TV; das System kann eine Bestätigung verlangen, und „Installation aus dieser Quelle“ muss erlaubt sein

### Offline
- Downloads über WorkManager mit Offline-Wiedergabe

### Seerr (Anfragen)
- Anmeldung per Emby-Login oder API-Key
- Suche, Anfragen für Filme und Serien (mit Staffelauswahl), Anfragenliste, Freigeben/Ablehnen für Admins
- Farbige Status-Blasen: Angefragt/In Bearbeitung lila, Teilweise verfügbar gelb, Verfügbar grün

### Hörbücher (Audiobookshelf)
- Tabs „Aktuelles“, „Bibliothek“ und „Serien“, Serienseiten und Serien-Link auf der Detailseite
- Detailseite mit einklappbaren Kapiteln, Cover-Animation zur Detailseite
- Mini-Player in der unteren Leiste, per Wischen nach oben zum großen Player (nach unten wieder zu)
- Hintergrundwiedergabe über `AudioService` (Media3 MediaLibraryService) mit Mediennotification und Sperrbildschirm
- Android Auto: Medien-Browser (Weiterhören usw.) mit Covern über `CoverProvider`

### Fire TV / Android TV
- TV-Oberfläche mit Navigationsleiste links, D-Pad-Bedienung und sichtbarem orangem Fokusrahmen
- Hero mit einem Fokusziel (Links/Rechts wechselt die Folie, OK öffnet)
- Fester Scroll-Pivot (30 %) gegen springende Seiten
- Zeitleiste im Player per D-Pad (±10 s, gehalten bis 60 s)
- TV-Banner für den Launcher

### Sicherheit
- `http://` nur in lokalen und privaten Netzen, sonst `https://` (siehe `data/Net.kt`)
- Gespeicherte Zugangsdaten verschlüsselt (AES-GCM, Android Keystore)

## Projektstruktur
```
app/src/main/java/de/pethron/
  EmbyApp.kt, MainActivity.kt   Einstieg (Container, Splash)
  data/    EmbyApi, SeerrApi, AbsApi, Net (Netzwerk, Verschlüsselung), Downloads, Bif, Models
  audio/   AudioService, AudioController, CoverProvider (Hörbuch-Wiedergabe, Android Auto)
  ui/      AppNav (Navigation, Mini-Player, Leisten), Splash, Home/Detail/Library/Search/Person,
           PlayerScreen, PlayerStats, AudiobookScreens, SeerrScreen, AdminScreen, ItemMenu,
           LiveTvScreen, DownloadsScreen, Settings, Components (Karten, Fokus, Animationen), Theme
```

## Bauen
```
./gradlew :app:assembleDebug
```
APK: `app/build/outputs/apk/debug/Pethron-<Version>-debug.apk`. Benötigt Android SDK 35 (`local.properties` mit `sdk.dir`).

## Release auf GitHub
1. `versionName` in `app/build.gradle.kts` erhöhen und die APK bauen (`./gradlew :app:assembleDebug`).
2. Auf GitHub: *Releases* → *Draft a new release*, Tag anlegen (z. B. `v0.35.0`), die APK unter „Attach binaries“ hochladen und veröffentlichen.
3. Per CLI: `gh release create v0.35.0 app/build/outputs/apk/debug/Pethron-<Version>-debug.apk --title "Pethron 0.35.0" --notes "..."`

Die Debug-APK ist mit dem Debug-Schlüssel signiert und lässt sich per Sideload installieren (Fire TV z. B. mit Downloader oder `adb install`).

## Hinweise zu 4K und Transcoding
- 4K läuft am besten per Direct Play. Das Gerät dekodiert HEVC selbst, der Server muss nichts umrechnen
- Server-Transcoding braucht Hardware-Beschleunigung (z. B. Intel QuickSync oder NVIDIA) und Emby Premiere.
  Die App fordert H.264 mit höchstens 12 Mbit/s an (`EmbyApi.hlsUrl`)

## Bekannte Einschränkungen
- Audiobookshelf-Bibliotheken: pro Abfrage maximal 200 Einträge
- Intro-Überspringen funktioniert nur mit vorhandenen Intro-Markern des Servers
- Der Player auf dem TV (Zeitleiste) und die Handy-Animationen sind nur teilweise auf echter Hardware getestet

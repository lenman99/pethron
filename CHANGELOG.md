# Changelog

Die Versionen 0.1.0 bis 0.34.0 wurden nachträglich anhand von Änderungszeit und Chatverlauf zugeordnet und sind daher nur ungefähr.

## 0.38.0
- Paket-ID von `de.lennart.embyfuse` auf `de.pethron` geändert (neue App: alte Version vorher deinstallieren, Anmeldung neu)

## 0.37.0
- Updates fragen immer nach (Berechtigung für stille Updates entfernt, Auto-Installation standardmäßig aus), damit Play Protect nicht warnt

## 0.36.0
- Update-Funktion: sucht beim Start nach neuen GitHub-Releases, benachrichtigt, lädt die APK und installiert sie (automatisch oder nach Rückfrage, Handy und TV); Schalter und Suche in den Einstellungen
- Der Pethron-Schriftzug fliegt nach der Startanimation nach oben links, die Statusleiste sitzt in der Mitte und öffnet die Einstellungen
- Seerr: „Angefragt“ (lila) und „In Bearbeitung“ (blau) werden unterschieden, auch in der Anfragenliste als farbige Blasen
- Android Auto: kein Öffnen der Handy-App mehr beim Tippen auf den Player

## 0.35.0
- Versionierung auf 0.x umgestellt; die APK heißt jetzt `Pethron-<Version>-debug.apk`
- Die App meldet ihre echte Version an Emby

## 0.34.0
- „Intro überspringen“ bei Serienfolgen (aus den Intro-Markern der Kapitel)
- Splash-Animation im Vollbild korrigiert
- 4K-Wiedergabe: Stream-URL mit Container-Endung, Status-Zeile in der Statistik, Transcoding-Fallback nur noch bei echtem Fehler (der 20-Sekunden-Timeout wurde entfernt)
- Suche: Fehlermeldung „The coroutine scope left the composition“ behoben (auch beim Nachladen der Bibliothek)
- Suchverlauf: zuletzt angeklickte Titel, mit Löschen-Button
- README komplett überarbeitet

## 0.33.0
- Seerr-Status-Blasen: Angefragt lila, Teilweise verfügbar gelb, Verfügbar grün
- Tab-Leiste: Navigation zurück zur Startseite funktioniert nach dem Öffnen eines Films oder der Einstellungen
- Player: Button „Probleme bei Video oder Ton?“ startet das Transcoding von Hand
- Neue Startanimation: Aus dem P wird der Schriftzug „Pethron“

## 0.32.0
- Eigenes TV-Banner für Fire TV und Android TV
- README überarbeitet

## 0.31.0
- TV: Fokusrahmen, Scrollen und Diashow überarbeitet
- Android Auto und Cover-Provider für Hörbücher

## 0.30.0
- Poster-Animation: Das Poster wächst nach oben und geht in die Detailseite über
- Staffelwechsel funktioniert zuverlässig
- Animation auch beim Zurückgehen zum Poster
- Episoden-Details zeigen das Folgenbild

## 0.29.0
- Hörbuch startet im kleinen Player unten

## 0.28.0
- Poster wächst bildschirmfüllend und blendet in die Detailseite
- Beim Zurückgehen wird die Seite nicht mehr neu geladen

## 0.27.0
- Serien werden in der Bibliothek wieder angezeigt
- Seite im Hintergrund lädt beim Vergrößern des Players nicht mehr neu
- Animationen der Hörbuch-Cover verbessert

## 0.26.0
- Hörbücher: Cover-Animation zur Playerleiste und weitere Player-Verbesserungen

## 0.25.0
- Hörbücher zeigen auch Reihen
- Neues Bild für die Hörbuch-Ansicht
- Code in ein privates GitHub-Repo übernommen

## 0.24.0
- Neues App-Logo

## 0.23.0
- Neuer Name: Pethron

## 0.22.0
- Statusleiste bleibt auf Unterseiten stehen und rutscht nur auf der Startseite nach oben
- Seitenleiste korrigiert

## 0.21.0
- Player: Qualität und Sprache als zwei getrennte Blasen oben links
- Infos auf dem Plakat wieder entfernt

## 0.20.0
- Serien: Buttons für nächste und vorherige Folge

## 0.19.0
- Untere Leiste wird bei geöffneter Tastatur ausgeblendet
- Übersicht skaliert besser auf größeren Displays
- Einstellungen und Downloads unter dem Namen oben rechts; Anfragen und Hörbücher in der Leiste, wenn Seerr/ABS verbunden sind
- Logos über den Weiterschauen-Kacheln
- Sprachen und Qualität auf den Postern
- Player: Logo neben dem Zurück-Pfeil

## 0.18.0
- Schönere Animationen
- Diashow-Button entfernt; Klick auf das Bild reagiert direkt
- Lücke zwischen Weiterschauen und Diashow behoben
- App wird bei geöffneter Tastatur nach oben geschoben
- Audiobookshelf-Login-Fehler (JsonNull) behoben

## 0.17.0
- Diashow zeigt keine Fortsetzen-Einträge mehr

## 0.16.0
- Systemleisten ganz ausgeblendet
- Oben rechts ein neues Menü-Symbol statt drei Punkten

## 0.15.0
- Statusanzeige in der oberen Leiste (verbundene Dienste)
- Inhalte reichen unter die Systemleisten (Edge-to-edge)

## 0.14.0
- Startseite lädt schneller
- Transparentes Banner zurückgenommen, Buttons besser sichtbar
- Bildschirm wird ohne schwarzen Rand genutzt

## 0.13.0
- Menü oben rechts (Abmelden) überarbeitet

## 0.12.0
- Audiobookshelf-Integration mit eigenem Hörbuch-Player
- Einstellungen: Auswahl der angezeigten Bibliotheken
- Zeilenumbruch im Einstellungstext behoben

## 0.11.0
- Diashow hängt nicht mehr zwischen zwei Bildern

## 0.10.0
- Debug-Meldungen vom Scrubbing entfernt
- Diashow-Ruckler behoben

## 0.9.0
- Detailseite einer Episode per langem Druck erreichbar

## 0.8.0
- Live TV nur noch, wenn der Benutzer es sehen darf
- Suche zeigt nur Filme und Serien
- Versionsauswahl für Filme mit mehreren Versionen

## 0.7.0
- Scrubbing-Fehler (EBADF) behoben
- Klick auf Schauspieler oder Crew zeigt alle Titel der Person
- Detailseite: Bild bleibt oben, Logo und Text scrollen darüber

## 0.6.0
- Live-TV-Tags aus den Kanalnamen, ohne den Namensanfang
- Besetzung und Regie auf der Detailseite
- Film-Logo als Titel auf der Übersichtsseite

## 0.5.0
- Admin-Übersicht: wer schaut gerade was
- Seerr-Anmeldung (HTTP 405) behoben
- Scrubbing und Fortsetzen-Bereich auf dem TV verbessert

## 0.4.0
- Seerr-Anbindung, optional pro Benutzer

## 0.3.0
- Sprachauswahl schon auf der Übersichtsseite
- Live TV: Reiter für Sender-Tags
- Scrubbing mit Kapitelbildern, BIF-Dateien nach dem Muster `<name>-320-10.bif`
- Admin-Bearbeitung, „Nicht mehr anzeigen“ bei Weiterschauen
- Playback-Statistiken im Player

## 0.2.0
- Vorschaubilder (BIF) beim Scrubbing
- Akzentfarbe wird gespeichert
- Absturz beim Scrubben behoben

## 0.1.0
- Erste Version: Emby-Login, Startseite, Bibliotheken, Detailseiten und Player mit Media3
- Fire-TV-Oberfläche
- Vorschaubilder beim Scrollen, Auswahl von Ton und Untertitel

# SaddleMate – Android Reit- & Ausreit-App

SaddleMate ist eine moderne, offline-fähige Android-App (Jetpack Compose, Material 3, Room, Hilt, MapLibre & Firebase) für sichere, pferdegerechte Ausritte – mit Sprach-Navigation, Bodenbelags-Karte, Tierwohl-Wächter, BMI-/Kalorienmessung, Cloud-Sync und einem modularen **KI-Reitbegleiter** (Gemini 3.8 Flash).

---

## Funktionsumfang

### 1. Karte (`MapScreen`)
- **OpenStreetMap / MapLibre** mit zuschaltbarem **Bodenbelag-Layer** in 4 Kategorien (**Asphalt**, **Schotter**, **Feld/Wald**, **Sand**) inklusive kompakter, einzeiliger Legende oben und überlappungsfreiem Nord-Kompass unter dem Lautsprecher-Button.
- **Dynamische regionale Reit- & Wanderwege**: Zeichnet nur die im 30-km-Umkreis geladenen Wege (OSM Overpass / Heimat-Stall-Offline-Paket) statt fester Regional-Routen; beim App-Start erscheint bei Bedarf genau einmal der Bestätigungs-Dialog zum Laden/Aktualisieren.
- **Gefahren- & Pin-Markierungen** (Hund, Tor, Wasserstelle, Galoppstrecke, tiefer Boden, Sprach-Pins u. v. m.) – antippen liest vor, lang drücken bearbeitet/löscht (lokal & in Firestore).
- **Kompaktes unteres Action-Dock**: Ritt starten / Pause / Ende, manuell startbare Sprach-Navigation (*wartet auf ≥ 30 m echte GPS-Bewegung*), Route entfernen und Zentrieren.
- **Aufräum-Automatik**: Beim Tab-Wechsel werden alte Routen-Vorschauen automatisch von der Karte entfernt (solange kein Ritt oder Navi läuft).

### 2. Routenplaner, Heimat-Stall & dynamische Regionen (`PlannerScreen`, `NearbyTrailLoader`, `RegionCacheStore`)
- **Heimat-Stall & Einmal-Startabfrage**: Nach GPS-Freigabe erkennt SaddleMate, ob du am **Heimat-Stall** (≤ 20 km) oder **unterwegs** bist:
  - Am **Heimat-Stall**: Einmalig geladene Reit-/Wanderwege (OSM Overpass + 30-km-Umkreis) und Community-Pins/-Routen bleiben **offline gespeichert**. Ein Update-Dialog erscheint beim Start **nur dann**, wenn andere Reiter tatsächlich neue Daten gespeichert haben – und nur nach deiner Bestätigung.
  - **Unterwegs / Urlaub**: Du wirst einmalig gefragt, ob die fremde Umgebung **nur temporär** geladen oder **auch offline** gespeichert werden soll. Bist du wieder zuhause am Heimat-Stall, werden fremde/temporäre Regionen automatisch wieder gelöscht (**deine eigenen gespeicherten Ritte bleiben dabei immer unangetastet!**).
- **Echte Wald- & Feldwege (OSRM Foot / OpenStreetMap)**: Generiert pferdegerechte Rundkurse (u. a. Rehe-Schonung & Jungpferde) um den aktuellen Standort oder Heimat-Stall (`TrailSnapRouter`) – mit stabilem Start-Raster ohne UI-Springen.
- **30-km-Umkreisfilter** für dynamische Reit-/Wanderwege und geteilte Community-Routen (`communityRoutes`), jeweils mit **Vektor-Strecken-Miniaturansicht** (`RouteTrackThumbnail`).

### 3. Ritt-Cockpit (`CockpitScreen`)
- **Vorbereiten (Pause) & Messen**: Ritt im Stand vorbereiten, GPS-Messung erst beim tatsächlichen Losreiten starten oder unterwegs pausieren.
- **Geglättetes GPS & Gangarten**: Ungenaue Fixes (`> 35 m`) und lange Signalpausen (`> 60 s` / `> 250 m`) werden gefiltert – keine Luftlinien, realistische 3-Sekunden-geglättete Tempo- & Gangart-Erkennung (Schritt, Trab, Galopp).
- **Live-Kalorien & Tierwohl-Wächter**: Zeigt Reiter- & Pferde-Kalorien (inkl. BMI/Grundumsatz), Warm-up-/Cool-down-Fortschritt, Trab-Takt-Symmetrie, BLE-Herzfrequenz (`0x180D` + Test-Gurt) und Vet-Gate.
- **Sturz-Schutzengel (Dummy-SOS)**: Markiert erkannte Stürze im Ritt-Protokoll/Track, lässt sich per Tipp **oder per Sprache (*„Alles gut“ / „Abbrechen“*)** entschärfen und setzt den Ritt nahtlos fort.

### 4. Meine Ritte (`MyRidesScreen` & `RideDetailScreen`)
- Jede gespeicherte Strecke mit **geschwindigkeitsgefärbter Vektor-Miniaturansicht**, Distanz, Ø Tempo und Reiter-Kalorien.
- **Sichtbarkeit umschalten** (*Öffentlich* ↔ *Privat* direkt im Bearbeiten-Dialog – privat entfernt automatisch aus `communityRoutes`).
- **Social-Media-Teilen** (Android Share-Sheet) sowie interaktive Strecken-Detailkarte.

### 5. Reiter & Pferde (`WelfareScreen`, `LiveWeatherClient`, `WeatherShield`)
- **Reiter-/Reiterinnen-Profil mit BMI & Grundumsatz** (Mifflin-St Jeor) für präzise Kalorienberechnung.
- **Pferde-Steckbriefe** inkl. Foto, Rehe-Historie, Gewicht, Stockmaß und Hufschmied-Kilometerzähler.
- **Live-Wetter & Fruktan-Kalender (Open-Meteo / DWD)**: Lädt automatisch die aktuelle Temperatur, Luftfeuchtigkeit, Nacht-Tiefsttemperatur, Sonneneinstrahlung und 24h-Niederschlag für den aktuellen Standort bzw. Heimat-Stall; bewertet **Hitzestress** (TSI) und **Fruktan-Risiko** inkl. jahreszeitlichem Fruktan-Kalender, Weide-Tipp (besonders für Rehe-Pferde) und aufklappbarem *Was-wäre-wenn*-Simulator. Die Live-Temperatur fließt auch direkt in den **Tierwohl-Wächter** während des Ritts ein.
- **15-Sekunden-Stall-Pulszähler**, **Sprach-Stimmen-Auswahl** (Google TTS HD-Online- & Offline-Stimmen mit Probehören) und **Firebase E-Mail/Passwort-Konto** (Handywechsel-Schutz).

### 6. Feedback & Sprach-Pins (`FeedbackScreen`)
- **Offline-Spracherkennung (Vosk)** für GPS-Sprach-Pins und App-Feedback – mit automatischer **Textglättung** (`TranscriptPolisher` offline für alle + Gemini-Feinschliff online) und automatischer Synchronisation in Cloud Firestore.

### 7. Extra-Modul `:ai-companion` (Premium / Smartwatch-ready)
- Eigenständiges Android-Library-Modul (`ai-companion/`), konzipiert für **Premium-Freischaltung (`CompanionEntitlement`)** und spätere Wiederverwendung auf **Wear OS / Smartwatches** als Hauptfunktion.
- **Schwebender, frei verschiebbarer, halbtransparenter runder KI-Button** (`FloatingCompanionOverlay`) über allen Screens.
- **Gemini 3.8 Flash** (mit Fallback auf **Gemini 3.5 Flash-Lite**) über **Firebase AI Logic** + **Firebase App Check**:
  - **Live-Web-Recherche (Google Search Grounding):** Kann aktuelle Informationen im Web nachschlagen und zeigt verwendete Quellen direkt als klickbare Links unter der Antwort an.
  - **Kamera- & Galerie-Foto-Analyse (Multimodal Vision):** Foto direkt im KI-Overlay aufnehmen oder aus der Galerie wählen (z. B. *„Ist diese Pflanze giftig für mein Pferd?“* – inkl. Ein-Tipp-Button **„Prüfen“** und automatischem Gefahren-Pin-Vorschlag bei Giftpflanzen-Verdacht).
  - Spezialisiert als ruhiger, erfahrener **Reitbegleiter** (kennt aktives Pferd, Live-Rittdaten & letzte Ritte) und beantwortet zugleich jedes Alltagsthema in kurzen, sprechbaren Sätzen.
  - **Sprach-Steuerung mit Touch-Bestätigung (`CompanionAction`)**: Erkennt gesprochene Befehle online (über Gemini) **und offline** (*Pin/Warnung setzen*, *Route ausblenden*, *letzten oder benannten Ritt löschen*, *Ritt pausieren/fortsetzen*, *Navi starten/beenden*, *Feedback speichern*) und führt sie sicher erst nach explizitem Bestätigungs-Tipp aus.
  - Automatischer Offline-Fallback auf den lokalen `VoiceQaRouter` bei Funkloch.

---

## Projektstruktur & Module

| Modul / Datei | Beschreibung |
|---|---|
| `:app` | Haupt-Android-App (Jetpack Compose, Room, Hilt, MapLibre, Vosk, BLE, Firebase Auth/Firestore/App Check) |
| `:ai-companion` | Wiederverwendbares Premium-KI-Modul (`RideAiCompanionEngine`, `FloatingCompanionOverlay`, `TranscriptPolisher`, `CompanionEntitlement`) |
| `firestore.rules` | Gehärtete Cloud-Firestore-Sicherheitsregeln (`saddlemate-db`, Region `europe-west3`) |
| `firebase.json` / `firestore.indexes.json` | Firebase-CLI-Konfiguration für `reiterapp-saddlemate` |
| `BACKLOG.md` | Produkt-Backlog (u. a. P2P-Wissensnetzwerk, Foto am Pin, weitere Stimmen-Verbesserungen) |
| `LICENSES.md` | Open-Source-Lizenzen (OpenStreetMap ODbL, Vosk Apache 2.0, JNA, MapLibre) |

---

## Sicherheit & Härtung
- `android:allowBackup="false"` + Excludes für Room-DB, SharedPreferences & Cache (`backup_rules.xml`, `data_extraction_rules.xml`).
- `network_security_config.xml` mit `cleartextTrafficPermitted="false"`.
- `firestore.rules` mit Default-Deny, Owner-Checks (`backlogTickets` strikt privat pro Besitzer), Präfix-Bindung (`{uid}_...`) gegen Doc-ID-Squatting und strikter Feld-/Längen-Validierung.
- **Firebase App Check** aktiviert (`DebugAppCheckProviderFactory` in Debug, `PlayIntegrityAppCheckProviderFactory` in Release).
- **R8 Code-Schrumpfung & Resource-Shrinking** für Release-Builds (`app/proguard-rules.pro`).

---

## Build, Tests & Deployment

```powershell
# Unit-Tests für beide Module (:app + :ai-companion)
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest :ai-companion:testDebugUnitTest --console=plain

# Debug-APK bauen
.\gradlew.bat assembleDebug --console=plain

# Firestore Security Rules deployen
firebase deploy --only firestore --project reiterapp-saddlemate
```

> **Voraussetzung für Firebase AI Logic:** Im Firebase-Projekt (`reiterapp-saddlemate`) muss unter *Build → AI Logic* die **Gemini Developer API** aktiviert sein, und für Debug-Geräte der beim Start geloggte App-Check-Debug-Token in Firebase registriert werden.

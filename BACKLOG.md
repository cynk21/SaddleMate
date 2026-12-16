# SaddleMate Product Backlog

## Architektur-Ideen & Vision (Niedrige Priorität)

### BACKLOG-P2P-01: Dezentrales Reiter-Wissensnetzwerk (P2P / Local-First Mesh)
- **Priorität:** `LOW` (Niedrig)
- **Status:** `BACKLOG`
- **User Story:**
  > Als Reiter möchte ich, dass sich freigegebenes Strecken-, Boden- und Gefahrenwissen direkt im Netzwerk zwischen allen SaddleMate-Apps verteilt, gemeinschaftlich redaktionell gepflegt wird und jedes Gerät zugleich als dezentraler Datenspiegel (Knoten) dient, damit das Wissen auch bei Serverausfall oder ohne zentrale Cloud ausfallsicher für alle verfügbar bleibt.

#### Technische Einordnung („Wie Bitcoin?“)
- **Warum kein klassisches Bitcoin/Blockchain-Mining:** Proof-of-Work & unveränderliche globale Ledgers sind auf Smartphones zu akku-/speicherintensiv und passen schlecht zu *redaktionell änderbaren* und *DSGVO-löschbaren* Reitwegen.
- **Was stattdessen perfekt passt (Local-First P2P + CRDTs + kryptografische Signaturen):**
  1. **CRDTs (Conflict-free Replicated Data Types, z. B. Automerge / Yjs / LWW-Element-Set):** Mehrere Reiter können denselben Weg/Pin offline bearbeiten und redaktionell pflegen – beim Synchronisieren verschmelzen Änderungen automatisch ohne Konfliktverlust (Wikipedia-/Wiki-Prinzip mit Änderungshistorie & Bestätigungen).
  2. **Kryptografische Signaturen & Freigaben (wie bei Nostr / Secure Scuttlebutt / Matrix):** Jede App hat ein Schlüsselpaar; öffentliche Daten (`public`) sind signiert und frei replizierbar, Gruppen-/Stalldaten (`stall`) sind verschlüsselt nur für freigegebene Mitglieder lesbar, private Ritte (`private`) verlassen das eigene Gerät nie.
  3. **Jede App als Knoten (Ausfallsicherheit):**
     - **Nahbereich / Stall / Ausritt:** Direkter P2P-Abgleich ohne Internet via **Google Nearby Connections** (Bluetooth + Wi-Fi Direct) – wenn sich zwei Reiter im Wald oder am Stall treffen, tauschen die Apps automatisch neue Gefahren-Pins & Routen aus.
     - **Weitbereich / Internet:** Dezentrale Synchronisation über **libp2p / IPFS** oder föderierte Relays (z. B. Nostr-Relays / Stall-Server) zusätzlich zu Cloud Firestore als optionalem Komfort-Mirror.
  4. **Redaktionelle Qualitätssicherung (Community-Moderation):** Bestätigungs-Votes (*„Gefahr noch aktiv“ / „Behoben“*), Vertrauens-Score (Web-of-Trust im Stall) und weiche Konflikt-Zusammenführung verhindern Vandalismus auch ohne zentralen Admin.

---

## Funktions- & UX-Backlog (Mittlere / Niedrige Priorität)

### BACKLOG-PIN-01: Foto zu einem Pin aufnehmen & speichern
- **Priorität:** `MEDIUM` (Mittel)
- **Status:** `BACKLOG`
- **User Story:**
  > Als Reiter möchte ich zu einem Karten- oder Sprach-Pin direkt ein Foto aufnehmen (oder aus der Galerie anhängen) und abspeichern können, damit Gefahrenstellen (z. B. defekter Zaun, umgestürzter Baum, tiefer Matsch, schönes Ausflugsziel) visuell dokumentiert und für andere Reiter sofort erkennbar sind.
- **Technische Skizze:**
  - Kamera-Aufnahme via `ActivityResultContracts.TakePicture` (mit lokalem `FileProvider` + Bildkompression auf ~800 px / WebP/JPEG) und Speicherung des Pfads in `RideEventEntity.photoPath`.
  - Für geteilte Community-Pins optionaler Upload in **Firebase Storage** (`communityPinPhotos/{uid}_{pinId}.jpg`) inkl. Miniaturansicht im Pin-Dialog auf der Karte und in den Ritt-Details.
  - Bonus mit KI (Gemini Multimodal): Ein Foto am Pin (z. B. unbekannte Pflanze am Wegesrand oder Huf/Stelle) kann direkt von der KI eingeschätzt werden (*„Ist das Jakobskreuzkraut?“*).

### BACKLOG-VOICE-01: Natürlichere Sprachausgabe (TTS-Stimme verbessern)
- **Priorität:** `LOW` (Niedrig)
- **Status:** `BACKLOG`
- **User Story:**
  > Als Reiter möchte ich eine angenehme, warme und natürliche Stimme bei Navi-Ansagen und KI-Antworten hören, statt der standardmäßigen blechernen/nöligen Android-TTS-Stimme.
- **Technische Skizze:**
  - **Stufe 1 (kostenlos & sofort offline):** In `AlertFeedback.kt` gezielt eine hochwertige deutsche Netzwerk-/Neural-Stimme aus `tts.voices` auswählen (z. B. `de-de-x-deb-local` / `de-de-x-nfh-local`, `quality >= QUALITY_HIGH`), leichte Anpassung von `setPitch(0.95f)` / `setSpeechRate(1.03f)` sowie Stimmen-Auswahl im Menü.
  - **Stufe 2 (Premium / Online):** Bei aktiver KI-Konversation optional **Gemini Multimodal Live / Audio-Antworten** oder Google Cloud Neural2 / Chirp HD TTS mit warmem, ruhigem Klang (gerade für sensible Pferde wichtig!).


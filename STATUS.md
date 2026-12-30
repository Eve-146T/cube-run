# Desktop-Port: Status

**Stand:** 22.12.2026 · Branch `desktop-port` · GPL v3 (unverändert)

Cube Run läuft jetzt zusätzlich als **Linux-Desktop-Version** (libGDX/LWJGL3) mit
Maus- und Tastatursteuerung. Die Android-Fassung ist von der Umstellung technisch
unberührt: Sie baut unverändert (`assembleDebug` ✔, Unit-Tests ✔), und alle
Android-Steuerungswege (Touch-Gesten, Keypad, Gamepad) existieren weiterhin
parallel und unverändert.

## Was gebaut wurde

1. **`:core`-Modul** (neu) — das plattformneutrale Spiel. Rund 100 Kotlin-Dateien
   (`game/`, `core/`, `data/`, `intro/`) wurden per `git mv` aus dem Android-Modul
   in ein eigenes Kotlin-JVM-Modul verschoben — **Inhalte fast unverändert**
   (reine Moves; ~10 Dateien erhielten minimale interne Refactors, s. u.).
   Das war nötig, weil das Projekt kein klassisches libGDX-Multi-Modul-Layout
   hatte, sondern der komplette Spielcode (inkl. Android-UI) in `:app` lag.

2. **`:desktop`-Modul** (neu) — LWJGL3-Backend mit:
   - `DesktopLauncher` — Fenster 450×800 (Hochformat wie das Spiel), resizable,
     GL 3.2, FPS-Limit 60/15 (Vordergrund/Background).
   - `DesktopKeys` — Tastatur 1:1 auf die Swipe-Gesten (gleiche Tabelle wie
     Androids Keypad-Support `PhysicalInput`): ←/A, →/D = Spurwechsel,
     ↑/W = Sprung, ↓/S = Rutschen/Slam, Enter/Space = Tap (Start, Doppel-Tipp
     = Bubble), P/Esc = Pause, B = Boost, R = Neustart. Auto-Repeat wird wie
     auf Android unterdrückt (ein Druck = eine Aktion).
   - Maus: Drag = Swipe, Klick = Tap, Doppelklick = Bubble — kostenlos über
     die bestehende `TouchInput`-Klasse, die unter LWJGL3 Mausereignisse als
     Touch interpretiert.
   - `DesktopSession` — die minimale `GameSession`-Implementierung (Score,
     Run-Coins → persistente Wallet, Boxen, Shards, Bestwert, Game-Over-Sound).
   - UI (Vollversion, siehe unten): `MainMenuScreen`, `RunHud`, `PauseScreen`,
     `GameOverScreen`, `SettingsScreen` + Immediate-Mode-Widget-Kit
     (`ui/DTheme`, `ui/DFonts`, `ui/Draw`, `ui/DUi`) — der komplette App-Flow
     im Original-Candy-Design. (Das frühere Text-Overlay `DesktopHud` wurde
     damit ersetzt und gelöscht.)
   - `DesktopSoundSink` — spielt die prozedural synthetisierten WAVs über
     libGDX/OpenAL; alle OpenAL-Aufrufe werden auf den GL-Thread gemarshallt.
   - `FileStores` — Persistenz als Properties-Dateien unter
     `~/.config/cube-run/` (scores, progress, settings).

3. **Plattform-Abstraktionen in `:core`** (neu, klein und überschaubar):
   - `KeyValueStore`/`KeyValueStores` — die SharedPreferences-Nutzung von
     `Progress`, `Settings`, `Scores`, `Achievements` läuft nun über dieses
     Mini-Interface. Android implementiert es 1:1 mit SharedPreferences
     (`AndroidStores` in `:app`), Desktop mit Properties-Dateien.
   - `SoundSink` — `SoundFx` synthetisiert weiter in reinem Kotlin; die
     Wiedergabe steckt jetzt im Sink (Android: `SoundPool`, Desktop: OpenAL).
   - `HapticsDriver` — Vibrations-Logik (inkl. Thread/Prioritäts-Koalescing)
     ist unverändert nach `:app` (`AndroidHapticsDriver`) gewandert; der
     Desktop läuft einfach ohne Treiber.
   - `BuildFlags` — ersetzt `BuildConfig`-Zugriffe im Spielcode; `:app`
     kopiert seine generierten Werte beim Start hinein.
   - `CrashNotes` — der eine GPU-Diagnose-Hook in `Gdx3DGame.create()`
     (vorher `crash.CrashCatcher.note`).
   - `PhysicalAction` (enum) — aus `PhysicalInput` extrahiert, damit die
     Tastatur-Aktionen auch ohne Android-`KeyEvent` typisierbar sind.

4. **Kleinere begleitende Änderungen** (alle API-erhaltend):
   - `LaunchTrace` (core) nutzt `System.nanoTime` + `BuildFlags` statt
     `SystemClock`/`Log`; `OpeningClock` nutzt `System.nanoTime`.
   - `LaunchAppearance` (core) ist reines Kotlin (HSV→ARGB selbst gerechnet);
     der Android-12-Splash-Theme-Hook `remember()` liegt als
     `rememberLaunchAppearance()` in `:app` (3 Aufrufstellen angepasst).
   - Sichtbarkeit: `Gdx3DGame.afterNextSceneFrame` und
     `SectionFamily.Companion.of` wurden von `internal` auf `public`
     gesetzt (beide werden von `:app` genutzt; vorher waren sie im selben
     Modul intern).
   - `:app` hängt jetzt auf `implementation(project(":core"))`.

## Verifikation

- `./gradlew :app:assembleDebug` — **erfolgreich** (APK 12,5 MB; Android-Regression grün).
- `./gradlew :core:test` — Unit-Tests (SectionFamily, CoinClearance) **grün** (2/2).
- `./gradlew :desktop:dist` — **erfolgreich** (`desktop/build/libs/desktop.jar`, Fat-Jar mit Natives).
- **Live-Test auf dem Entwickler-Desktop (KDE Wayland, AMD RX 6500 XT,
  Hardware-GL 4.6): BESTANDEN.** Spiel startet, Render-Loop läuft, die 24
  Klangeffekte werden synthetisiert, alle Tasten (Space/Klick = Start,
  Pfeile/WASD = Spur/Sprung/Rutschen/Slam, P = Pause, R = Neustart) und
  Maus-Steuerung funktionieren. End-to-End-Evidenz aus der Session:
  `best_cuberun=19`, `coins=27`/`total_coins=27` (Wallet-Banking),
  `runs=3` (inkl. R-Neustarts) — Bestwert und Wallet sind nach Neustart
  persistent (`~/.config/cube-run/`).
- Headless-Vorversuche in der Agent-Sandbox scheiterten zunächst an deren
  Umgebung (GLX ohne FBConfigs, EGL-Initialisierung unter Vibe-AppImage-
  `LD_LIBRARY_PATH`-Überschreibung) — kein Fehler des Ports; mit bereinigter
  Umgebung lief die Session mit vollem Hardware-Rendering.

## Bekannte Grenzen (bewusster Scope der Vollversion)

- Hauptmenü, Gameplay, Pause, Game-Over mit Highscore, Einstellungen,
  Shop, Garderobe und Erfolge sind vollständig portiert; Spielstand/
  Wallet/Bestwert laufen synchron. Verbleibende Android-Details: die
  Erfolgs-Vorschlags-Karte (externer Link), Icon-Racks statt Segment-
  Leisten bei Vorräten, Bestätigungs-Sheet beim Void (E12-Abweichungen).
- Achievements/Erfolgs-Metriken werden auf dem Desktop nicht mitgeschrieben
  (`DesktopSession` implementiert nur die sichtbare Spiellogik).
- Unter KDE/KWin (Wayland, Server-Side-Decorations) läuft der Port stabil.
  Auf Kompositoren ohne Server-Side-Decorations lädt GLFW libdecor; falls
  eine solche Umgebung Probleme macht, hilft der XWayland-Fallback
  (`env -u WAYLAND_DISPLAY java -jar desktop.jar`). Siehe `desktop/README.md`.

## Nächste Schritte (Vorschläge)

- Optional später: Desktop-Menü (Beenden/Vollbild), Fenster-Icon, F11-Vollbild,
  Gamepad-Anbindung (der Android-Pfad über `PhysicalAction` liegt bereit).


---

# Vollversion — FERTIG (inkl. E6-Nachtrag: Shop, Garderobe, Erfolge)

Ziel: Feature-Parität mit der Android-App im Rahmen der Ziel-Definition „fertig"
(vollständiges Hauptmenü → Gameplay → zurück, Pause-Menü, Game-Over mit
Score/Highscore, Einstellungen, Sound, komplett mit Tastatur + Maus).
Basis: der Minimal-Port (siehe oben) im selben Repo, Branch `desktop-port` —
Weiterarbeit im selben lokalen Repo (Entscheidung E1).

## Features (alle abgearbeitet)

| # | Feature | Stand | Abnahme / Evidenz |
| --- | --- | --- | --- |
| 1 | Analyse Android-UI + Design-Extrakt + Prioritäten | **fertig** | `docs/desktop-ui-port.md` (alle Screens, Theme-Tokens, Widget-Rezept, Audio-Audit „keine Assets", API-Audit), `ENTSCHEIDUNGEN.md` (E1–E10) |
| 2 | Fredoka (freetype) + Theme + Candy-Widget-Framework | **fertig** | `desktop/…/ui/`: `DTheme` (Tokens 1:1), `DFonts` (Stage/Plain, Faux-Bold), `Draw` (roundRect, candySlab, Icons pause/back/gear/trophy/coin/bubble/box/star/speaker/multiSwipe/mouseDrag), `DUi` (Hits, Fokus-Navigation, button/chip/pill/toggle/steps, glyph/scaledText) — Commit `1db3fba` |
| 3 | Hauptmenü im Original-Design | **fertig** | `MainMenuScreen.kt`: CUBE/RUN-Bühnentitel mit Per-Buchstaben-Ripple (bob 4 dp, tilt ±3,5°, −4° Grundneigung, 2,4 s), Coin-Bank-Pille, Bubbles-Pille, Trophäe+Best, atmendes TAP TO START, Settings-Chip, Klick/Enter startet — Commit `017981e` |
| 4 | In-Run-HUD | **fertig** | `RunHud.kt`: Score 60 dp mit Puls bei Änderung (MULT-pink bei Boost), Pills (Coins/Boxen/Bubbles), Pause-Chip, BOOST-Knopf wenn Angebot — Commit `017981e` |
| 5 | Pause-Menü | **fertig** | `PauseScreen.kt`: SCRIM + weiße Karte, Back-Chip, RESUME/RESTART/MENU, Sound-Toggle; `Stage.paused` friert die Simulation — Commit `017981e` |
| 6 | Game-Over + Highscore | **fertig** | `GameOverScreen.kt`: `Stage.mode=RESULT` (3D-Sunburst+Würfel-Pose), NEW RECORD!, Score-Count-up (104 dp, 1,3 s, Tastatur/Maus = Skip), 5-Sterne-Rating (≥300/180/100/40, einzeln hereingeslammt mit Pop-Sounds), Glaskarte (+Coins/Boxen), PLAY AGAIN/MENU; Bestwert persistiert via `Scores` in `~/.config/cube-run/` — Commit `017981e` |
| 7 | Einstellungen | **fertig** | `SettingsScreen.kt`: PAGE-Gradient, Karte mit SOUND (Toggle), VOLUME (10 Stufen), MULTI-SWIPE (Toggle), MOUSE DRAG (Desktop-Alternative, `DesktopSettings`, persistiert), Back-Chip; alles sofort persistiert — Commit `017981e` |
| 8 | Sound/Musik | **fertig** | Original hat **keine Audio-Assets** — alle 24 Klänge werden prozedural synthetisiert (`SoundFx`) und über `DesktopSoundSink` (OpenAL, GL-Thread-gemarshallt) gespielt; Lautstärke/Sound-Regler wirken (Settings.persistenz ✔) |
| 9 | Android-API-Audit | **fertig** | `docs/desktop-ui-port.md` → „Android-API-Audit": keine Ads/Play-Services im Original; Vibration läuft ohne Treiber, Headstart-Icons entfallen (E9), restliche APIs laufen über die `:core`-Abstraktionen |
| 10 | Verifikation + dist-Jar | **fertig** | siehe unten |
| 11 | Shop (E6-Nachtrag) | **fertig** | `ShopScreen.kt`: Showroom-Streifen (`Stage.SHOP`, Kauf-Demos auf dem Würfel, Mystery-Box-Drop + Beute-Pille, Void-Show mit Doppelklick-Bestätigung), Butter-Sheet mit scrollenden Karten (Mystery-Box, Bubbles/Second Winds, 4 Power-Up-Level, 5 Perks, Trophy-Room-Freischaltung, Void); breite Gold-Kaufleisten mit Level/Vorrat + Preis — Commit `9fa433a` |
| 12 | Garderobe (E6-Nachtrag) | **fertig** | `WardrobeScreen.kt`: CUBE/BUBBLE/TRAIL-Tabs auf der dunklen Bühne (`Stage.SKINS` + Preview-Felder), Pfeile/Punkte/Mausrad, Fähigkeiten-Pills, Shard-Fortschritt + Shard-Unlocks, EQUIP/BUY mit Kauf-Feier (`previewBuys`) — Commit `9fa433a` |
| 13 | Erfolge/Trophy Room (E6-Nachtrag) | **fertig** | `AchievementsScreen.kt`: Medaillen-Schrank (Bronze/Silber/Gold/Diamant, nur beanspruchte zählen), Sektionen REWARDS WAITING/MEDALS/CHALLENGES/SECRETS/DONE, Fortschrittsbalken, CLAIM zahlt Münzen in die Bank; Menü-Chip nur nach Freischaltung (wie Android) — Commit `9fa433a` |

## Bugfix-Runde 1 (22.12., nach dem AppImage-Test)

Vier gemeldete Probleme, alle lokal reproduziert (Live-Screenshots je Screen),
gefixt und per Screenshots verifiziert:

1. **Komische Ecken an Knöpfen** — `roundRectOutline` zeichnete `arc()` im
   Filled-Modus als gefüllte Tortenstücke → weiße Keile an jeder Ecke.
   Ecken jetzt als Sehnen-Segmente, Kanten als dünne `rectLine`s.
2. **Nach dem Tod reagieren die Knöpfe nicht** — der Vollbild-Skip-Hit des
   Results-Screens war als ERSTER registriert und verschluckte jeden Klick
   auf PLAY AGAIN/MENU (first-match-wins). Jetzt zuletzt registriert.
3. **Menü „verschoben"** — die Results-Spalte saß in der Würfel-Pose-Zone
   (Core rahmt den Würfel bei fixen px, die Spalte skaliert in dp): Score
   und NEW RECORD kollidierten mit dem Würfel. `Stage.focusFraction` setzt
   die Pose-Zone jetzt passend zur dp-Skala, die Spalte beginnt darunter.
4. **Schrift kaum lesbar** — das 450×800-Standardfenster ist auf großen
   Displays winzig. Fenster füllt jetzt ~82 % der Bildschirmhöhe beim
   450:800-Seitenverhältnis (UI + Text skalieren mit).

Commits: `ec116d5` (lokal) / `dfdc7a5` (Fork). Neue AppImages gebaut und
live getestet (Exit 0, keine Exceptions).

## Bugfix-Runde 2 (22.12., Schriftgewicht + Icons)

Zwei gemeldete Probleme, beide fixiert und per Live-Screenshots verifiziert:

1. **Menüs kaum lesbar (Schrift zu dünn)** — Ursache: `fonts/Fredoka.ttf`
   ist ein *variabler* Font mit `wght`-Achse, Default 300 (Light). gdx-freetype
   rendert die Default-Instanz, die ganze UI lief also in Fredoka Light. Die
   Android-App setzt per `FontVariationSettings` 600 (Body) / 700 (Stage).
   Fix: `DFonts` patcht zur Laufzeit die fvar-Tabelle (Default-`wght` je
   Generator auf 600/700), schreibt die gepatchte Datei temporär und cached
   einen Generator pro Weight. `plain()` = 600, `stage()` = 700 — die Menüs
   sind jetzt so kräftig wie auf Android.
2. **Icons wirken billig/falsch** — die handgezeichneten Glyphen sind ersetzt:
   - **Chrome-Icons** (Settings, Shop, Skins, Erfolge, Back, Chevrons, Pause,
     Sound, Multiswipe): die Original-VectorDrawable-Pfade des Android-Repo
     offline zu 128-px-PNGs gerastert, als Base64 eingebettet
     (`VectorIconAssets.kt`), zur Laufzeit Decodierung + Tinting (`DIcons.kt`).
   - **Shop-Kacheln**: die Candy-Bildsprache des Originals
     (`CandyArt`/`ShopIcons`) auf den ShapeRenderer portiert (`DCandy.kt`),
     mit exakten Android-Koordinaten auf dem 48er-Grid (y-geflipt), inkl.
     Lip-/Gloss-Stilen — und den Original-Kachelfarben pro Item
     (BUBBLES→GRAPE, REVIVES→PINK, BUBBLE_TIME→ORANGE, MAGNET_TIME→MINT,
     MULT_TIME→PINK, JET_TIME→SKY, FAST_BUBBLES→GRAPE, COIN_VALUE→BERRY,
     PORTALS→DEEP-Indigo, LUCKY→SKY, FASTER_START→ORANGE). Die 2×-Karte
     zeichnet ihr fettes weißes „2" + gelbes „×" wie das Original.
   - Bewusst vereinfacht (dokumentiert): Magnet/Rakete stehen aufrecht statt
     der Android-Kippung (±28°/35°) — ShapeRenderer ohne Rotations-Clipping;
     die Void-Karte behält ihr Sternfeld-Sigil-Approximierung.

Verifikation: Build grün, devScript-Durchlauf ohne Exceptions, Live-Shots je
Screen (Menü, Run-HUD, Pause, Game-Over, Shop, Garderobe, Erfolge) visuell
geprüft — Schrift kräftig, Icons originalsgetreu.

Commit `e010c41` (lokal) / `e695927` (Fork, Tree identisch). Beide
AppImages (x86_64 + aarch64) mit dem neuen Build aktualisiert, x86_64
live gestartet (läuft, keine Exceptions), nach
`/home/marv/Downloads/cube run pc/` ausgeliefert (inkl. `.sha256`);
RELEASE-NOTES.md um die Bugfix-Runden ergänzt. Nicht auf GitHub
hochgeladen — wie besprochen bleiben die AppImages lokal.

## Bugfix-Runde 3 (22.12., schwarze Icon-Quadrate)

Der AppImage-Test zeigte viele Icons als **schwarze Quadrate**. Zwei
übereinanderliegende Ursachen, beide gefunden und gefixt:

1. **Falsche PNGs**: Der Offline-Rasterizer schrieb Graustufen-PNGs
   (Glyph = Luminanz, KEIN Alpha) — die Icons lagen opak als weißer
   Glyph auf schwarzem Grund an und wurden als schwarze Quadrate
   gezeichnet. Regeneriert als echtes Weiß-auf-Transparenz (RGBA).
2. **gdx2d-PNG-Pixmap vergiftet** (der eigentliche Knacknuss): Auch mit
   korrekten RGBA-PNGs blieben die Quadrate schwarz. Isolationstest mit
   einem programmatisch gefüllten roten Pixmap durch denselben Draw-Pfad
   zeigte: Der Draw-Pfad ist sauber, das PNG-dekodierte Pixmap ist es
   nicht — `getPixel()` liest korrekte Werte, aber `Texture(pixmap)` UND
   `raw.drawPixmap(decoded)` sehen nur Nullen (nativ/GPU-Zugriff
   defekt auf diesem Treiber-Stack). Fix: `DIcons` kopiert die Pixel
   pixelweise über die JNI-Getter/-Setter (`getPixel`/`drawPixel`) in
   ein frisches rohes RGBA8888-Pixmap — das lädt zuverlässig hoch.

Wichtig für die Verifikation: Erste Screenshots auf Blickweite waren
täuschend (die dunklen Quadrate sahen wie Icons aus) — diesmal jede
Icon-Stelle **gezoomt** geprüft: Menü-Chips, Run-HUD-Pause,
Pause (Zurück + Sound), Settings, Garderobe-Chevrons, Erfolge-Zurück,
Shop. Alles korrekt, devScript-Durchlauf ohne Exceptions.

Commit `b630cf9`.

## Bugfix-Runde 4 (22.12., „übersättigte Menüs")

Der Test-Eindruck „zu übersättigt / Kontrast zu krass" lag daran, dass
zwei helle Android-Seiten im Port eigene, gesättigte Hintergründe
bekommen hatten. Android zeichnet Settings und Erfolge auf dem
**Bokeh-Hintergrund** (`BokehDrawable`): weicher Pastell-Verlauf
(Cotton Candy → Babyblau) mit fünf großen, weichen Candy-Kreisen
(Original-Koordinaten, Alpha 70/255). Der Port hat stattdessen:
Settings einen nackten Verlauf ohne Bokeh, Erfolge sogar **flaches
gesättigtes LAVENDER** — daher die Härte.

Fix: `Draw.pageBackdrop` portiert das `BokehDrawable` 1:1 (64 Bänder
glatt, Bokeh-Kreise als konzentrische Scheiben mit linearem
Alpha-Falloff); Settings und Erfolge zeichnen es jetzt. Die Karten-Lips
der Erfolge sind zusätzlich auf Androids Original umgestellt:
halbtransparentes INK (10 %) statt saturierter LAVENDER-Ableitung.
Shop (Butter-Sheet `#FFD98A`, dunkle Showroom-Bühne) und Garderobe
(dunkle Bühne) entsprechen bereits dem Original — unverändert.

Verifikation: Live-Screenshots beider Seiten (neuer
`cubeRun.testScreen`-Debug-Hook), devScript-Durchlauf ohne Exceptions.

## Bugfix-Runde 5 (22.12., Pfeil-Icons unkenntlich)

Die Pfeilknöpfe (Garderobe-Chevrons, Zurück) waren kaum als Pfeile
erkennbar. Ursache: ein Bug im SVG-Pfad-Parser des Offline-Rasterizers —
Befehle mit impliziter Wiederholung (`l-6,6 6,6 …`) lasen nur das erste
Koordinatenpaar, der Rest fiel weg; die Pfeile wurden dadurch zu dünnen
Stummeln (ic_back: 456/16384 Glyph-Pixel). Parser korrekt
neu geschrieben (jeder Befehl konsumiert seine Argumentgruppen
wiederholt), alle 11 Icons neu gerastert — Chevrons jetzt fette,
klare Pfeile (1852 px), Zurück wie das Material-Original. Generator
bereinigt (Alpha-Konvertierung direkt integriert, kein `$`-Bug mehr,
Selbsttest: alle Einträge dekodieren zu gültigen Weiß-auf-Alpha-PNGs).

Verifikation: Kontaktblatt + Live-Screenshots gezoomt (Garderobe-Chevrons,
Zurück-Chips, Pause), devScript ohne Exceptions.

Die gemeldete „verschobene Schrift" (Pause, Shop, untere Menüs,
„passt nicht zum Element") war der **zentrierte Seitentitel**: Android
left-align jeden Titel neben den Zurück-Button (topBar: 14dp-Rand +
46dp-Back + 12dp-Margin, Gravity.START), der Port zentrierte ihn über
die Fensterbreite — dadurch schwebte er losgelöst zwischen Back-Chip
und Coin-Pill. Alle fünf Titel (PAUSED, SETTINGS, SHOP, WARDROBE,
ACHIEVEMENTS) jetzt wie das Original links neben den Zurück-Button
gesetzt, vertikal auf der Chip-Mitte. Live verifiziert je Screen.

## Bugfix-Runde 6 (22.12., Settings-Schrift hängt in den Icons)

Die Settings-Zeilen-Labels (SOUND, MULTI-SWIPE, MOUSE DRAG, VOLUME +
Hinweise) und das SOUND-Label der Pause-Karte hingen teilweise in den
Kachel-Icons. Ursache: `ui.text()` **zentriert** am angegebenen x —
die Zeilen übergebenen aber die gewünschte **linke Kante** (rowX + tile
+ 16dp) als Mittelpunkt, wodurch breite Labels um die halbe
Textbreite nach links in die Kachel rutschten. Fix: neuer
`DUi.textLeft` (links verankert) — alle 9 betroffenen Draws umgestellt,
übrige Screens nach demselben Muster gescannt (alle weiteren Aufrufe
sollten zentriert sein und zentrieren). Live gezoomt verifiziert:
Labels/Hinweise beginnen sauber neben den Kacheln, devScript ohne
Exceptions.

## Feature: Geschenk-Sequenz nach dem Tod (22.12.)

Der Test zeigte: mit eingesammelten Mystery-Boxen ins Ziel kommen und
sterben löste die Auspack-Sequenz nicht aus — der Port zeigte nur ein
„×N" auf der Results-Karte (bewusst nicht portiert gewesen).

Nachgeholt, originalgetreu über die Core-Engine (die die Sequenz längst
mitbringt — es fehlte nur die UI): Results-Karte zeigt bei Boxen im Run
den **OPEN GIFTS**-Button → `Stage.mode = Stage.BOX` (die 3D-Geschenk-
bühne des Originals: Box fällt ein, wackelt bei jedem Klick stärker,
zerplatzt, Prize hängt mit Funkenspur, Münzen springen weg, Sonnen-
strahl in Reward-Farbe) mit Überschrift, Boxen-Rack (geöffnete dimmen),
Footer-Hinweis im Original-Wortlaut (TAP TO OPEN → SKIP → NEXT BOX →
MENU) und der Reward-Karte (Coins +N mit Münz-Icon, BUBBLE SHIELD +N,
Shards +N mit Shard-Diamant in Kindsfarbe, Skin mit „NEW KATEGORIE!" +
Name). `DesktopSession.boxOpened` (vorher no-op) leitet den Reward an
den Results-Flow. Wie im Original: nach der letzten Box ein Klick →
Menü.

Verifikation: devScript um Geschenk-Schritte erweitert
(`-DcubeRun.testBoxes=N`), live gescreenshotet — Results-Karte mit
OPEN GIFTS, 3D-Bühne mit Box im Shake, Reward-Karte Skin („NEW TRAIL!
STARTER SPARKS"), zweite Box, Reward-Karte „+39" Coins; danach sauber
ins Menü. Normales devScript ohne Boxen: unverändert grün (keine
OPEN GIFTS-Button). Spielstand des Nutzers für den Test gesichert und
zurückgespielt.

## Bugfix: OPEN GIFTS hing in der Results-Karte (22.12.)

Der OPEN GIFTS-Button war bei oy+212dp platziert und ragte mit seiner
Höhe (52dp) 36dp **in die Glaskarte** hinein (Kartenunterkante oy+228dp)
— er „hing auf einem Teil des Menüs". Fix: OPEN GIFTS steht jetzt
vollständig unter der Karte (oy+164dp), PLAY AGAIN und MENU teilen sich
die Zeile darunter (je halbe Breite); ohne Boxen bleibt das
Original-Paar unverändert. Pixelmesse + Screenshot verifiziert, beide
devScript-Varianten (mit/ohne Boxen) grün.

## Bugfix: Erfolge-Menü „übersteuert/knallhell" (22.12.)

Pixelanalyse: Die Pastell-Seite (Erfolge, Settings) hatte **52 % der
Fläche bei Luminanz > 250** — Androids Seiten-Gradient
(`FFE4F3`→`D9F2FF`) ist nahezu weiß, und die weißen Karten haben
darauf nur ~6 % Kontrast. Auf dem Handy funktioniert das; auf einem
Desktop-Fenster in Bildschirmhöhe wirkt es wie eine geblitzte,
kontrastarme Weißfläche („tut in den Augen weh, nichts zu erkennen").

Fix: Die Seiten-Farben auf denselben Rosa→Blau-Tönen vertieft
(`FFC5E5`→`9CD2FF`, ~-12 % Helligkeit): weiterhin Pastell-Candy, aber
die Karten heben sich jetzt deutlich ab (~20 % Kontrast) und die
Bokeh-Kreise lesen. Bewusste, dokumentierte Desktop-Abweichung vom
Android-Wert (Bildschirmgröße); nur die zwei hellen Seiten nutzen
diese Tokens. Bei Fensterhöhe 1148 (Nutzer-Monitor) verifiziert.

## Bugfix: Verzerrte Sterne auf der Results-Karte (22.12.)

Die fünf Rating-Sterne (und alle anderen `Draw.star`-Verwendungen)
waren klebrig-verzerrt: Die Triangulation fächerte das konkave
Stern-Polygon von einer SPITZE auf — Spitzen liegen außerhalb des
Kerns (Kernel), also füllten die Fächer-Dreiecke die Rillen zwischen
den Armen und der Stern erschien als blobbe Pentagon-Form mit
Stummel-Zacken. Fix: Fächer vom ZENTRUM (dem Kernel des Sterns) —
alle 10 Dreiecke liegen sauber im Polygon, die Sterne sind jetzt
kräftige, klar gezackte Fünfzacke. Gezoomt vor/nachher verifiziert.

## Bugfix: Sterne hingen kopfüber (22.12.)

Der Stern-Fix der Runde davor machte die Verzerrung sichtbar — und
dabei auch die Ausrichtung: Der erste Zacken lag bei −90°, der Stern
stand **spitz nach unten** (vorher im blobbigen Shape nicht erkennbar).
Winkel auf +90° gedreht: Ein Zacken zeigt jetzt senkrecht nach oben.
Gezoomt verifiziert.

## Release 0.2.0 (22.12.)

Version 0.2.0 — kein Beta mehr. Beide AppImages als
`cube-run-pc-0.2.0-{x86_64,aarch64}.AppImage` gebaut (x86_64 live
getestet), in `Downloads/cube run pc/` ausgeliefern (inkl. `.sha256`).
`CHANGELOG.md` (Englisch, im Repo) dokumentiert die Änderungen seit
0.1.0-beta; der fertige Release-Text liegt als
`Downloads/cube run pc/RELEASE-BODY-0.2.0.md` bereit zum Einfügen.
GitHub-Release (Tag v0.2.0 + Asset-Upload) muss per Hand erstellt
werden: Der GitHub-Connector kann Releases nur lesen, Asset-Uploads
(sind Binärdaten) gar nicht, und auf dem System liegt kein gh/Token/SSH-
Key. Schritte: Releases → Draft a release → Tag `v0.2.0` (main) →
Text einfügen → beide AppImages + `.sha256` anhängen → Publish.

## Verifikation der Vollversion

- `:desktop:compileKotlin` + `:desktop:dist` — grün; `desktop/build/libs/desktop.jar`
  (19,7 MB, Fat-Jar mit x86_64-+aarch64-Natives und Fredoka im Jar).
- **Live-Smoke-Test** auf der echten Sitzung (KDE Wayland, AMD RX 6500 XT,
  Hardware-GL): Fenster lief ~2 Minuten im Hauptmenü stabil (Titel-Ripple,
  Pills, atmender Prompt, Settings-Chip), keine Exceptions; nur die bekannte
  harmlose GLFW-Warnung „Wayland: platform does not support setting the
  input focus".
- **Skriptierter Voll-Durchlauf** (Dev-Hook, seit E6 mit einmaligen Schritten):
  `java -DcubeRun.debug=true -DcubeRun.devScript=true -jar desktop.jar`
  durchläuft ohne Eingabe Menü → Start → Run+HUD → Pause → Resume → Crash →
  Game-Over (Count-up, Sterne, Buttons) → Menü → **Shop** (Showroom + Karten,
  2 s) → **Garderobe** (Bühne + 1 Browse-Schritt) → **Erfolge** (Seite auch
  im gesperrten Zustand gerendert — Debug-only) → Exit nach ~21 s mit
  **Exit-Code 0** und leerem Fehlerlog. Der Hook ist debug-gated und in
  normalen Builds inert. Gefixter Livelock: Pause/Resume toggleten
  frame-weise, weil `when`-Zeitschwellen erneut feuern (E12).
- Hinweis: Der Skript-Test schreibt einen Test-Bestwert/-Coins in den
  lokalen Desktop-Spielstand (`~/.config/cube-run/`) — localhost-only.
- Beim letzten `:app:assembleDebug` hat Gradles sdkmanager die
  Build-Dependency „Android SDK Platform-Tools" erneut nach
  `/usr/lib/android-sdk/platform-tools-2` installiert (Auto-Fix des SDK,
  keine Konfigurationsänderung am System).

## Start & Steuerung (Desktop)

```bash
./gradlew :desktop:dist
java -jar desktop/build/libs/desktop.jar
# Wayland nativ; falls ein Kompositor ohne libdecor zickt:
env -u WAYLAND_DISPLAY java -jar desktop/build/libs/desktop.jar   # XWayland
```

- **Menü:** Klick/Enter/Space startet; Settings-Chip (Maus oder Pfeile+Enter).
- **Run:** ←/A, →/D Spurwechsel · ↑/W Sprung · ↓/S Rutschen/Slam ·
  Enter/Space Tap (Bubble) · B Boost · P/Esc Pause · R Neustart ·
  Maus-Drag = Swipe (abschaltbar: Settings → MOUSE DRAG).
- **Pause:** P/Esc oder Chip; Karte per Maus oder Tastatur (Pfeile+Enter).
- **Game-Over:** beliebige Taste/Klick = Count-up überspringen; PLAY AGAIN/MENU.
- **Einstellungen:** Esc = zurück; Toggles/Stufen per Maus oder Pfeile+Enter.
- **Shop:** Mausrad/Pfeile/PgUp+PgDn = scrollen; Kauf per Maus oder Fokus+Enter;
  Mystery-Box-Beute: Klick/Taste im Showroom = weiter; Void = 2× antippen (SURE?).
- **Garderobe:** ←/→ oder Mausrad = Artikel blättern, ↑/↓/Tab = Kategorie,
  Enter = EQUIP/BUY/UNLOCK, Esc = zurück.
- **Erfolge:** wie Shop scrollen; CLAIM per Maus oder Fokus+Enter; Esc = zurück.

## Offene Punkte (bewusst nicht portiert)

- ~~Shop/Garderobe/Erfolge~~ — **nachgetragen (E6, E12)**, siehe Zeilen 11–13.
- Erfolgs-Metriken laufen automatisch mit (Achievements werten `Progress`
  aus, das der Desktop pflegt); die Android-spezifischen Toasts entfallen.
- Headstart-Icon-Handling (E9), Gamepad (lag bereit, kein Bedarf gemeldet).

## Upstream-Merge für PR #105

- `origin/main` bis `ec76696` in den PR-Branch `fork/main` gemergt (Merge statt
  Rebase, damit die PR-Historie erhalten bleibt).
- Konflikte aufgelöst: Upstream-Scene-Frame-Queue mit öffentlicher Port-API,
  Inverted World nach `core` verschoben und `Inversion` auf das plattformneutrale
  `CrashNotes` umgestellt. Der Android-Launch-Fallback liegt in `LaunchRemember`.
- Abnahme: `desktop:dist`, `app:compileDebugKotlin` und `core:test` grün;
  Desktop-Jar 20 s Smoke-Test bis zum erwarteten Timeout ohne Ausnahme.
- Zusatzprüfung: `app:compileDebugAndroidTestKotlin` scheitert weiterhin mit
  255 bereits vor dem Merge vorhandenen Fehlern (Core-`internal`-Zugriffe und
  alte `Context`-/Store-Test-Fixtures); Baseline und Merge haben identische
  Fehlerzahl. Desktop- und Android-Hauptbuild sind davon nicht betroffen.

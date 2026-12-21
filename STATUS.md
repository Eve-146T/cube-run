# Desktop-Port: Status

**Stand:** 21.12.2026 · Branch `desktop-port` · GPL v3 (unverändert)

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
   - `DesktopHud` — dezentes Text-Overlay (Score, Best, Coins, Statuszeile,
     Steuerungs-Hinweis) als Ersatz für die Android-View-HUD. **Bewusst
     minimal:** Menü, Shop, Garderobe und Erfolge bleiben Android-only
   (nach Nutzervotum: „Minimal: Spiel + Overlay").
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

## Bekannte Grenzen (beabsichtigt, minimaler Port)

- Shop, Garderobe, Erfolge, Einstellungs- und Menü-Seiten existieren nur auf
  Android (native Android-Views). Der Desktop startet direkt ins laufende
  Spiel („click/space to run"), Spielstand/Wallet/Bestwert laufen synchron.
- Achievements/Erfolgs-Metriken werden auf dem Desktop nicht mitgeschrieben
  (`DesktopSession` implementiert nur die sichtbare Spiellogik).
- Unter KDE/KWin (Wayland, Server-Side-Decorations) läuft der Port stabil.
  Auf Kompositoren ohne Server-Side-Decorations lädt GLFW libdecor; falls
  eine solche Umgebung Probleme macht, hilft der XWayland-Fallback
  (`env -u WAYLAND_DISPLAY java -jar desktop.jar`). Siehe `desktop/README.md`.

## Nächste Schritte (Vorschläge)

- Optional später: Desktop-Menü (Beenden/Vollbild), Fenster-Icon, F11-Vollbild,
  Gamepad-Anbindung (der Android-Pfad über `PhysicalAction` liegt bereit).

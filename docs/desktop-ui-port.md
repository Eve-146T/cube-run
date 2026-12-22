# Desktop-UI-Port — Analyse & Umsetzungsplan

Analyse des Android-UI-Codes (`app/src/main/kotlin/cube/run/ui/`, ~48 Dateien)
als Vorlage für die Desktop-Vollversion. Ziel: Es soll sich wie Cube Run
anfühlen — Farben, Layout-Logik und Widget-Look kommen aus dem Original.

## Screens & Features des Originals (vollständiger Bestand)

| Screen / Feature | Android-Klasse | Desktop-Scope |
| --- | --- | --- |
| Hauptmenü | `MainMenu` | **P1 — Vollversion** |
| In-Run-HUD (Score, Coins, Boxen, Blasen, Pause-Chip, BOOST) | `Hud` | **P1 — Vollversion** |
| Pause-Karte (Resume/Restart/Menu + Sound-Toggle) | `PauseSheet` | **P1 — Vollversion** |
| Run-Over (Ergebnisse, Sterne, Münzen, Shards, Mystery-Boxen) | `RunOverFlow` | **P1 — Vollversion** (Box-Öffnungs-Zeremonie P3) |
| Einstellungen (Sound, Volume, Haptik, Multi-Swipe) | `SettingsView`, `SettingsControls` | **P1 — Vollversion** (Haptik entfällt am Desktop) |
| Shop / Garderobe / Erfolge / Sections / Sprache / Update-Notizen | `ShopView`, `WardrobeView`, … | **Nicht im Scope** (Ziel-Definition „fertig"; Wallet/Bubbles laufen im Hintergrund weiter synchron) |
| Feier-Effekte (Konfetti) | `CelebrationView` | **P2** bei NEW BEST (vereinfacht) |

## Design-Extrakt aus dem Original-Code

### Theme-Tokens (`Theme.kt`)
- Flächen: `PAGE_TOP #FFE4F3`, `PAGE_BOTTOM #D9F2FF`, `CARD #FFFFFF`, `CARD_ALT #F4F0FF`,
  `SETTINGS_BLUE #D9F2FF`, `SCRIM #99140B3A` (Pause dimmt den laufenden 3D-Run)
- Ink: `#2B1F5E` (INK), `#5B4F8F` (SOFT), `#8F87B8` (MUTED)
- Candy: PINK `#FF4FA3`, BERRY `#FF3B6B`, ORANGE `#FF8A3D`, YELLOW `#FFD23F`,
  GOLD `#FFB800`, LIME `#7BE041`, MINT `#2EE6A6`, SKY `#3EC6FF`, CYAN `#22D3EE`,
  GRAPE `#9B5CFF`, LAVENDER `#C9B3FF`
- Konzeptfarben: COIN=GOLD, BUBBLE=CYAN, BOX=GRAPE, MULT=PINK, PLAY=MINT, RECORD=YELLOW

### Widget-Rezept (`Widgets.kt` CandyPainter)
- Chunkiger Slab mit **dunkler Lippe** darunter (`darken(color, 0.32)`), Radius ~Button,
  weicher **Glanz** oben (`lighten(color, 0.6)` α110, obere ~42 % der Fläche),
  **Druck** = Fläche wird auf die Lippe gedrückt (Squash + Feder zurück).
- `onColor(bg)`: Luminanz > 0.62 → INK, sonst WHITE (Button-Labels).

### Hauptmenü (`MainMenu.kt`)
- Logo: „CUBE" (weiß) über „RUN" (YELLOW), 62 sp, je Buchstabe ein View mit
  **Ripple**: `sin(t + i*0.75)·4dp` Bob + `±3,5°` Tilt, Periode 2,4 s; Logo −4° rotiert;
  enge Laufweite (−6dp); Stroke 7 (Ink-Umrandung).
- Bestwert-Reihe: Trophäe (38 dp) + Zahl (30 sp), nur wenn best > 0.
- Coin-Bank-Pille oben rechts (14dp Rand/40dp oben), Blasen-Pille oben links (nur >0).
- „TAP TO START" 22 sp weiß/Stroke 3, tracking 0.12, **Atmen** (Scale 0.55→1, 750 ms),
  mittig — **jeder Tipp startet**.
- Chips unten: links Settings (SETTINGS_BLUE/INK 58×62dp), rechts Erfolge/Garderobe/Shop.
- Pop-in gestaffelt (Logo→Best→Bank→Bubbles→Prompt→Chips).

### In-Run-HUD (`Hud.kt`)
- Score 60 sp Stage-Text oben Mitte, **Pulse 1.14** bei Änderung; bei 2×-Boost pink (MULT).
- Darunter Pillen: Coin-Haul (weiß, INK-Text), Boxen (LAVENDER), Blasen (CYAN hell).
- Pause-Chip oben rechts (48×52dp, WHITE/INK). BOOST-Knopf nur im Boost-Fenster (B = gleiche Aktion).

### Pause (`PauseSheet.kt`)
- Karte über **SCRIM** (der Run bleibt sichtbar, gedimmt); Header: Back-Chip + „PAUSED"
  (24sp INK, w700, tracking 0.06); **RESUME** (PLAY/MINT), **RESTART** (SKY), **MENU**
  (LAVENDER) als Big-Buttons (12dp Abstand); Divider; Sound-Toggle (SKY) + Haptik (entfällt am Desktop).

### Run-Over (`RunOverFlow.kt`)
- 3D: `Stage.mode = RESULT` — der Würfel thront oben, **Sunburst** dahinter
  (`resultHue`: 48° bei Rekord, sonst nach Sterne-Rating 330/265/200/160/28; `resultRecord`).
- „NEW RECORD!" 30 sp YELLOW (nur Rekord), Score zählt 0→Score hoch (104 sp, Stroke 11,
  1300 ms), Sterne (5er-Rating: 300/180/100/40) **slammen** einzeln rein (2,4→1, Pop-Sound
  mit Pitch 1+i·0.15), Glas-Karte (Radius 26, weiß α34, Stroke 1.5 weiß-α80) mit
  Sterne, Divider, Coins-Cell (GOLD, zählt hoch), Shards-Pills; Tipp unten „TAP FOR THE MENU".
- Danach: Mystery-Box-Seite (nur wenn Boxen) → Hauptmenü.

### Einstellungen (`SettingsView.kt`)
- Sound-Toggle (SKY-Tile), VolumeSteps (1–10, Schiebepresse aktiviert Sound mit),
  Haptik-Toggle (am Desktop entfällt), Multi-Swipe-Toggle (CYAN), Dev-/Debug-Karten
  (nur devMode; entfällt). Startspeed („Even faster starts") lebt im Shop-Upgrade.

## Audio-Bestand des Originals

**Keine Audio-Assets.** Alle Effekte werden in `core/SoundFx.kt` prozedural
synthetisiert (WAVs: tap, blip, pop, place, perfect, combo, success, fail, whoosh,
boom, coin, rise, slide, fanfare, drain, bell, moonjump, moonland, flyby, stardust,
hum, bubble_ready, buy) — am Desktop bereits über OpenAL (`DesktopSoundSink`)
aktiv. Musik existiert im Original nicht; „hum" ist der Ambient-Loop der Welt Outer Space.

## Android-API-Audit (Desktop-Ersatz)

| API | Befund | Desktop-Regel |
| --- | --- | --- |
| Ads / Play-Services / Billing | **nicht vorhanden** (Audit über Quelltext + Gradle leer) | entfällt |
| Vibration | `Haptics` → `HapticsDriver` | kein Treiber → sauber no-op (bereits umgesetzt) |
| Splash-Handoff (Android 12) | `LaunchThemes`, `rememberLaunchAppearance` | Android-only, irrelevant |
| Headstart/BOOST | HUD-Knopf → `Stage.boostRequests` | Desktop: BOOST-Knopf im HUD + Taste B |
| SharedPreferences | `KeyValueStore`-Seam | bereits `FileStores` (~/.config/cube-run) |

## Prioritäten (Abarbeitung)

1. **feat(desktop-ui)**: Fredoka (freetype) + Theme + Candy-Widget-Framework (Zeichnen, Fokus-Navigation, Maus)
2. **feat(main-menu)**: Logo (inkl. Ripple), Best+Trophäe, Coin-Bank, TAP TO START (atmend, Klick/Space startet), Settings-Chip
3. **feat(hud)**: Score/Pillen/Pause-Chip/BOOST im Original-Stil
4. **feat(pause)**: SCRIM + Karte (RESUME/RESTART/MENU + Sound-Toggle), ESC/P/Back-Chip
5. **feat(game-over)**: 3D-RESULT-Bühne + Score-Count-up + Sterne + Glaskarte + PLAY AGAIN/MENU
6. **feat(settings)**: Sound, Volume, Multi-Swipe, Maus-Drag-Alternative; Back-Chip
7. **feat(android-apis)**: Audit-Doku (oben) umsetzen/verifizieren
8. **final**: dist-Jar (inkl. Font), Smoke-Tests, Startanleitung

Abnahme je Feature: `:desktop:compileKotlin` grün, Jar startet in den jeweiligen
Screen, Steuerung per Tastatur **und** Maus, vorherige Screens ohne Regression.

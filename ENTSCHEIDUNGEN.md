# ENTSCHEIDUNGEN — Desktop-Vollversion

Autopilot-Modus: alle Entscheidungen werden hier dokumentiert, keine Rückfragen.

## E1 — Weiter im bestehenden Repo (kein Re-Klon)
Der „frühere Port-Versuch" ist der eigene Stand im selben lokalen Repo
(Branch `desktop-port`, Commits `cb6fea2`, `e8075d0`, `7443601`): Core-Modul-Extraktion,
LWJGL3-Desktop-Host, Tastatur/Maus-Mapping, persistente Scores/Wallet — **alles
wiederverwendbar** (`:core`, `DesktopKeys`, `DesktopSession`, `DesktopSoundSink`,
`FileStores`, `:desktop`-Modul). Neu entsteht nur die UI-Schicht; das Text-Overlay
(`DesktopHud`) wird durch die Candy-UI ersetzt. Kein Remote, kein Push.

## E2 — UI-Sprache Englisch
Die Basisstrings des Originals sind Englisch (`values/`), Deutsch ist Übersetzung.
Desktop-UI erhält die englischen Original-Texte (TAP TO START, PAUSED, RESUME …) —
„fühlt sich wie Cube Run an".

## E3 — Rendering: Custom Immediate-UI auf SpriteBatch + ShapeRenderer
Kein Scene2D: die Candy-Optik (Lippen, Glanz, Strokes, Ripple-Anim) ist mit einem
schmalen Eigenbau (Ziel < 2000 Zeilen) näher am Original als Scene2D-Skins. Gezeichnet
wird über dem laufenden 3D-Bild (wie Android die Views über die Surface legt).

## E4 — Fredoka über gdx-freetype, Faux-Bold statt Variable-Font-Weight
`Fredoka.ttf` (OFL) ist im Original eine Variable-Font (wght 300–700 via
`setFontVariationSettings`). gdx-freetype bietet keine Variation-Achsen →
Default-Instanz; „bold"-Look über Outline-Trick (`borderWidth` in Füllfarbe) und die
sowieso vorhandenen Ink-Strokes. Der Font wird ins `:desktop`-Jar gepackt
(`resources/fonts/`, `Gdx.files.classpath`), so bleibt das Jar autark.

## E5 — Icons selbst gezeichnet im Candy-Stil
Die Android-Icons sind VectorDrawables (XML-Pfade). Desktop: geometrische Nachbauten
(gear glyph set) — pause bars, back arrow, gear, trophy, coin, bubble, box, star,
speaker — mit ShapeRenderer, passend zur Palette. Kein Nachbau der XML-Pfade.

## E6 — Shop/Garderobe/Erfolge nicht im Scope
Ziel-Definition „fertig" grenzt den Umfang ein (Menü → Gameplay → zurück, Pause,
Game-Over, Einstellungen, Sound, Tastatur+Maus). Wallet/Bubbles/Boxen zählen weiter
(synchron via `Progress`), aber ohne Shop-UI. In `STATUS.md` als „nicht portiert" geführt.

## E7 — Desktop-Game-Over mit PLAY AGAIN + MENU
Android läuft nach den Ergebnissen ins Menü (Restart kommt über die Pause-Karte).
Desktop bekommt beide Buttons direkt (desktop-gerecht), Mystery-Box-Öffnungs-Zeremonie
entfällt (Boxen werden als Stat gezeigt).

## E8 — Maus-Gesten abschaltbar (Desktop-Setting)
„Maus-Drag als Swipe" bekommt einen eigenen Toggle (Desktop-lokal in
`~/.config/cube-run/desktop.properties`); aus = Drag-Gesten werden gefiltert,
Taps/Klicks laufen weiter.

## E9 — Haptik-UI entfällt
Vibration existiert am Desktop nicht; der Pause-Toggle für Haptik wird nicht gezeigt
(kein toter Schalter). Der `HapticsDriver`-Seam bleibt unverändert (no-op).

## E10 —dp-Skalierung
Basisdesign 450×800 px (Hochformat); `dp(v) = v · min(w/450, h/800)`-Skala, so bleiben
Proportionen bei freier Fenstergröße stabil.

## E11 — Verifikation ohne Eingabe: dev-Skript-Hook (22.12.2026)

**Frage:** Wie verifiziert man den kompletten UI-Flow (Menü → Run → Pause →
Game-Over), wenn niemand Eingaben macht?

**Entscheidung:** Debug-gated Skript-Hook in `DesktopGame`
(`-DcubeRun.debug=true -DcubeRun.devScript=true`): startet nach 1 s den Run,
pausiert bei 3,2 s, resumt bei 5,2 s, löst bei 7 s `Stage.endRun` aus
(das im Original existierende Dev-Tool „END RUN from the pause card") und
beendet nach 17 s sauber. Damit läuft jeder Screen-Render-Pfad einmal live;
Abnahme = Exit-Code 0 + leeres Fehlerlog.

**Alternativen:** Android-Test-Bots sind Instrumentation-only (kein Desktop-
Fahren möglich); Headless-GL ist unter LWJGL3 nicht praktikabel (freetype/
GL-Abhängigkeiten). Eingabefernsteuerung (ydotool/xdotool) unter Wayland
nicht verfügbar.

**Trades:** Produktionscode enthält ~15 Zeilen Test-Hook — inert ohne
Debug-Flag, folgt der bestehenden Dev-Tool-Konvention des Repos.

## E12 — E6 doch portiert: Shop, Garderobe, Erfolge (22.12.2026)

**Frage:** E6 hatte Shop/Garderobe/Erfolge aus dem Scope genommen. Nachtrag:
vollständige Portierung auf das Immediate-Mode-Kit.

**Entscheidung:** Alle drei Flächen wie im Original — die 3D-Bühnen kommen
aus dem Core (`Stage.SHOP` mit `shopProgress`/`demoRequests`/`shopGift*`,
`Stage.SKINS` mit `previewCat/Skin/Bubble/Trail` + `previewKicks/Buys`),
die Daten aus `Progress`/`Wardrobe`/`Achievements` (alles UI-frei im Core).

**Desktop-Abweichungen (bewusst):**
- Void-Kauf: Doppelklick-Bestätigung („SURE?" für 2 s) statt Androids
  Confirm-Sheet; Münz-Ursprung für die Void-Show = Bank-Pillen-Position.
- Vorrats-Racks (Bubbles/Second Winds) als Segment-Leiste in der breiten
  Kaufleiste statt Icon-Reihe; Level- und Vorrats-Karten teilen damit eine
  Geometrie.
- Erfolgs-Karte „Achievement vorschlagen" (externer Link) entfällt.
- Fähigkeiten als farbige Pills statt individueller Icons.
- Zurück aus den Erfolgen führt immer ins Menü (Android kehrt ggf. in den
  Shop zurück, aus dem die Seite geöffnet wurde).
- Shop-Showroom-Strip folgt der Core-Kamera (`fractionForDp(171 dp)` =
  `171 px × Gdx.graphics.density`), nicht der UI-dp-Skala — sonst säße der
  Würfel außerhalb des Streifens bei verändertem Fenster.
- Mausrad: scrollt (Shop/Erfolge) bzw. blättert (Garderobe); Tastatur
  (Pfeile/PgUp/PgDn) parallel.

**Verifikations-Bug gefunden und gefixt:** Das Dev-Skript toggle-te
Pause/Resume im Frame-Takt (Livelock — `when` über reine Zeit-Schwellen
feuert jeden Frame erneut); Herzschlag-Debug (State pro Sekunde im Log)
fand es. Skript-Schritte sind jetzt einmalig (`scriptStep`), plus
Sicherheits-Exit bei 26 s.

## Upstream-Merge für PR #105

**Entscheidung:** Merge statt Rebase, damit die vorhandenen PR-Commits erhalten
bleiben. Bei Überschneidungen bleibt die Port-Version maßgeblich; neue
Upstream-Funktionen werden in die Port-Struktur übertragen. Die Inverted World
liegt daher in `core`, während Android-only Launch- und UI-Code im `app` bleibt.
Plattform-spezifische Upstream-Imports werden durch die vorhandenen Core-Seams
(`CrashNotes`, Stores, Sound/Haptik) ersetzt.

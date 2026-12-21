# Cube Run — Desktop (Linux)

Der komplette 3D-Endless-Runner als Linux-Desktop-Version, gebaut auf dem
plattformneutralen `:core`-Modul und libGDX' `lwjgl3`-Backend. Kein Android
nötig — einfach starten und laufen.

## Starten

```bash
./gradlew desktop:run          # direkt aus dem Checkout
# oder als fertiges Jar:
./gradlew desktop:dist
java -jar desktop/build/libs/desktop.jar
```

Voraussetzungen: JDK 17+ und eine OpenGL-3.2-fähige Grafikumgebung
(Hardware-Treiber oder Mesa). Sound läuft über OpenAL (`libopenal1`).

## Steuerung

| Taste / Geste | Aktion (identisch zur Touch-/Swipe-Steuerung) |
|---|---|
| ← / A | eine Spur nach links |
| → / D | eine Spur nach rechts |
| ↑ / W | springen |
| ↓ / S | rutschen — in der Luft: Slam |
| Enter / Leertaste | Tap: Run starten · Doppel-Tipp: Bubble-Schild aktivieren |
| P oder Esc | Pause / Weiter |
| B | Boost (im Boost-Fenster) |
| R | Neustart (auch nach Game Over) |
| Maus-Drag | Swipe-Ersatz (wie Finger-Wischen) |
| Maus-Klick | Tap |

Beim Game Over: `R` oder `Enter` startet den nächsten Run.

## Fenster & Spielstand

- Standardfenster 450×800 (Hochformat, wie das Spiel vertikal läuft), frei
  skalier- und maximierbar.
- Bestwert, Coin-Wallet und Einstellungen liegen in `~/.config/cube-run/`
  (`scores.properties`, `progress.properties`, `settings.properties`) und
  überleben Neustarts.
- Die Klangeffekte werden wie auf Android prozedural synthetisiert (WAV-Cache
  unter `$TMPDIR/cube-run/sfx`) — das Spiel braucht keine Assets.
- Einstellungen (`~/.config/cube-run/settings.properties`) lassen sich per
  Hand editieren (z. B. `volume`, `multi_swipe`, `start_speed`).

## Hinweise

- **Umfang:** Der Desktop-Port ist bewusst minimal: das laufende Spiel mit
  Score-Overlay, Pause, Boost, Boost-Startgeschwindigkeit aus den
  Einstellungen und persistentem Wallet. Menü, Shop, Garderobe und Erfolge
  sind Android-only (native Android-Views); der Desktop startet direkt ins
  Spiel.
- **Wayland:** Getestet und stabil unter KDE/KWin (Wayland, Hardware-GL).
  Auf Kompositoren ohne Server-Side-Decorations nutzt GLFW libdecor; falls
  das dort Probleme macht, starte unter XWayland:
  `env -u WAYLAND_DISPLAY java -jar desktop/build/libs/desktop.jar`.
- Verifiziert: KDE Wayland + AMD RX 6500 XT (Mesa 25.3, GL 4.6) — Start,
  Tastatur, Maus, Sound und persistente Bestwerte/Wallet.
- **Debug-Protokoll:** `-DcubeRun.debug=true` schaltet die
  Startzeit-Protokollierung (`LaunchTrace`) zu.

## Bauen & Testen (Entwicklung)

```bash
./gradlew :desktop:dist     # Fat-Jar mit LWJGL-Natives
./gradlew :core:test        # JVM-Unit-Tests des Spielkerns
./gradlew :app:assembleDebug  # Android-Regression (baut die APK weiter)
```

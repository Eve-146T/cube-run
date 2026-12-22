# Cube Run — Desktop (Linux)

The full 3D endless runner as a Linux desktop version, built on the
platform-neutral `:core` module and libGDX's `lwjgl3` backend. No Android
needed — just launch and play.

## Running

```bash
./gradlew desktop:run          # straight from the checkout
# or as a finished jar:
./gradlew desktop:dist
java -jar desktop/build/libs/desktop.jar
```

Requirements: JDK 17+ and an OpenGL 3.2-capable graphics environment
(hardware driver or Mesa). Sound runs through OpenAL (`libopenal1`).

## Controls

| Key / gesture | Action (identical to the touch/swipe controls) |
|---|---|
| ← / A | one lane to the left |
| → / D | one lane to the right |
| ↑ / W | jump |
| ↓ / S | slide — in mid-air: slam |
| Enter / Space | tap: start the run · double-tap: activate the bubble shield |
| P or Esc | pause / resume |
| B | boost (inside the boost window) |
| R | restart (also after game over) |
| Mouse drag | swipe substitute (like a finger swipe) |
| Mouse click | tap |

On game over: `R` or `Enter` starts the next run.

## Window & save data

- The default window fills about 82% of the screen height at the game's
  450:800 portrait aspect, freely resizable and maximizable.
- Best score, coin wallet and settings live in `~/.config/cube-run/`
  (`scores.properties`, `progress.properties`, `settings.properties`) and
  survive restarts.
- Sound effects are synthesized procedurally, like on Android (WAV cache
  under `$TMPDIR/cube-run/sfx`) — the game needs no audio assets.
- Settings (`~/.config/cube-run/settings.properties`) can be edited by
  hand (e.g. `volume`, `multi_swipe`, `start_speed`).

## Notes

- **Scope:** The desktop port is feature-complete with UI parity to the
  Android app: main menu, run, pause, game over with high scores and the
  mystery-box gift flow, settings, shop, wardrobe, achievements and sound —
  all playable with keyboard and mouse.
- **Wayland:** Tested and stable under KDE/KWin (Wayland, hardware GL).
  On compositors without server-side decorations GLFW uses libdecor; if
  that causes trouble, launch under XWayland:
  `env -u WAYLAND_DISPLAY java -jar desktop/build/libs/desktop.jar`.
- Verified: KDE Wayland + AMD RX 6500 XT (Mesa 25.3, GL 4.6) — launch,
  keyboard, mouse, sound and persistent best scores/wallet.
- **Debug log:** `-DcubeRun.debug=true` enables the startup timing log
  (`LaunchTrace`).

## Building & testing (development)

```bash
./gradlew :desktop:dist     # fat jar with the LWJGL natives
./gradlew :core:test        # JVM unit tests of the game core
./gradlew :app:assembleDebug  # Android regression (still builds the APK)
```

<img align="left" width="80" height="80"
src="fastlane/metadata/android/en-US/images/icon.png" alt="Cube Run">

# Cube Run PC

Endless runner but you are cube.

> [!TIP]
> Cube run is made using agentic engineering and vibe coded pull requests are welcome here! 
    
Latest AppImage: [GitHub releases](https://github.com/marv-in1/cube-run-pc/releases/).

## Screenshots

<p align="center">
  <img src="Bildschirmfoto_20261222_125822.png" width="50%" alt="Cube Run main menu">
</p>

## Gameplay

- Swipe to control your character
- You have to jump over some obstacles and slide under others.
- If you're a pro gamer you can press the headstart icon up to 5 times to start faster


## Desktop Version (Linux)

This fork additionally ports Cube Run as a Linux desktop version — the
platform-neutral game now lives in its own `:core` module, and the desktop
host (`:desktop`) runs on the libGDX LWJGL3 backend with mouse and keyboard
controls. The Android app remains unchanged and builds as before.

**Build & Run** (JDK 17+):

```bash
./gradlew desktop:run      # play straight from the checkout
./gradlew desktop:dist     # or as a jar: desktop/build/libs/desktop.jar
java -jar desktop/build/libs/desktop.jar
./gradlew :app:assembleDebug   # Android APK (unchanged)
```

**Controls** (keyboard and mouse, alongside the touch/swipe controls):

| Key / gesture                      | Action                                    |
| ---------------------------------- | ----------------------------------------- |
| `WASD` or arrow keys left/right    | switch one lane                           |
| `WASD` or arrow key up             | jump                                      |
| `WASD` or arrow key down           | slide — in mid-air: slam                  |
| `Enter` / `Space` / click          | start the run; double-tap: bubble shield  |
| `P` or `Esc`                       | pause / resume                            |
| `B`                                | boost                                     |
| `R`                                | restart                                   |
| Mouse drag                         | swipe substitute (like a finger swipe)    |

Best score, coin wallet and settings live under `~/.config/cube-run/`.
Details: [`desktop/README.md`](desktop/README.md); a change log overview:
[`STATUS.md`](STATUS.md).

## License

Cube Run is free software, licensed under the
[GNU General Public License v3.0](LICENSE). Built with [libGDX](https://libgdx.com/).

This fork keeps the original project under the same
[GPL v3](LICENSE) license. All credit for Cube Run — the game, its design and
its content — goes to the original authors,
[Eve-146T](https://github.com/Eve-146T) and the
[cube-run contributors](https://github.com/Eve-146T/cube-run/graphs/contributors);
the Linux desktop port in this fork is a derivative work under the same
license.

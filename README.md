<img align="left" width="80" height="80"
src="fastlane/metadata/android/en-US/images/icon.png" alt="Cube Run">

# Cube Run

Endless runner but you are cube.

> [!TIP]
> Cube run is made using agentic engineering and vibe coded pull requests are welcome here! 
    
Latest AppImage: [GitHub releases](https://github.com/marv-in1/cube-run-pc/releases).

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="22%" alt="Cube Run main menu in Candy Fields">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="22%" alt="Lollipops and a giant donut line the road in Candy Fields">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="22%" alt="Grab coins under the Neon City skyline">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="22%" alt="A long road through the crystal fields of Lava Caves">
</p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="22%" alt="A donut planet floats beside the glass road in Outer Space">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="22%" alt="Pick a bubble shield in the wardrobe">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="22%" alt="A bubble shield saves a run in Sunset Dunes">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="22%" alt="Roll past the ice castle in Frost Peaks">
</p>

## Gameplay

- Swipe to control your character
- You have to jump over some obstacles and slide under others.
- If you're a pro gamer you can press the headstart icon up to 5 times to start faster


## Desktop-Version (Linux)

Dieser Fork portiert Cube Run zusätzlich als Linux-Desktop-Version — das
plattformneutrale Spiel liegt jetzt im eigenen Modul `:core`, der Desktop-Host
(`:desktop`) läuft auf dem libGDX-LWJGL3-Backend mit Maus- und
Tastatursteuerung. Die Android-Fassung bleibt unverändert und baut wie gehabt.

**Bauen & Starten** (JDK 17+):

```bash
./gradlew desktop:run      # direkt aus dem Checkout spielen
./gradlew desktop:dist     # oder als Jar: desktop/build/libs/desktop.jar
java -jar desktop/build/libs/desktop.jar
./gradlew :app:assembleDebug   # Android-APK (unverändert)
```

**Steuerung** (Tastatur und Maus, parallel zur Touch-/Swipe-Steuerung):

| Taste / Geste                              | Aktion                                  |
| ------------------------------------------ | --------------------------------------- |
| `WASD` oder Pfeiltasten links/rechts       | eine Spur wechseln                      |
| `WASD` oder Pfeiltasten hoch               | springen                               |
| `WASD` oder Pfeiltasten runter             | rutschen — in der Luft: Slam            |
| `Enter` / `Leertaste` / Klick              | Run starten; Doppel-Tipp: Bubble-Schild  |
| `P` oder `Esc`                             | Pause / Weiter                          |
| `B`                                        | Boost                                    |
| `R`                                        | Neustart                                |
| Maus-Drag                                  | Swipe-Ersatz (wie Finger-Wischen)        |

Bestwert, Coin-Wallet und Einstellungen liegen unter `~/.config/cube-run/`.
Details: [`desktop/README.md`](desktop/README.md), Änderungsübersicht:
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

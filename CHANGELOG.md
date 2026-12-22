# Changelog

## 0.2.0 (22 December)

The desktop port grows up: from the early minimal gameplay port to the
complete app with UI parity to the Android version — and out of beta.

### Added

- The complete app around the run: main menu, pause menu, game over with
  rating stars and persistent high scores, settings, shop, wardrobe and
  achievements — all playable with keyboard and mouse.
- The mystery-box gift sequence after a death: the 3D gift stage drops the
  box in, taps rattle it open, the reward pops up as a card, and the next
  tap brings the next box — exactly like the Android flow.
- An aarch64 (ARM64) AppImage alongside x86_64.
- Sound and music through the desktop audio backend.

### Fixed since 0.1.0-beta

- UI faithfulness to the Android original: the correct bold Fredoka
  weights (600/700), the original Android vector icons (settings, shop,
  skins, achievements, back, pause, sound), the original candy-art shop
  tiles in their original colours, the soft pastel bokeh page background,
  and the original page layouts (titles left-anchored next to the back
  button).
- Button corner rendering, dead buttons on the results screen, results
  framing, window size (now ~82% of the screen height), icon textures
  that rendered as black squares, arrow buttons that were barely
  recognizable, row labels that hung into the icons, the OPEN GIFTS
  button that overlapped the results card, light pages that read as a
  blown-out white surface, and warped, upside-down rating stars.
- Numerous stability passes: every screen is exercised by a scripted
  regression run before each build.

### Notes

- Linux x86_64 and aarch64, OpenGL 3.2, Wayland (KDE tested) or X11.
- No installed Java required — the AppImages bundle a Java 17 runtime.
- Save data (best score, coin wallet, settings) lives under
  `~/.config/cube-run/`.

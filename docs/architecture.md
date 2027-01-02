# Architecture

Two threads, one rule: the game simulates and draws on the GL thread; the
HUD lives on the UI thread. They only meet through `core.GameSession`
(GL → UI: score, coins, boxes, world, box rewards) and `core.Stage`
(UI → GL: which stage to show, pause, wardrobe try-ons, open-box requests).

## Packages

- `cube.run` — `App` (service init) and `GameActivity` (libGDX surface + `Hud` on top).
- `core` — the engine and platform services: `Gdx3DGame` (frame loop, camera,
  sky, slow-motion, shake/flash/shards), `SoundFx`, `Haptics`, `Stage`, the
  session bridge. `core.gfx` holds the batched renderers: `WorldBoxBatch`
  (every box in one draw call), `PrismBatch` (every coin in one), `ShardSystem`
  (particles), `BubbleRenderer` (the fresnel soap-bubble shader), `TouchInput`.
- `data` — persistence and catalogues: `Progress` (bank, upgrades, wardrobe,
  box rewards), `Settings`, `Scores`, `Skins` (cube skins, bubble skins,
  trails, the `Wardrobe` categories), `Worlds` (the biomes), `RunVault`
  (the saved run to continue, see `resume.md`), `Stats` (lifetime counters
  for the Stats page, kept in memory and written in batches every 30 s of play,
  run ends and pauses).
- `game` — the run. `CubeRun` is the conductor (state, input, the collision
  pass); everything else is a piece it drives: `Player`, `Bubble`, `PowerUps`,
  `Difficulty`, `FireBoost`, `RunCamera` (the rig), `RunFx` (every sound /
  flash / burst in one place).
  - `game.track` — `Track` (the lane-walk director), `Obstacles` (data +
    factory), `Sections` (the hand-authored library + step alphabet),
    `TrackRenderer` (how the road looks).
  - `game.world` — `WorldRunner` (which world, the gate, the sky cross-fade)
    and `Scenery` (floor, roadside decoration per world, streaks, gates).
  - `game.stage` — the 3D stages the HUD borrows: `Showcase` (the cube on
    the wardrobe, shop and results stages, with the sunburst behind it and
    the morphing category transitions), `Demos` (what a purchase does to the
    cube) and `GiftStage` (the mystery box).
- `ui` — the candy look and every screen: `Theme` (tokens, font), `Widgets`
  (`UiKit`, candy buttons/chips, outlined text, segment bars, icons in
  `Icons`), `Anim` (the motion vocabulary), `Page`/`Sheet` (full-screen page
  and floating card bases), `Hud` (in-run HUD + page host), `MainMenu`,
  `ShopView`, `WardrobeView`, `SectionsView`, `PauseSheet` (RESUME, RESUME
  LATER, RESTART, MENU; no pausing while a crash plays out, `GameSession.setPausable`),
  `StatsView` (the lifetime stats as a bento grid, opened from Settings), `RunOverFlow`,
  `CelebrationView`, `PayFx` (coins flying from the balance into the button
  you pressed: every purchase pays where you tapped).

The launch: Android's splash shows the cube in the colours saved at the
previous launch, and `NativeCubeView` continues it on the shared
`OpeningClock`. The game opens in the world that splash was painted for and
draws the next launch's world straight away, so the theme is ready for it.
GL builds and rehearses the scene unseen behind the native cube; the shot
(camera travel, the road and then the menu fading in) starts only when the
GL world can be seen, and the GL scene takes over at the shot's first pose.

Shop navigation uses one UI animator (`Stage.shopProgress`) for the opaque
sheet, the departing menu, and the 3D camera and cube pose. It starts at the
page's first draw and reverses from its current position on Back. The menu's
actual balance pill stays in its corner and is shared with shop payments;
returning resumes the paused idle effects instead of replaying the menu
entrance. `Showcase` preserves the menu framing and position, including an
idle hop. The cube spins right with a decaying entry velocity and carries
its current heading back into menu idle. Scenery is drawn with per-queued
geometry opacity during the move, so roadside objects return gradually;
the corner controls draw above the departing sheet while the shop keeps
ownership of touch input. Other showcase pages retain their own entrances.
The shop sunburst draws before the fading world geometry so transparent
road tiles cannot leave depth-buffer holes in its rays. Returning from the
shop also skips the older showcase sky fade: its reverse animation has
already restored the menu palette.
The glow shell uses its current pulse scale on both sides of the pose blend,
so returning never restores a frozen pulse. The HUD prepares and measures
a detached shop page after the menu entrance; opening reuses it if prices
and stock still match, otherwise it builds a fresh page. Preparation never
changes the 3D stage or captures touches.

Leaving results and MENU reset the live host (`GameActivity.returnToMenu`):
no new activity, surface or renderer. The results or the pause card stay until
the GL thread has reset the run and drawn the menu's first scene frame, then
the menu shows at once, so it never stands over the frozen run. RESTART waits
for the new run's first frame the same way.

## Collision

Every solid obstacle is a box with a `bottom` and `top`; the cube hits it
when it overlaps sideways and vertically. That one rule covers pillars
(clear them from a platform or a bounce), walls (jump), bars (roll), tar,
pistons, sweepers, stompers, zappers (only while lit), pendulums and the
windmill arm (whose sideways gap depends on where the arm is right now).
Bounce pads are harmless triggers; platforms raise the ground. The road lays a
wall only a launch clears on the row right after its pad, where the arc is high at
the cruising speed; while that wall is ahead the arc is topped up to clear it at
the road's speed right now (`game.PadArc`), so a Slow Motion bubble, raised before
the pad or mid-air, never leaves the cube short in any world.

Walking off an edge keeps the jump until the cube lands (`Player.LEDGE_GRACE`), and a drop no
bigger than a ramp step (`Player.STEP_DOWN`) is stepped down without leaving the ground, so a
jump on the way down a staircase always registers. The bot model (`tools/bot`) mirrors both.

## Worlds

A run starts in Candy Fields. Every 140 rows a gate is dropped at the
horizon in the next world's colour; everything born behind it (tiles,
roadside, obstacle hues) is already in the new style, and when the gate
passes the player the sky and haze cross-fade. Obstacle hues advance by 19°
per generated row, restoring colour variety within each biome. Kind offsets
stay consistent within a row, and colours stay fixed as obstacles approach.
No obstacle hue comes within 50° of the road tiles it stands on
(`ObstacleFactory.roadHue`); Outer Space paints its own road and is exempt.

## Test tools

Dev mode (debug builds only, this launch only): free coins (a bank of 9,999,999 that fills up
again whenever a purchase leaves it under a million, or meets a price beyond it), a pickup every few rows (boxes
included), a bubble on a double tap even with none in stock, and an END RUN
button on the pause card so the results and box stage can be reached from any
run. Switching it on (the Settings toggle or `--ez dev true`) also tops the bubble stock up to 50
and unlocks the achievements as if they had been bought in the shop, without charging
(`Progress.stockDev`); both outlast dev mode, like any save change. The section explorer loops one section;
on its own it lays no pickups.

The section explorer's TEST WORLDS, a section of their own above the sections, start the run inside the red pill's test road
or any bonus world (`Settings.testLoopWorld`, `--ei loopworld N` from adb; every
portal then leads back to it). A new world appears there with its `Bonus.all` entry.

## The start

Before a run nothing moves: the cube waits at a raised chequered start line
under a chunky candy start gate (candy-cane pylons on plinths, a thick beam
with chasing bulbs, a two-row chequered flag, a gold block spinning on each
pylon, all in the colour opposite the world's), hopping
now and then, while the camera swoops in from high and far. The first tap
squashes the cube, sprays dust behind it, and eases the speed and the chase
camera in over a second and a half; passing under the gate is a bang, a
flash and candy raining off the beam. No coins are laid before the run.

Starting speed bought with the boost arrows throws the start into a warp
(`game.StartWarp`, drawn in the HUD's 2D pass): star streaks rush out from
the horizon with magenta and cyan fringes, the screen edges glow, a shock
ring spreads at launch and the chase field of view opens up, with a whoosh.
Every boost press kicks it again, and it grows with the share of the presses
used (fire up to five presses, ice beyond). It keeps its streaks in
preallocated arrays and draws plain shapes, so it allocates nothing per frame.

## Screen shake

Nothing shakes the screen. Crashes, smashes, the second wind, the gift box,
the shop demos and the portals use slow motion, a flash and a
field-of-view punch instead. When the bubble smashes a row the blocks
split into chunks that tumble past the camera (`game.track.Debris`).

## Framing the stages

`RunCamera.frame` aims the stage cameras so a world point lands at a given
fraction of the screen height (from a dp height via
`Gdx3DGame.fractionForDp`), and `Gdx3DGame.sunburstBehind` puts a sunburst
on the camera's line of sight behind a point — so the cube on the results,
the cube in the shop's showroom strip and the box on the gift stage sit
exactly on their sunburst's origin on every phone, whatever its aspect.

After 12 opening rows, pickup opportunities occur on the next eligible row
every 10–18 rows. A shuffled bag includes every kind. Jetpacks and mystery boxes require an actual run score of at least
100, then use only every second opportunity for that kind. Lucky boxes fills
one fifth of the skipped box slots per level, doubling box frequency when maxed
without changing the bag, random stream or frequency of other pickups. Skipped slots
stay empty and consume their spacing, reducing their frequency by half
without increasing other pickups. The gates also apply in developer mode.
No coin is laid within one coin slot of a pickup, ahead, behind or in the
lanes beside it, so pickups never hide in a coin line (`Track.clearAroundPickups`).
Coin fields and five-lane rows can carry pickups too. Five-lane roads have
one clear lane sweeping across all five, with a rest beat every third row,
9.5-unit spacing and a centre-lane approach before the exit. Rollercoaster
visits last about 30 rows, mixing short dodge, jump and duck patterns with
coin fields and extra spacing for visibility over the hills.

Road tiles, kerbs and roadside ground use `worldGround`: both ends sample
the hill height at their own z, so neighbouring pieces share an edge instead
of floating at separate centre heights. Face lighting follows the slope.
Obstacles and decorations keep their rigid shapes through `worldBox`.

## The run-over flow

Results (the cube in front of a sunburst, the score, the stars and coins)
→ the mystery boxes, if any (each shatters into shards
and its prize hangs where it was) → straight back to the main menu. There
is no "go again" page: restart and everything else live on the menu.

The stars rate the run against your best before it (`RunOverFlow.stars`): a record is
five, and otherwise a run needs 15%, 40%, 65% and 90% of that best for its second to fifth
star, so five means at or near it. A best under 300 counts as 300, so a new player's first
runs have something to climb towards. The sunburst behind the cube takes the rating's colour
(`RunOverFlow.rayHue`: cherry, mint, sky, violet, hot pink, gold for a record), drawn
saturated and bright by `Showcase`, since a pale orange went brown over the sky.

## The shop

The shop is a showroom strip with your cube (on its own grape sky, with a
sunburst) over a butter sheet of white cards; the cards scroll inside the
sheet, never over the cube. A card's buy button
runs along its bottom and carries its level bar or stock rack. It pays
where you tapped (`ui.PayFx`), following the button if you scroll while paying;
new purchases wait for payment to finish. Bubbles and second winds don't: each tap buys one and
flies its own coins, each landing chimes, flashes the card, restarts the demo and counts the
stock up in place, and the list is rebuilt once the last has landed (`ShopView.quickPay`). It then asks the stage for a demo
(`Stage.demoRequests` → `game.stage.Demos`): the bubble inflates around
the cube, coins spiral into it, a twin splits off and slams back, it lifts
on a jet of flame, fire streams off its back, gold rains, a portal ring
spins around it.

A mystery box bought in the shop is kept like one picked up on the road
(`Progress.buyMysteryBox` → `unopenedBoxes`) and opened the same way: the shop
fades away, `Hud.showShopGift` puts up the run-over page's boxes alone
(`RunOverFlow(giftsOnly = true)`) on the gift stage (`Stage.BOX` →
`game.stage.GiftStage`), and its last tap brings the same shop back. There is
one box presentation to maintain. Back waits while the box is open; if the
app goes first, the next results open it.

The showroom cube also reacts to taps and directional swipes: taps and
vertical swipes make it hop, while horizontal swipes spin it with decaying
inertia. These cosmetic requests cross to the render thread through
`Stage.shopPlayRequests`; they are ignored during navigation and purchase
demos, and never change stock or progress. The touch area stays inside the
showroom so the cards retain their normal scrolling behavior.

Every tap restarts the cube's hop, so quick, steady tapping keeps it
climbing; once the whole cube is above the top edge of the screen it counts
as launched (about 2.3 units up on a 20:9 phone). When a launched cube
comes back down, falling hard, it slams into the strip: a boom, a
rumbling blast haptic, a flash, the whole screen shaking (`ui.ScreenShake`),
a field-of-view punch and a spray of voxel debris, all sized by how high
it was thrown: just over the top edge is a thump, eight units up the full
blast with a split-second freeze, then it bounces, spins and settles. The first slam earns the secret
achievement What Goes Up.

## Rendering notes

The HUD excludes its full bounds from the SurfaceView transparent region.
Otherwise Android can punch a hole around a scaled-down entrance and clip
the view when it grows (the menu's coin pill lost its rounded top until the
next layout). Normal alpha composition keeps growing and moving overlays
intact. `Anim` repaints the view and window each frame and requests layout
after entrances without overwriting newer feedback. Replacement motions
cancel old end actions and reset timing; pulses replace only scale. Candy
press feedback animates the drawing independently of entrance/exit motion.
Delayed menu and results effects are cancelled when their screen leaves;
reward heartbeats start after their entrance and stop before the next prize.

The engine draws in this order: the batched opaque world (road and land
first, so an overflowing batch drops roadside before tiles), the batched
coins, then unlit blended shapes in world space (`Gdx3DGame.sunburst`, the
hype pattern behind a showpiece, drawn *behind* it so the cube stays in
front), the ModelBatch (the cube), blended extras (bubbles), shards.

Coins are twelve-sided prisms in one draw call (`core.gfx.PrismBatch`);
the rim quads are wound so their outward faces survive back-face culling,
and each face keeps a bright floor plus a glint as it swings through the
key light, so a spinning coin sparkles instead of going dull. There are no
drop shadows anywhere: the cube, the showcase and the gift box float.

The display font is Fredoka (SIL OFL), bundled in `assets/fonts`.

No shader gets a raw clock. Fragment shaders run at mediump, a 16-bit float
on many phones, where `time * rate` steps a few times a second after a few
minutes of play (the bubble shimmer froze into jerks in the shop). Each
animated phase is computed on the CPU in double precision, wrapped to whole
cycles and sent as its own uniform (`BubbleRenderer`, `VoidRenderer`).

## Falls

Losing the road in Outer Space (a rift in the glass, or swiping off its edge)
never explodes: `VoidFall` and `Player.fall` carry the cube's speed over the
lip and the run ends once it has fallen out of sight. The moment it goes over
hangs in a short slow-mo. The camera only translates (space's sky is painted
to the view) and never drops below the road: it lets go of the cube quickly,
so the cube sails on ahead and drops away beneath the glass road (drawn before
the glass, offset by the `WorldBend` like everything at its depth). Long boxes
(a rift's frame) are drawn in short pieces, since the bend moves only vertices.
Down in a rift Outer Space lends one air jump to climb back out; above the
road it grants none (only abilities do). Coming up just short of a rift's
far lip scrambles onto it
(`Player.catchLedge`, `RunFx.ledgeCatch`). A tar pit is not a void: touching
it is an ordinary crash.

## Portals and bonus worlds

`data.Bonus` lists the bonus worlds and the best score that unlocks each.
The track lays a portal row every so often (`Track.portalEvery`, shortened
by the Portal luck perk); crossing it calls `Track.crossPortal`, which
reshapes the road through `game.Lanes` (lane count and spacing, the one
place lane geometry lives) and tells the game which world it entered:

- Wide Open: five lanes, a wandering two-lane corridor of pillars.
- Rollercoaster: `game.Terrain` adds a rolling height to everything the
  batched passes draw (the cube and the row it meets share a z, so
  collision is untouched).
- Zero-G: the lanes ease apart and the cube hovers (`Player.hover`),
  drifting lazily between them; only pillar sections are served.
- Kaleidoscope: the palette cycles, the camera sways, coins pay double.
- Inverted (`game.inverted`, id 7: ids are save keys, so `Bonus.get` looks worlds up by
  id, not by position): the whole 3D scene inverts over half a second
  (`core.gfx.Inversion`, one full-screen quad with constant-colour blending; a driver
  error falls back to a hard flip at the midpoint). A visit is paced so every change
  sits (`InvertedSections`): about seven seconds of calm road, then one trick, then
  calm road to the exit. The tricks take turns, the headstand first: a headstand rolls
  the camera 180°, a looking glass folds the picture over into its mirror image
  (`Gdx3DGame.mirrorX` scales the projection; faces wind the other way while it is
  negative). Each trick opens and closes at gates (`Row.twist`) with open road around
  them, is announced by a rising tone as its gate comes in sight three seconds before, and holds
  about ten seconds. Inside the world rows are spaced in seconds at the current speed
  (`InvertedSections.gap`). Controls follow the screen: the cube goes the way the finger
  goes as it looks; upside down either vertical swipe jumps (a headstand lays no bars).
  The idle pilot steers in the road's own directions (`CubeRun.steer`).

Which unlocked world a portal opens to leans on the player's last eight visits, saved across
runs (`data.PortalPick`, `Progress.portalHistory`): a world not among them pulls hardest, the
longer ago a world was visited the likelier it is, and none comes three times in a row. Dev mode
and the test worlds leave the saved visits alone.

An exit portal after ~46 rows brings the normal road back. The results
page lists the portals visited and any newly unlocked.

## Perks

Beyond the four power-up durations, `Progress.perks` are rule changes:
Head start (boost taps pre-lit), Rich coins (coin value), Portal luck,
Lucky boxes; plus Second wind, a stock of revives (a crash becomes a smash
with a short bubble). The shop shows them in their own section.

## Debug launch extras

`adb shell am start -n cube.run/.GameActivity --ez dev true --ei section 56 --ei bonus 3 --ei bonusnow 0 --ei world 1 --ei boxes 3`
turns dev mode on (free coins, pickups and portals galore, END RUN on the
pause card), loops one section, forces which bonus world portals open to,
starts the run already inside a bonus world, picks the starting world, and
starts the run holding mystery boxes (so the box stage is one END RUN
away). `--ei loopworld N` picks a test world as the section explorer does
(`-1` off). All process-scoped and ignored by release builds. The dev toggle
and section explorer buttons are also available only in debug builds.

`game.Lanes.unfold` eases the two outer lanes of the five-lane world open
and closed, so the road widens instead of snapping; lane input is bounded
by `Lanes.last`, not 2.

## Shards

`data.Shards` lists three kinds of crystal (ember, frost, void). Only
mystery boxes drop them, 1 to 30 at a time (small drops far more often),
while the skin of that kind is still locked. Each kind unlocks one
shard-only skin (`Skins.forShard`, `Skin.shardOnly`): Inferno, Glacier,
Eclipse, at 100 shards. They are never sold for coins and never handed out
whole by a box. The wardrobe shows the count, a bar and an UNLOCK button;
`Progress.unlockWithShards` spends them.

## Building

`./install` builds the debug APK, installs it on the connected phone and
launches it (arguments go to Gradle, e.g. `./install --offline`).

`./gradlew buildDebug` (an alias of `assembleDebug`) and `./gradlew
installDebug` work with no `JAVA_HOME`: `gradle/gradle-daemon-jvm.properties`
tells Gradle to run itself on a JDK 17, whatever the machine default is.

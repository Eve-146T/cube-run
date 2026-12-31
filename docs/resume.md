# Resume later and run recovery

A run in progress is never lost to leaving the app. RESUME LATER on the pause
card keeps it on purpose and closes the app (the task leaves recents too).
Leaving the app any other way (home, a call, a swipe from recents) and
whatever happens to it in the background (the low-memory killer, a phone
restart) keep it as well. Opening the app again skips the opening and the menu
and goes straight back into the run, frozen exactly where it was, under a
breathing TAP TO RESUME. A crash or a force stop while the run is playing
brings it back from its last named keys, at most 3 s earlier (see below). One tap anywhere lets it go on; there is nothing else
on that screen (Back does nothing, as during a run). A resumed run is quit the
normal way, from the pause card.

## What is kept

A checkpoint has two parts, written together in one file:

- **The image** (`game.FrozenRun`): the whole live run, read back into the same
  objects. It walks every field of `CubeRun` and of every object it reaches
  whose class is in `cube.run.game`: each row of the road ahead with its
  obstacles (a piston's height, a slider's slide, a pad already used), coins
  and pickups, the landing strip, portals, the cube's lane, position, height,
  velocity, roll and squash, the bubble, every power-up timer, combos and
  streaks, the bonus world and the Outer Space trip, the biome, the roadside
  and horizon pieces, debris, the camera rig, and the random generators, so
  even the road not yet laid comes out the same. From the engine base
  (`Gdx3DGame`) it keeps the clock, sky colours, slow motion, flash, the
  camera's pose and the particles (`ShardSystem`), and the road's shape in
  `Lanes`, `Terrain` and `WorldBend`.
- **The named keys** (`CubeRun.checkpoint`, JSON): score, coins, boxes,
  shards, the cosmetics the run was locked to, the world, the bonus world,
  timers, the achievement counters the session keeps
  (`GameHostSession.checkpoint`) and how often the run was resumed. They set
  the run up before the image is applied (cosmetics are worn again, the
  session and HUD get their counters), and they carry the run on their own when
  the image can't be used: then the road ahead is a fresh, safe start in the
  same world, at the run's own speed, with the camera in place.
- Neither way brings back the start's warp (`StartWarp`), not even for a run
  frozen mid-warp: from the frozen picture, the run goes straight into play.

`FrozenRun` leaves alone `@Transient` fields, statics and anything that is not
plain run data (GL resources, Android views, lambdas, the session). Those keep
whatever the live host holds, which is why a restore writes into the existing
objects instead of replacing them. Catalog entries (skins, worlds, bonus
worlds, sections) are kept by catalog field and index, so they come back as the
very same objects. Mark a field `@Transient` when it belongs to the host rather
than the run: a cache of what was built or uploaded for this GL context
(`Player.curSkinId`, `BiomeScene.prepared`), the menu and stage pieces, test hooks.

## When it is written

- named keys and image: when the pause card comes up, when the app leaves the
  foreground (`CubeRun.pause`, which libGDX runs on the GL thread inside
  `Activity.onPause`; the activity then waits up to 600 ms for the write,
  `RunVault.flush`), on RESUME LATER before the app closes, and right after a
  run is thawed
- named keys alone: every 3 s of a live run (`CHECKPOINT_SECONDS`), so a crash
  or a force stop in the foreground loses at most those seconds. This drops
  the image: an older image would put the run back further than the keys.

The image is taken only while the run stands still, because walking the whole
run takes the GL thread several milliseconds (about 12 ms on an emulator). It is
taken between frames, into a reused buffer.
`RunVault` hands it and the named keys to a single background thread that
writes them with `AtomicFile`: a temporary file, an fsync, then a rename. A
torn write therefore leaves the previous checkpoint intact, and the GL thread
never touches the disk. A newer save or clear makes older queued writes skip
themselves.

## Reading it back

`RunVault.init` runs once in `App.onCreate`. The file (`suspended-run.bin`) is
a magic number, the named keys and the image. A file that is empty, cut short,
not ours, not JSON, missing the score or the cube, or written with another
`VERSION` of the named keys is deleted and ignored. Every named value is read
through a clamped getter with a default, so an out-of-range or `NaN` value
cannot break a run; counts stop at `RunVault.COUNT_MAX` (100 million), so a
damaged score cannot wrap negative with the next point.

The image lists every class it touched with its field names and types, and
carries a checksum. `FrozenRun.restore` checks all of that before it changes
anything: if a class changed since (an app update) or the bytes are damaged, it
refuses the image and the run goes on from its named keys. So does an image of a
run already over. The image needs no
version bump; the named keys do when one changes meaning.

`CubeRun.thaw` runs on the GL thread before the frame that would first draw
the run, so the first picture is already the frozen run. Until then a cover holds
the launch picture: the splash's own cube where its turn ended, in the colours
Android painted it with (`LaunchAppearance.savedStyle`), and Android's splash is
held over it. In the frame Android hands its splash over, the splash's icon
surface is empty, and a surface would not fade with its view anyway:
`ThawSplashStandIn` puts a view in its place, the still cube once the icon has
stopped, or the native cube on Android's own clock while it still turns (back
into a live process, where the run can be drawn before the splash arrives; the
splash then melts on its own). Splash and cover fade into the run together, then
the HUD, with TAP TO RESUME, fades in.

## Nothing paid twice, nothing lost

Coins, shards, bubbles and jackpot winnings are banked the moment they are
collected (see `progression.md`), so a checkpoint only describes the run; it
never pays. On resume the run's haul is restored as already banked: the next
coin banks only itself.

Mystery boxes picked up during a run are kept in `Progress.unopenedBoxes` at
pickup. They open on the next results page, whether the run ended there or
was quit and the boxes waited.

The score is submitted to the best score when the app leaves the foreground,
when the run is kept for later and when the cube crashes. A record therefore
survives being killed during the 1.5 s crash animation, and the results page
still celebrates it.

## One shot

- A thawed run saves over its checkpoint at once, then like any live run. Killing the app on TAP TO RESUME brings back the same frozen run.
- Crashing clears the snapshot at the moment of impact, before second wind or the results. After a second wind the run saves again.
- MENU and RESTART from the pause card quit the run. They count it, record its score and distance, and clear the snapshot. A quit run awards no finish achievements.
- Dev mode and the test explorers (section explorer, test worlds, the performance course) keep their snapshot in memory only. They never replace or reveal a real saved run.
- A host that finishes on purpose leaves nothing behind, except after RESUME LATER. Tests closing an activity in the same process count as finishing on purpose; a swipe from recents does not.

## Testing

`FrozenRunTest` freezes runs under the pause card (the default world mid-jump,
magnet and ×2 running, a section of pistons, stompers and sweepers, the moment
after a portal, and each bonus world mid-jump), keeps them for later, reads the
file back as a new process would and reopens the app. Every value of the image
must come back (only the resume count and the last checkpoint time differ), and
the bare scene before and after must match (under 0.5 % of pixels visibly
off). Screenshots of each
case land in the app's external files under `resume-shots/`.

`ResumeLaterTest` covers the named keys through a new process read, nothing
paid twice, death after a resume, a refused image, damaged, torn, old and newer
files, absurd values and scores, an image of a dead run, an activity recreated
from RESTART's intent, menu/restart settlement, kept boxes and test runs.

`ResumeLaterTest#drill` is not a test. Run with `-e drill <seconds>`, it starts
an unbreakable run with a magnet and leaves it playing. While it plays you can
kill the process, trim memory or reboot the device, then open the app: the run
comes back frozen. `run-as cube.run ls -l files/suspended-run.bin` shows the
checkpoint. Add `-e crash java|gl|native` to crash the app mid-run when the
time is up.

To drill it by hand in any world or state, add `--ez keeprun true` to the debug
launch extras (`--ez dev true --ei loopworld N --ez autostart true --ez idle_bot true`):
that launch's test runs are then written to disk like real ones, and the game shows over the
lock screen for the rest of the process.

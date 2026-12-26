# Resume later and run recovery

A run in progress is never lost to leaving the app. RESUME LATER on the pause
card keeps it on purpose. Process death, a swipe from recents, the
low-memory killer, a crash or a phone restart keep it too. The menu then shows
the saved run's score on a pill, and the tap hint reads TAP TO CONTINUE. The
next tap continues the run instead of starting a new one.

## What is kept

`CubeRun.checkpoint()` merges the session's part (`GameHostSession.checkpoint`)
with the game's own state. The result is one JSON object with named keys:

- score, coins and their fractional remainder, mystery boxes, shards, distance, rows passed and run time
- the speed tier, difficulty and the Dash cube's boost window
- the cosmetics the run was locked to (cube, bubble, trail). They are worn again on resume, even if the wardrobe changed since.
- the biome (world), the bonus world and how many of its rows are left, and the Outer Space trip seed
- the time left on the bubble, magnet, multiplier, jetpack and red pill, the bubble cooldown, and the phase ability's one use
- the counters that achievements read during a run: smashes, slams, boosts, lane reversals, side bounces, coin streak, the centre-lane, coinless and power-up-free streaks, missed boxes, the silent and barest starts, the jackpot charge (`Lottery`), and the track's pickup offers and Neo's pill
- zen mode and the number of times this run has been resumed

The road itself is not saved. On resume it is regenerated with its normal safe
intro section, in the same biome and bonus world. The cube comes back at the
launch speed and ramps up to the saved speed over 1.5 s. Timers keep their
time left. A jetpack flight starts again with a fresh landing strip.

## When it is written

- every 3 s of a live run (`CHECKPOINT_SECONDS`)
- when the app leaves the foreground (`CubeRun.pause`, which libGDX runs on the GL thread inside `Activity.onPause`). The activity then waits up to 600 ms for the write (`RunVault.flush`).
- on RESUME LATER, before the menu comes back

`RunVault` turns the state into text on the calling thread. A single
background thread writes it with `AtomicFile`: a temporary file, an fsync, then
a rename. A torn write therefore leaves the previous checkpoint intact, and
the GL thread never touches the disk. A newer save or clear makes older
queued writes skip themselves.

## Reading it back

`RunVault.init` runs once in `App.onCreate`. A file that is empty, not JSON,
missing the score or the cube, or written in another `VERSION` is deleted and
ignored, so the menu simply offers a new run. Every value is read through a
clamped getter with a default, so an out-of-range or `NaN` value cannot break
a run. On a format change, bump `VERSION`: an older or newer snapshot is then
dropped instead of being misread.

## Nothing paid twice, nothing lost

Coins, shards, bubbles and jackpot winnings are banked the moment they are
collected (see `progression.md`), so a snapshot only describes the run; it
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

- Continuing a run deletes nothing until the live run saves over it. A second continue therefore always picks up the latest state, never an older one.
- Crashing clears the snapshot at the moment of impact, before second wind or the results. After a second wind the run saves again.
- MENU and RESTART from the pause card quit the run. They count it, record its score and distance, and clear the snapshot. A quit run awards no finish achievements.
- Dev mode and the test explorers (section explorer, test worlds, the performance course) keep their snapshot in memory only. They never replace or reveal a real saved run.
- A host that finishes on purpose leaves nothing behind. Tests closing an activity in the same process count as finishing on purpose; a swipe from recents does not.

## Testing

`ResumeLaterTest` covers the round trip of every key through a new process
read, nothing paid twice, death after a resume, outer space, damaged, old and
newer files, absurd values, menu/restart settlement, kept boxes and test runs.

`ResumeLaterTest#drill` is not a test. Run with `-e drill <seconds>`, it starts
an unbreakable run with a magnet and leaves it playing. While it plays you can
kill the process, trim memory or reboot
the device, then check `run-as cube.run cat files/suspended-run.json`. Add
`-e crash java|gl|native` to crash the app mid-run when the time is up.

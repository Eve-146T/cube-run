# Achievements and the void

## Discovery and presentation

Achievements cost 3,000 coins in the shop. Buying the unlock reveals the large
white trophy on an orange button beside cosmetics on the main menu. The developer control is
above sound; the section player is above haptics.

Progress is tracked before purchase. Existing best score, lifetime coins, owned
cubes, opened boxes, and current bubble stock migrate into the system. Historical
power-up pickups and wall bounces were not previously recorded, so those counters
begin with this version. Purchasing the unlock acknowledges existing medals
quietly rather than replaying notifications.

The page sits on a flat candy lavender (`TrophyRoom`), not the pink-to-sky backdrop of the other
bright pages: testers found white cards on that near-white "white on white" and the gradient
kitschy. A grape came first; lavender was picked from nine flat backdrops tried on the real page.
Cards are white slabs with a solid pale lip, and section names and the title are ink, the
title in the back button's row beside the coin bank; only when the
title cannot fit there (a huge balance, a narrow pane, large text) does it take its own line.
At the top is the trophy case: one slot each for bronze, silver, gold and diamond badges and one for
challenge badges, each counting what has been *claimed* out of what exists (`3/10`, `6/28`).
Claiming is what fills the case. The case and the first screenful of cards are built at once
and the rest a few cards a frame, so the page opens without a pause (about 50 ms to the first
frame on the Moto).

Every reward is a badge, the same chunky hexagon: a frame on a darker lip, a sunk face, a gloss
along the top edge and one white emblem stamped on it. A medal family's badge has a star and its
metal says the tier (bronze, silver, gold), with diamond a crystal-blue badge with a cut gem.
A challenge's badge is mint with a check mark. Not yet won, the same hexagon is a recessed pale
slot. `BadgeArt` and `AchievementTile` live in `AchievementBadges.kt`. Every picture except
Homeress's crossed coin and Bouncer's wall are drawn in `ChallengeIcons.kt` in one lipped candy
language, sharing one rounded toy cube, one glossy question mark (the mystery boxes) and one
bubble. How to draw a new one: `docs/icons.md`.

Below the case, four labelled groups in one column: READY (every card with a reward waiting,
medal families first), BADGES, CHALLENGES and DONE, the open ones sorted by how close they are
to their next goal. Every achievement is the same white card. On top its picture on its own
candy tile, a saturated rounded square chosen to contrast with the picture (the pictures use
white, so they need a coloured ground), beside the name and what counts, and one badge on the
right: the one waiting to be collected (on a pale hexagonal glow of its colour), else the best
one won so far, else an empty slot. The badges still to come are never shown. Below, one row
as tall as a CLAIM button: the bar in the achievement's colour and the count towards the next
goal (`31400 / 100K`), or, while something is waiting, a slim gold CLAIM button with everything
the card pays lying over that bar. Yes-or-no dares (target 1) have no row until they are done. When the text would
be squeezed narrower than a few words of the title (a split pane, large text) the badge folds
away. Once there is nothing left to aim for, anything with a bar keeps it, full, with its number
beside it: the best a one-run record has reached, or a lifetime total. One-run records are
stored uncapped for this, and survive a restart uncapped (Untouchable's, Silent but Deadly's and Full Throttle's
full-run scores and Long Con's exact time are saved when the run ends). A claimed
card keeps the same text it had while waiting, so claiming never changes its height. DONE
collects everything fully claimed as slim rows with the tile, the name, the number if it counted
one, and the last badge. What a reward pays stays a surprise until it can be claimed. The list clips below the
header and coin bank. The last card invites players to suggest an achievement as a GitHub issue.

A card with a reward waiting has a gold edge. One tap on CLAIM collects every badge that card
has waiting (there is still no claim-all across cards), about half a second apart. The button
melts back into the bar beneath it and the gold edge fades, so the card keeps its height; only
when no bar comes back (the last badge, a dare) does the row fold away, at the same moment.
Nothing leaves the card: the badge is stamped in place. It dips, lands in its won colours
without its glow and springs back with a small wobble, with a soft thump (a little higher for
every badge in the chain); the case above gives that slot a small bump, and three to six coins
hop out into the bank. When the last coins land the card is rebuilt in its next state.

Every card, DONE row and the case can be tapped just for the feel of it (`Pokes`): the whole
card dips and springs back like a button, with a tap and a tick. Tapping the same card again
quickly adds a wiggle that grows the faster you keep at it.

Secret achievements (`Definition.secret`) stay off the page until earned. A SECRETS section says
how many are found and shows a locked card for each one still hidden: its name and the locked
tile, never what it asks or its own picture (dev mode shows the full card). Once earned, a secret appears like any other
challenge. The secrets are Neo, What Goes Up (tap the shop's cube until it flies off the
screen and slams back down; 1,500 coins) and Very Silent Treatment, which asks for a 1,000-point run with
sound, haptics and coin sounds off, no trail, the free cube and bubble, and no starting speed
(5,000 coins). The in-run unlock toast shows the badge just earned.

Bronze/silver/gold/diamond pay 250/750/2,000/5,000 coins per family. Big Bubble and
Cookie Clicker each pay 2,000; Bouncer, Stay Centered, Homeress, and Gambliphobic each
pay 1,500. Previously earned tiers remain claimable. The claim marker and coin balance
persist together, and each tier pays once. Claim bonuses enter the bank without advancing
the lifetime-coin counter. Completed challenges show a green check and their claim status.
Bouncer retains its personal best, including after claiming; the other challenges hide
completed progress. Good Runner uses the subtitle “Single-run score” and shows progress
only beside its bar, without a duplicate Best label; once its number is beaten, the counter
shows the number it beat. It reconciles older saved scores immediately. Power Collector and
Mystery Seeker use “Power Ups collected” and “Mystery boxes opened”. Future payouts are not
shown; only available claims show an amount, on the bright gold button.

The tiered thresholds, bronze through diamond: Good Runner beats 500, 1,000, 2,000
and 5,000 points in one run; Lifetime Coins collects 5,000, 25,000, 100,000 and
500,000; Unlocked Cubes owns 5, 10, 15 and 24; Power Collector picks up 100, 1,000,
5,000 and 10,000 power-ups; Mystery Seeker opens 10, 50, 100 and 300 boxes.
Trailblazer owns 3, 5, 8 and 11 trails, and Bubble Bath owns 3, 5, 7 and 10 bubble skins. The
free item counts, and the diamond tier never needs a secret skin.

Globetrotter (1/2/3/4 distinct bonus worlds across runs) is parked until there are more
bonus worlds: it keeps recording the worlds visited, so its progress is there when it comes
back, but it is not on the page, in the totals or in unlock toasts. To bring it back, remove it
from `Achievements.parked`.

The added families are Long Hauler (10,000/100,000/500,000/2,000,000 metres across runs), Shardsmith
(25/100/250/750 collected shards), Regular (10/100/500/2,000 started runs),
Bubble Popper (10/100/500/2,000 spent stocked bubbles), and Near Miss
(50/500/2,500/10,000 near-miss bonuses). Portal Hopper waits for the portal rework.
Neo, described only as “???”, is earned when a red pill's effect runs out on its own, without a
crash while it lasts; it pays 2,000. Red pills only appear once the run's score reaches 600,
and then only 1 pickup slot in 30 becomes one. A pill only lands in the default world with no
portal queued (one that comes up elsewhere waits for the next such slot, so the rate holds), and no
portal opens until its effect is over, so the green world always plays out on the ordinary road.
Stage Fright counts terminal crashes within two seconds of crossing the start gate, excluding
revived crashes. Bankrupt needs a paid transaction that takes a positive balance
to zero, so an empty new account does not qualify.

Four challenges came from issue #73 and after. Icarus (Toxic cube, 2,000) is a death to a green
coin while flying the jetpack; poison is the only way to die in the air, and other cubes never count.
Poltergeist (Ghost cube, 2,000) counts every obstacle the Ghost slips through (three a run) across runs,
up to 100. Juggernaut (2,500) counts the solid obstacles a bubble or a second wind shatters in one
run, the row you hit and everything in the breather zone ahead; platforms, pads and the jackpot's
shockwave do not count. A survey that keeps a bubble up and rams the first thing in its lane, with
crashes between bubbles ignored, smashes about 75 obstacles a minute without upgrades (7 to 8 a
bubble) and 110 to 175 with Bubble time and Faster bubbles maxed. The goal of 300 is about four
minutes of that with no upgrades and about 40 bubbles. Full Throttle (2,500) needs 1,500 points in a run whose boost
presses, the start speed setting's included, reached all ten (Even faster starts maxed). Its bar
follows the run in steps of 50; the run's exact score is its record.

Sky Sweeper (2,000) needs every coin on one jetpack flight's line: the coins laid or lifted onto
the flight in the walk lane, from take-off down to touchdown (each carries the flight's number,
`Coin.flight`). The landing's checkerboard, coins left on the ground near the take-off and a
coin field's other lanes don't count; neither do green Toxic coins. It is judged once the cube
has landed and the last line coin has been taken or has slipped past. The first lifted coins
follow the cube's climb so the whole line is reachable.

Silent but Deadly (2,500, from issue #102) needs 500 points as the Toxic cube with quiet coins on
from the start of the run to its end: the green coins that kill are as faint as every other
coin. Turning the coins back up ends the attempt for that run. Its bar is the best eligible
score. The goal is 500 rather than 1,000: 1 coin in 100 is poison, and coin lines run through the
lanes you must take, so every extra 100 points means more nearly invisible lethal coins to slip past.

Head Over Heels (2,000) needs 30 coins taken upside down in one run: in the Inverted world,
between a headstand's gates (`InvertedWorld.coinsFlipped`, reported through
`GameSession.worldFeat`). One headstand lays well over 30, a coin field included.

Crown Jewels (2,000) counts the shard cubes owned (Inferno, Glacier, Eclipse) and is won with
all three. Its picture is a golden crown set with one gem of each shard kind.

Big Bubble requires 1,000 stocked bubbles at once. Bouncer requires 67 deliberate
side-wall hits in one run. Holding a smooth drag beyond an edge does not repeatedly
count as a hit. Mystery boxes do not count as power-ups; bubble, magnet, score
multiplier, jetpack, and red-pill pickups do. Untouchable (150 points without a power-up) lets
road bubbles pass, as its text says: a bubble only goes into the stock. Magnets, 2×, jetpacks
and red pills spoil the run; coins, shards and boxes never do.
Distinct wall flicks count even when Android queues several before one render
frame; there is no simulation-time filter that discards separate gestures.

Stay Centered requires a score of **100 or higher** without leaving the middle lane
before that score. Leaving and returning invalidates that run, even when both inputs
arrive within one rendered frame. Portals that widen or narrow the road preserve
the middle lane. Progress is the best eligible score (the bar fills at 100) and starts fresh
because older runs contain no lane history. Completion persists if the player later
changes lanes. It shares the ordinary unlock gate, quiet discovery, claim flow and
dev-mode support.

Homeress requires a score of **60 or higher** before picking up any track coin.
Any physical coin pickup invalidates the run, even when Coal makes it worthless
or Gambler converts it into a losing lottery ticket. A mystery-box jackpot does
not itself count as a coin pickup. Progress is the best eligible score (the bar fills at 60); after
completion, picking up a coin does not revoke the achievement.

Gambliphobic requires **10 missed mystery boxes in one run**. Each uncollected box
counts once after it passes the player. Collected boxes, including forfeited
Gambler lottery boxes, do not count as missed. Run counters reset on restart;
the best missed-box count persists.

Cookie Clicker requires **1,000 lifetime haptics-toggle taps**. Each deliberate tap
on the vibration row in settings or the vibration chip in pause counts once,
in either direction. Loading settings, refreshing controls, muting sound, and
programmatic changes do not count. Existing Cookie Clicker progress and earned
or claimed rewards carry forward; new taps persist under `total_haptic_taps`.
Reset Progress clears the counter. The existing `cookie` achievement id stays
stable so the replacement cannot pay out an already claimed reward again.
These challenges use the same unlock gate, quiet discovery, claim flow,
completed checkmarks, and dev-mode support as the other challenges.

Run notifications are silent, show one badge at a time for 2.8 seconds, and start
at least 10 seconds apart. Pending tiers from the same achievement coalesce into
the highest tier. The compact white candy popup shows a badge, the achievement
name, and its coin reward. A new run gets a 2.2-second grace period. Pausing hides
and preserves an interrupted popup. The same popup shows in the menus and every page
over them (the shop, the wardrobe, settings): an award earned there (the tenth cube, a
thousandth haptics tap) shows at once, above the page, and the next follows 3.4 seconds
later. Awards earned on the results wait for the main menu; the launch shot and the void's
show hold them until they are over. Nothing spills into the next run: starting one drops
what has not been shown. Earned badges persist even if a run is interrupted or stocked
bubbles are later consumed.

## Mystery-box pricing

Purchases use the same loot and 3D opening sequence as collected boxes. The reward
is banked at purchase, and the gift stage presents that exact reward without a
second roll or payment. The displayed payment balance excludes any coin reward
until the opening, preserving the surprise.

Gift rewards use a centred card capped at 360 dp, with room for its spring animation.
The bottom action has a fixed-height slot, and long reward names, amounts and icons
fit together even with enlarged text. There is no skip prompt: the next action (tap to
open, the next box, the menu) shows only after the screen sits untouched for 5 seconds, and
the run-over results wait the same way.
Returning from a purchased box fades to an opaque cover, waits for the gift camera
to exit and the shop to render, then fades the cover away. Input remains blocked
through that handoff; returning never charges or grants another reward.

The existing pity rule forces a non-coin pull after two consecutive coin pulls.
Its long-run reward weights are coins 3/7, cosmetics 4/35, shards 8/35, and bubbles
8/35. Coin rewards average 1,100; four bubbles have a shop value of 480. Cosmetic
value follows the actual uniform-category, then uniform-item selection among
remaining eligible items. Shards have no direct coin price, so their value uses
the average regular cube price, prorated by the shards required for a cube and the
17.5-shard average drop. Exhausted collections use the actual fallback rewards.

All coin prices for cubes, bubble skins and trails are ten times their previous
values, including discovered void cosmetics. Free defaults and shard requirements
stay unchanged. Bubble consumables retain their existing prices.

For a fresh collection the expected value is approximately 1,204.79 coins, rounded
up to **1,300**. A fully completed collection has an expected value of approximately
745.71, rounded up to **800**. The displayed price recalculates from the remaining
collection and always rounds up to a multiple of 100. Secret cosmetics are never
part of this reward pool, including after discovery.

## The void

The bottom shop item appears at 100,000 lifetime coins, or immediately in dev mode. It is a
black card holding a live black hole (a smooth tilted accretion disk, a lensed ring over the
shadow, stars creeping inwards, a faint nebula, a glow creeping round the card's edge), the
void's current line, and the same gold price button as every other card. No progress
towards the discoveries is shown: every offering should feel hopeless.

Paying plays a show on the 3D shop stage (`game.stage.VoidShow`, drawn by
`core.gfx.VoidRenderer`, timed by `core.VoidBeats`). The button punches in, then the shop
sheet drops away and its header fades in place; only the bank pill stays. The cube slips out
of sight (it takes no part in the offering), the sky drains and a black hole opens. Coins arc
out of the bank, which drops by one coin's worth as each leaves, then fall onto the disk and
orbit down, reddening into the horizon. The disk spins up, the stars drain in,
and the hole shrinks to a point of light. It goes supernova: a soft lilac bloom, a cooling core,
soft shockwave rings in the disk's plane and hot shards. A pulsar is left sweeping its beams
through a nebula. The cube is rebuilt from shards, the void types its next line (centred, line
by line) in `ui.VoidShowOverlay`, and the camera returns before the sheet slides back up with
the next offering in place. On the way back the cube eases into the shop's own pose and the
shop's rays keep their normal pace, so nothing snaps when the show hands over. A tap after the blast skips to the return. The GL thread owns the
clock (`Stage.voidClock`), so backgrounding pauses both halves together; touches and Back are
blocked throughout. The shaders compile while the shop sits idle, so the tap never stalls.
Milestone offerings keep the discovery in the dialogue; the cosmetic itself is found in the
wardrobe.

With `n` previous offerings, the next costs `5,000 + 2,500n + 500n²` coins.
Costs rise in clean 500-coin steps, with a defensive cap of one billion coins.

The tenth completed offering reveals the black void cube (300,000 coins), the
twentieth the afterimage trail (500,000), and the thirtieth the event horizon
bubble (750,000).

These are discoveries, not automatic ownership grants. The main shop always keeps
one offering with its current dialogue and next price. Discovered cosmetics appear
only in the wardrobe, where they can be purchased; the main shop has no secret
previews, cosmetic purchase buttons, or tappable question marks. Undiscovered items
have no wardrobe preview or position marker. The three secret cosmetics retain
their mystery ability buttons in the wardrobe, displaying only `???` in the same
white explanation card as ordinary abilities. Rapid toggles cancel the preceding transition.
The original ordinary Void cube is preserved. Further offerings continue
after all three discoveries, with rotating dialogue.

## Developer reset

Dev mode adds a red RESET PROGRESS button after every other shop item. Its native
confirmation sheet covers the whole HUD; Cancel or Back leaves progress untouched.
Confirming clears coins, upgrades, cosmetics, shards, achievements, void progression,
and saved scores, then refreshes the shop and menu immediately. Sound, haptics,
sensitivity, and dev mode are retained. The previous bank saved when entering dev
mode is cleared too, so disabling dev cannot resurrect the deleted balance.
The green achievement-unlocked status is read-only and has no press animation.
Switching dev mode on unlocks the achievements for free, exactly as buying them would: progress
already made is awarded quietly, and everything else is earned as usual.
Achievement tracking, notifications and claims also work in dev mode. Permanent
claim payouts are added to the saved real bank as well as the temporary dev bank,
so turning dev off cannot erase a collected reward. Dev bypasses only the void's
lifetime-coin entry gate; offerings still cost coins and unlock cosmetics in order.

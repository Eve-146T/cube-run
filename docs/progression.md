# Upgrade and mystery-box tuning

Target: roughly **15–25 hours** for a regular player to max permanent upgrades.
Existing levels and owned items are preserved; new prices apply to future purchases.

Prices are rounded to 50 coins: `base × (level + 1)^1.65`. Duration upgrades use
base 750, Rich coins uses 2,400, Even faster starts uses 300 and the other permanent perks use 1,500.

| Upgrade group | Levels | First level | Final level | Total |
| --- | ---: | ---: | ---: | ---: |
| Each of four duration upgrades | 10 | 750 | 33,500 | 143,600 |
| Rich coins (1× → 3×) | 10 | 2,400 | 107,200 | 459,600 |
| Each of three other perks | 5 | 1,500 | 21,350 | 51,500 |
| Even faster starts | 5 | 300 | 4,250 | 10,300 |

All 70 permanent levels cost **1,198,800 coins**. Consumable bubble and Second
Wind prices are unchanged. Developer mode's temporary bank is large enough to
try every upgrade and refills itself below a million coins; leaving it restores the real bank.

Lucky boxes increases road box frequency by 20% per level, up to 2×. It fills
normally empty box slots instead of adding entries to the pickup bag, so other
power-ups and shards keep their original frequency. The score gate still applies.

The reference earning rate is the player's observation: about 5,000 coins per
five minutes at 3×, or 1,000/min. Assuming the same collection skill at 1× gives
about 333/min before Rich coins. Buying Rich coins first, then the remaining
upgrades, takes about **18.4 hours** if two boxes per five minutes contribute
their expected coin rewards. This is a tuning model, not a measured completion
time: collection skill, upgrade order, box frequency, magnet uptime and spending
on cosmetics or consumables change it. Longer player sessions should validate it.

Mystery boxes now have separate, reachable reward bands: 10% cosmetic, 20%
shards, 20% bubbles and 50% coins. After two consecutive coin rewards the next
box must give a non-coin reward; the streak survives app restarts. If a cosmetic
or shard category is exhausted, it falls back to remaining shards or bubbles.
The previous branch ordering made the bubble reward range unreachable.

Coin rewards are 500–1,000 (80%) or 2,000–3,000 (20%). Bubble rewards contain
6–10 (the box price counts them at half value, as if they were 3–5), and shard rewards contain 2–4. Including the two-coin limit, long-run coin
rewards occur in about 3/7 of boxes, averaging about 471 coins per box across
all outcomes (about 189 coins/min at the reference box rate).

A used or expired bubble starts a **6-second gameplay cooldown**; each of the five
Faster bubbles levels takes half a second off, down to 3.5 seconds. Tapping again
during cooldown spends no stock; the HUD shows remaining seconds. Pause freezes
the cooldown, and a new run resets it. Automatic Second Wind protection retains
its existing behavior.

## Collected rewards

Road coins, jackpot winnings and shards enter the saved bank as soon as they
are collected. Jackpot winnings are saved before their animation, while the
HUD counts them in during the show. Run results report those rewards without
paying them again. Returning to the main menu or restarting keeps the rewards
already collected and counts the run, its score and its distance, without
finish achievements. Mystery boxes are kept at pickup
(`Progress.unopenedBoxes`) and open on the next results page. A run kept
with RESUME LATER or interrupted reopens frozen exactly where it was and
goes on with one tap; see `resume.md`. Bubble pickups and the Ocean cube's coin milestones add to
saved bubble stock immediately; activating a bubble spends that stock at once.
The activity flushes reward writes after the game pauses. Zen still keeps no
run rewards.

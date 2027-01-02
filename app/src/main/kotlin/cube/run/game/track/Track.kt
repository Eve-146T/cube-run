package cube.run.game.track

import cube.run.bot.JetDescent
import cube.run.data.Bonus
import cube.run.data.Skins
import cube.run.data.Progress
import cube.run.data.PortalPick
import cube.run.data.Settings
import cube.run.game.JetFlight
import cube.run.game.Lanes
import cube.run.game.Player
import cube.run.game.space.SpaceCoins
import cube.run.game.space.SpaceSections
import cube.run.game.space.SpaceSpacing
import cube.run.game.inverted.InvertedSections
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Dev-mode section cursor. Process-scoped on purpose: RESTART relaunches the
// activity within the same process, so the review cycle resumes where it left off.
private var devSectIdx = 0

/**
 * The track director + lane-walk. Produces the continuous stream of [Row]s:
 * every row leaves a known safe lane ([curSafe]) that only ever moves by at
 * most one between consecutive rows, so the run is dense but always
 * physically solvable. [Sections] are stitched over that stream with
 * tier-gating and random mirroring; coins, bubbles and mystery boxes are laid
 * on the walk lane so they lead you along the guaranteed path.
 *
 * Portals: every so often a portal row is laid; passing it puts the track
 * into a bonus world ([bonus]) for a stretch — a five-lane road, floating
 * pillars, or the normal library over rolling hills / shifting colours —
 * then an exit portal brings the normal road back.
 *
 * Owns the rows' motion and obstacle animation ([scroll]); collision and
 * scoring stay in the game.
 */
class Track(private val rnd: Random, private val fx: ObstacleFactory) {

    val rows = ArrayList<Row>()
    private var pillWorld: PillTestWorld? = null
    val isPillTest: Boolean get() = pillWorld != null

    // row spacing (world units). Tight by default = dense; wider after a jump so you can land.
    private val dodgeGap = 6.5f
    private val jumpRecoverGap = 9.5f
    private val breatherGap = 12f
    /** Rows are born here, fully fogged, and fade in. */
    val spawnZ = -100f

    // ---- lane-walk / director state ----
    private val pendingSteps = ArrayDeque<Int>()
    private var curSafe = 1         // the lane currently guaranteed safe (the walk position)
    private var prevKind = -1       // last spawned step code (drives recovery spacing)
    private var mirror = false
    private var introServed = false
    private var lastSectId = -99
    private var sectsSinceBreather = 0
    private var spawnAcc = 0f
    var rowsSpawned = 0
        private set

    // ---- platforms ----
    private val rampLen = 3.2f
    private var prevPlatLane = -1        // lane of the previous row's platform segment (-1 = none)

    // ---- goodies ----
    private var coinRowsLeft = 0         // rows still to carry coins in the current trail
    private var coinTrailChance = 0.16f  // chance per row to start a new coin trail
    private val pickupMinRows = 12       // a short warm-up before the first pickup
    private var pickupSpacing = 12      // re-rolled after each pickup: 10–18 rows
    private var rowsSincePickup = 0
    private val pickupBag = ArrayDeque<Int>() // every kind appears before the bag repeats
    private var runScore = 0
    private var shardOffers = 0
    /** A red pill came up where it could not play out (a bonus world, a portal queued): it waits for the next good slot. */
    private var pillOwed = false
    /** Rows left in which no portal may open, so a red pill on the road always runs its course in the default world. */
    private var pillHoldRows = 0
    private var jetOffers = 0
    private var boxOffers = 0
    private var bonusBoxProgress = 0
    /** While the jetpack is on, new coin trails are laid at flying height. */
    @Volatile var airCoins = false
    /**
     * Jetpack: where the flight comes down (null without one). Rows on it spawn
     * clear; coins ahead of it fly, coins over the descent come down with you,
     * coins on the runway lie on it, and the line ends with the strip.
     */
    var landing: LandingStrip? = null
    /** Counts jetpack flights: the coins on a flight's line carry its number (Sky Sweeper). */
    var flight = 0

    // ---- portals / bonus worlds ----
    /** The bonus world the road is currently in (Bonus.NONE outside one). */
    var bonus = Bonus.NONE
        private set
    private var bonusRowsLeft = 0
    private var rowsSincePortal = 0
    private var portalPending = Bonus.NONE   // a portal row is queued for the next spawn (-2 = the exit)
    private var wideSafe = 2                 // the walk in the five-lane world
    private var wideDirection = 1
    private var wideRows = 0
    /** Unlocked bonus worlds a portal may open to (set by the game from the best score). */
    var portalPool: List<Int> = emptyList()
    /** The worlds the last portals opened to, oldest first ([PortalPick]); the game seeds it from the save. */
    var portalRecent: List<Int> = emptyList()
    /** Rows between portals (the Portal luck perk shortens it). */
    var portalEvery = 110

    /** Unlocked tier, supplied by the game each spawn (difficulty lives there). */
    var tier = 0
    /**
     * The run's cruising speed (set by the game; boosts like the jetpack's
     * are left out, they end before the rows arrive): low-gravity spacing
     * grows with it.
     */
    var speed = 12.4f
    private var spaceIntro = false   // the first section through the Space portal is its intro
    private var invertedStage = 0    // the Inverted world's visit: 0 the way in, 1 its trick, then calm
    private var headstandNext = true // its tricks take turns, the headstand first
    /** A trick is on in the Inverted world: its gates have opened and not yet closed. */
    private var trickOn = false
    private var cometStep = 0        // where a comet wake's weave has got to

    private fun ml(l: Int) = if (mirror) 2 - l else l

    companion object {
        /** The comet wake's path across the lanes: two coins in each lane it visits. */
        private val COMET_WEAVE = intArrayOf(1, 1, 2, 2, 1, 1, 0, 0)
        /** Coins this close to a pickup along the road are left out (lines are laid 1.5–1.7 apart). */
        const val PICKUP_AIR = 1.8f
        /** Covers a Power-stretched red pill (24 s) at full speed, plus the rows already out in the haze. */
        const val PILL_HOLD_ROWS = 100
        /** A coin's reach for obstacle clearance (its face is a little larger; edges may touch). */
        const val COIN_R = 0.3f
        /** How high a piston pumps and a stomper's block reaches over its cycle (see [scroll]). */
        const val PISTON_TOP = 0.66f
        const val STOMP_TOP = 0.03f + 1.75f + 1f
    }

    /** Start a run: wipe the walk and prefill the track. */
    fun reset(coinTrailChance: Float, hue: Float, initialBonus: Int = Bonus.NONE) {
        rows.clear()
        pendingSteps.clear()
        introServed = false; sectsSinceBreather = 0; lastSectId = -99
        curSafe = 1; prevKind = -1; rowsSpawned = 0
        coinRowsLeft = 0; prevPlatLane = -1
        rowsSincePickup = 0; pickupSpacing = 12; pickupBag.clear(); airCoins = false; landing = null
        runScore = 0; jetOffers = 0; boxOffers = 0; bonusBoxProgress = 0; shardOffers = 0; pillOwed = false; pillHoldRows = 0
        bonus = Bonus.NONE; bonusRowsLeft = 0; rowsSincePortal = 0; portalPending = Bonus.NONE
        spaceIntro = false; cometStep = 0
        invertedStage = 0; headstandNext = true; trickOn = false
        this.coinTrailChance = coinTrailChance
        pillWorld = if (Settings.testPillWorld) PillTestWorld(fx) else null
        pillWorld?.let { it.reset(rows, hue); return }
        if (initialBonus != Bonus.NONE) forceBonus(initialBonus)
        var z = -38f
        var zLast = z
        while (z > spawnZ) {
            if (pendingSteps.isEmpty()) loadNextSection()
            if (bonus == Bonus.SPACE && Step.isVoidSlice(pendingSteps.first()) && prevKind != pendingSteps.first()) lengthenVoid()
            spawnStep(pendingSteps.removeFirst(), z, hue)
            zLast = z
            if (pendingSteps.isEmpty()) loadNextSection()
            z -= gapFor(pendingSteps.first())
        }
        spawnAcc = zLast - spawnZ // steady-state spawning continues exactly one gap later
    }

    /** Steady-state spawning: after the world moved [mv], spawn whatever rows are due. */
    fun spawn(mv: Float, hue: Float, score: Int, dt: Float = 0f) {
        pillWorld?.let { it.spawn(rows, mv, dt, hue); return }
        runScore = score
        spawnAcc += mv
        while (true) {
            if (pendingSteps.isEmpty()) loadNextSection()
            val code = pendingSteps.first()
            if (code != Step.PORTAL && landing?.covers(spawnZ) == true) { // the landing: open road, the section (a pad with its wall) waits
                if (spawnAcc < dodgeGap) break
                spawnAcc -= dodgeGap
                spawnStripRow(spawnZ)
                continue
            }
            val gap = gapFor(code)
            if (spawnAcc >= gap) {
                spawnAcc -= gap
                if (bonus == Bonus.SPACE && Step.isVoidSlice(code) && prevKind != code) lengthenVoid()
                spawnStep(code, spawnZ, hue)
                pendingSteps.removeFirst()
            } else break
        }
    }

    /** A void is beginning in space: give it as many slices as its length at this speed needs (see SpaceSpacing.riftSlices). */
    private fun lengthenVoid() {
        val code = pendingSteps.first()
        var run = 0
        for (c in pendingSteps) if (c == code) run++ else break
        repeat(SpaceSpacing.riftSlices(speed) - run) { pendingSteps.addFirst(code) }
    }

    /** Move every row toward the player, stream it in, advance the animated obstacles, drop rows that passed. */
    fun scroll(mv: Float, time: Float, dt: Float) {
        landing?.let { it.scroll(mv); if (it.gone) landing = null }
        var i = rows.size - 1
        while (i >= 0) {
            val row = rows[i]
            row.alignLaneSpacing(Lanes.w)
            row.z += mv
            row.pop = cube.run.game.world.Fog.appear(row.z) // whole-sized from the start, fading in out of the haze
            for (ob in row.obs) {
                if (ob.sliding && row.z > -26f) ob.x += (ob.slideTo - ob.x) * min(1f, dt * ob.slideRate)
                when (ob.anim) {
                    ObAnim.PISTON -> { // sin > 0: up out of the floor (a wall); sin ≤ 0: sunk (run over it)
                        val h = PISTON_TOP * sin(time * 3.4f + ob.phase)
                        ob.sy = max(0f, h)
                        ob.cy = ob.sy / 2f
                    }
                    ObAnim.SWEEP -> ob.x = sin(time * 2.3f + ob.phase) * row.laneWidth * 1.15f
                    ObAnim.STOMP -> { // hangs high most of the cycle, drops fast, lifts again
                        val s = 0.5f + 0.5f * sin(time * 2.6f + ob.phase)
                        val bottom = 0.03f + 1.75f * sqrt(s)
                        ob.cy = bottom + 0.5f
                    }
                    ObAnim.PENDULUM -> ob.x = sin(time * 2.4f + ob.phase) * row.laneWidth * 1.15f
                }
            }
            // A passed row goes, unless coins it laid far ahead (a gravity ring's long arc) are still to come.
            if (row.z > 12f && row.coins?.any { !it.taken && row.z + it.dz <= 12f } != true) rows.removeAt(i)
            i--
        }
    }

    fun alignLaneSpacing() { for (row in rows) row.alignLaneSpacing(Lanes.w) }

    // ------------------------------------------------------------- portals

    /** The game passed a portal row: the road changes here. Returns the bonus entered, or NONE on the way out. */
    fun crossPortal(row: Row): Int {
        val id = row.portal
        row.portal = Bonus.NONE
        if (row.portalExit) {
            Lanes.count = 3; Lanes.targetW = Lanes.NORMAL_W
            curSafe = curSafe.coerceIn(0, 2)
            return Bonus.NONE
        }
        shapeRoad(id)
        portalRecent = PortalPick.remember(portalRecent, id)
        return id
    }

    /** The road takes bonus world [id]'s shape (the ordinary road for NONE). */
    private fun shapeRoad(id: Int) {
        val world = if (id == Bonus.NONE) null else Bonus.get(id)
        Lanes.count = world?.lanes ?: 3
        Lanes.targetW = world?.laneW ?: Lanes.NORMAL_W
    }

    /** The director's counters a resumed run carries on with (the rows themselves are laid anew). */
    fun checkpoint(): org.json.JSONObject = org.json.JSONObject()
        .put("rowsSpawned", rowsSpawned).put("rowsSincePortal", rowsSincePortal).put("bonusRowsLeft", bonusRowsLeft)
        .put("pickupSpacing", pickupSpacing).put("rowsSincePickup", rowsSincePickup)
        .put("shardOffers", shardOffers).put("jetOffers", jetOffers).put("boxOffers", boxOffers)
        .put("bonusBoxProgress", bonusBoxProgress).put("pillOwed", pillOwed).put("pillHoldRows", pillHoldRows)

    /** After [reset]: pick the counters up where the suspended run left them. */
    fun resume(state: cube.run.data.RunVault.Snapshot) {
        rowsSpawned = maxOf(rowsSpawned, state.int("rowsSpawned"))
        rowsSincePortal = state.int("rowsSincePortal")
        if (bonus != Bonus.NONE) bonusRowsLeft = state.int("bonusRowsLeft", bonusRowsLeft, 1, Bonus.get(bonus).rows)
        pickupSpacing = state.int("pickupSpacing", 12, 10, 18)
        rowsSincePickup = state.int("rowsSincePickup", 0, 0, 18)
        shardOffers = state.int("shardOffers"); jetOffers = state.int("jetOffers"); boxOffers = state.int("boxOffers")
        bonusBoxProgress = state.int("bonusBoxProgress")
        pillOwed = state.bool("pillOwed"); pillHoldRows = state.int("pillHoldRows", 0, 0, PILL_HOLD_ROWS)
    }

    /** Debug: be inside bonus world [id] from the first row (the exit comes after the usual stretch). */
    fun forceBonus(id: Int) {
        beginBonus(id)
        rowsSincePortal = 0
        pendingSteps.clear()
        shapeRoad(id)
    }

    private fun beginBonus(id: Int) {
        bonus = id
        bonusRowsLeft = if (id == Bonus.NONE) 0 else Bonus.get(id).rows
        spaceIntro = id == Bonus.SPACE
        invertedStage = 0
        wideSafe = curSafe + 1 // same physical lane when the two outer lanes unfold
        wideDirection = if (rnd.nextBoolean()) 1 else -1
        wideRows = 0
    }

    // ------------------------------------------------------------- director

    /** Distance to leave before the row that's about to spawn. */
    private fun gapFor(code: Int): Float {
        if (bonus == Bonus.SPACE) return SpaceSpacing.gap(code, prevKind, speed, dodgeGap, breatherGap)
        val recover = when {
            prevKind == -1 -> 0f                      // very first row
            Step.isJump(prevKind) -> jumpRecoverGap   // we were airborne — give room to land
            else -> dodgeGap
        }
        val gap = when {
            code == Step.PORTAL || prevKind == Step.PORTAL || bonus == Bonus.FLOAT -> max(recover, 12f)
            code == Step.EM -> max(recover, breatherGap)
            Step.isTall(code) && Step.isPad(prevKind) -> recover // the wall meets the pad's arc on its way up; a longer gap meets its fall
            code == Step.WIDE || bonus == Bonus.HILLS -> max(recover, jumpRecoverGap)
            else -> recover
        }
        return if (bonus == Bonus.INVERTED && prevKind != -1) InvertedSections.gap(code, prevKind, speed, gap, trickOn) else gap
    }

    /** The section explorer alone shows the section bare: no pickups. Dev mode showers them instead. */
    private fun noPickups() = Settings.performanceCourse || (Settings.testSection >= 0 && !Settings.devMode)

    /** Intro first, an occasional breather, else a weighted pick from the unlocked tiers (bonus worlds have their own pools). */
    private fun pickSection(): Sect {
        Sections.byId(Settings.testSection)?.takeIf { bonus != Bonus.FLOAT || it in Sections.floatPool }?.let { return it }
        if (bonus == Bonus.SPACE) return pickSpaceSection()
        if (bonus == Bonus.INVERTED) return pickInvertedSection()
        if (Settings.devMode && bonus == Bonus.NONE) return Sections.devPool[devSectIdx++ % Sections.devPool.size]
        if (!introServed) { introServed = true; return Sections.intro }
        sectsSinceBreather++
        if (sectsSinceBreather >= 5) { sectsSinceBreather = 0; return Sections.breather }
        var pool = when (bonus) {
            Bonus.HILLS -> Sections.hillPool.filter { it.id != lastSectId }
            Bonus.FLOAT -> Sections.floatPool.filter { it.id != lastSectId }
            Bonus.KALEIDO -> Sections.lib.filter { it.tier <= max(1, tier) && it.id != lastSectId }
            else -> Sections.lib.filter { it.tier <= tier && it.id != lastSectId }
        }
        if (pool.isEmpty()) pool = if (bonus == Bonus.FLOAT) Sections.floatPool else Sections.lib.filter { it.tier <= tier }
        var total = 0f; for (s in pool) total += s.weight
        var r = rnd.nextFloat() * total
        var chosen = pool[pool.size - 1]
        for (s in pool) { r -= s.weight; if (r <= 0f) { chosen = s; break } }
        lastSectId = chosen.id
        return chosen
    }

    /** The Inverted world's visit: its way in, one trick, then calm sections until the exit. */
    private fun pickInvertedSection(): Sect {
        val stage = invertedStage++
        if (stage == 0) return InvertedSections.intro
        if (stage == 1) return (if (headstandNext) InvertedSections.headstand else InvertedSections.lookingGlass).also { headstandNext = !headstandNext }
        val pool = InvertedSections.calmOpen(tier, lastSectId)
        var total = 0f; for (s in pool) total += s.weight
        var r = rnd.nextFloat() * total
        var chosen = pool[pool.size - 1]
        for (s in pool) { r -= s.weight; if (r <= 0f) { chosen = s; break } }
        lastSectId = chosen.id
        return chosen
    }

    private fun pickSpaceSection(): Sect {
        if (spaceIntro) { spaceIntro = false; return SpaceSections.intro }
        val pool = SpaceSections.open(tier, lastSectId)
        var total = 0f; for (s in pool) total += s.weight
        var r = rnd.nextFloat() * total
        var chosen = pool[pool.size - 1]
        for (s in pool) { r -= s.weight; if (r <= 0f) { chosen = s; break } }
        lastSectId = chosen.id
        return chosen
    }

    private fun loadNextSection() {
        // a portal is due: one row of it, then the world changes for the rows behind it
        if (bonus == Bonus.NONE && portalPending == Bonus.NONE && portalPool.isNotEmpty() && !noPickups() &&
            rowsSpawned > 40 && rowsSincePortal >= portalEvery && pillHoldRows <= 0) {
            portalPending = PortalPick.choose(portalPool, portalRecent, rnd)
            pendingSteps.add(Step.PORTAL)
            return
        }
        if (bonus != Bonus.NONE && bonusRowsLeft <= 0 && portalPending == Bonus.NONE) { // time to leave
            portalPending = -2
            pendingSteps.add(Step.PORTAL)
            return
        }
        if (bonus == Bonus.WIDE) { // the five-lane world writes itself: a wandering corridor
            repeat(minOf(6, bonusRowsLeft)) { pendingSteps.add(Step.WIDE) }
            return
        }
        val s = pickSection()
        mirror = s.mirrorable && rnd.nextBoolean()
        for (c in s.steps) pendingSteps.add(c)
    }

    /**
     * A wall only a launch clears needs its pad (or ring) right before it. When the
     * pad is gone (a jetpack's landing cleared it, or the landing opened up between
     * the pad and its wall) the wall is never laid: the row comes in open.
     */
    private fun launchable(code: Int): Int =
        if (Step.isTall(code) && rows.lastOrNull()?.obs?.any { it.type == ObType.PAD } != true) Step.EM else code

    /** Decode one step code into a row at [z], advancing the walk. */
    private fun spawnStep(step: Int, z: Float, baseHue: Float) {
        val code = launchable(step)
        // The original track drifted with distance. Keep neighbouring rows varied
        // within a biome, with each row's colour fixed for its entire lifetime.
        val hue = (baseHue + rowsSpawned * 19f) % 360f
        val obs = ArrayList<Ob>(2)
        var platLane = -1
        if (code == Step.PORTAL) { // the doorway: an open row that flips the world when crossed
            val row = Row(z, obs)
            if (portalPending == -2) { row.portalExit = true; row.portal = bonus; bonus = Bonus.NONE; rowsSincePortal = 0 }
            else { row.portal = portalPending; beginBonus(portalPending) }
            portalPending = Bonus.NONE
            row.safeLane = curSafe
            rows.add(row)
            rowsSpawned++; rowsSincePickup++
            prevKind = Step.PORTAL
            return
        }
        if (code == Step.WIDE) { // a single clear lane sweeps across all five; every third row holds for a beat
            val n = 5
            if (bonusRowsLeft <= 4) {
                // Bring the path back to the centre before the road narrows.
                wideSafe += (2 - wideSafe).coerceIn(-1, 1)
            } else if (wideRows > 0 && wideRows % 3 != 0) {
                if (wideSafe + wideDirection !in 0 until n) wideDirection = -wideDirection
                wideSafe += wideDirection
            }
            wideRows++
            for (l in 0 until n) if (l != wideSafe) obs.add(fx.pillar((l - 2) * Lanes.NORMAL_W, hue))
            curSafe = (wideSafe - 1).coerceIn(0, 2)
            val row = Row(z, obs)
            row.laneCount = n
            row.safeLane = wideSafe
            val list = ArrayList<Coin>(3)
            val cx = (wideSafe - 2) * Lanes.NORMAL_W
            for (k in 0 until 3) {
                val dz = -1.6f - k * 1.5f
                list.add(Coin(cx, if (airCoins) jetY(z + dz, 0.5f) else 0.5f, dz, restY = 0.5f).also { if (airCoins) it.flight = flight })
            }
            row.coins = list
            layPickup(row, code)
            rows.add(row)
            clearAroundPickups()
            clearCoinsInObstacles()
            rowsSpawned++; rowsSincePickup++
            bonusRowsLeft--
            prevKind = code
            return
        }
        when {
            code == Step.EM -> { /* open row — a beat of rest */ }
            code == Step.CF -> { /* open row — coins in every lane (layCoins) */ }
            InvertedSections.isTwist(code) -> trickOn = InvertedSections.opens(code) // open row: a twist gate (row.twist)
            code == Step.JP -> obs.add(fx.wall(hue))
            code == Step.DK -> obs.add(fx.over(hue))
            code == Step.VD -> fx.addTar(0, 2, hue, obs)
            code == Step.PS -> { // pistons in every lane, phase-staggered: jump, or run over a sunk one
                val base = rowsSpawned * 0.9f
                for (l in 0..2) obs.add(fx.piston(l, hue, base + l * 2.1f))
            }
            code == Step.SW -> obs.add(fx.sweeper(hue, rowsSpawned * 1.3f))
            code == Step.TW -> fx.tallWall(hue, obs)
            code == Step.PM -> obs.add(fx.pendulum(hue, rowsSpawned * 1.5f))
            code in 20..22 -> { // slide: a pillar drifts into a lane (closing gate)
                val target = ml(code - 20)
                if (curSafe == target) curSafe = if (target == 1) (if (rnd.nextBoolean()) 0 else 2) else 1
                val from = when {
                    target == 1 -> if (curSafe == 0) 2 else 0
                    else -> 1
                }
                obs.add(fx.slider(from, target, hue))
            }
            code in 10..12 -> { // feint: a lone pillar, two lanes stay safe
                var block = ml(code - 10)
                if (block == curSafe) block = if (curSafe == 0) 1 else curSafe - 1 // never block where we stand
                obs.add(fx.pillar(fx.laneX(block), hue))
            }
            code in 50..52 -> fx.addSegsExcept(ml(code - 50), hue, obs, over = false) // hurdle window
            code in 60..62 -> fx.addSegsExcept(ml(code - 60), hue, obs, over = true)  // duck window
            code in 70..72 -> { // hurdle gate: the inviting gap is sealed by a pillar — jump the wall
                var block = ml(code - 70)
                if (block == curSafe) block = if (curSafe == 0) 1 else curSafe - 1
                fx.addSegsExcept(block, hue, obs, over = false)
                obs.add(fx.pillar(fx.laneX(block), hue))
            }
            code in 80..82 -> { // pincer: pillars sweep in from both flanks; the walk moves to the eye
                val safe = walkTo(ml(code - 80))
                for (b in 0..2) {
                    if (b == safe) continue
                    val side = if (b > safe) 1f else -1f
                    obs.add(fx.pillar(fx.laneX(b) + side * Lanes.NORMAL_W * 1.6f, hue, sliding = true, slideTo = fx.laneX(b), slideRate = 2.6f))
                }
            }
            code in 110..112 -> { // stompers: the walk lane is clear, the other two get slamming blocks
                val safe = walkTo(ml(code - 110))
                var k = 0
                for (b in 0..2) {
                    if (b == safe) continue
                    obs.add(fx.stomper(b, hue, rowsSpawned * 0.8f + k * 3.1f)); k++
                }
            }
            code in 120..122 -> fx.addTarExcept(walkTo(ml(code - 120)), hue, obs) // tar window
            code in 130..132 -> { // platform climb: ramp up in the walk lane, pillars everywhere else
                val l = walkTo(ml(code - 130))
                platLane = l
                obs.add(fx.platform(l, hue, dodgeGap, if (prevPlatLane == l) 0f else rampLen))
                fx.addOneOpen(l, hue, obs)
            }
            code in 140..142 -> { // platform: the high road; ramped when it starts or shifts lane
                val l = walkTo(ml(code - 140))
                platLane = l
                obs.add(fx.platform(l, hue, dodgeGap, if (prevPlatLane == l) 0f else rampLen))
            }
            code in 150..152 -> obs.add(fx.pad(walkTo(ml(code - 150)), hue))          // bounce pad on the walk lane
            code in 200..202 -> { // meteor shower: boulders land beside the walk lane
                val safe = walkTo(ml(code - 200))
                for (b in 0..2) if (b != safe) obs.add(fx.meteor(b, hue))
            }
            code == Step.RF -> fx.addRift(hue, obs)                                     // a slice of a rift
            code in 210..212 -> obs.add(fx.ring(walkTo(ml(code - 210)), hue))         // gravity ring on the walk lane
            code == Step.HW -> fx.hull(hue, obs)                                       // a station hull: ride the ring over it
            code == Step.CT -> { /* open row — a comet's wake of coins (layCoins) */ }
            else -> fx.addOneOpen(walkTo(ml(code)), hue, obs)                          // dodge
        }
        val row = Row(z, obs)
        row.safeLane = curSafe
        if (InvertedSections.isTwist(code)) row.twist = code
        row.needsLaunch = Step.isTall(code)
        // A void's later slices continue it: one hazard, one row of the stretch, one point.
        val continued = Step.isVoidSlice(code) && prevKind == code
        row.scoreless = continued
        layCoins(row, code, platLane, continued)
        layPickup(row, code)
        row.alignLaneSpacing(Lanes.w)
        prevPlatLane = platLane
        rows.add(row)
        clearAroundPickups()
        clearCoinsInObstacles()
        rowsSpawned++
        rowsSincePickup++
        rowsSincePortal++
        if (pillHoldRows > 0) pillHoldRows--
        if (bonus != Bonus.NONE && !continued) bonusRowsLeft--
        prevKind = code
    }

    /**
     * Leave the air around a pickup empty so it never hides in a coin line:
     * no coin within one coin slot of it, ahead, behind or in a lane beside it.
     * Its neighbours' coins can reach it too, so the newest rows are checked
     * against each other as each one is laid.
     */
    private fun clearAroundPickups() {
        val from = max(0, rows.size - 3)
        for (i in from until rows.size) {
            val p = rows[i]
            if (p.pickup == Pickup.NONE) continue
            val pz = p.z + Row.PICKUP_DZ
            val reachX = p.laneWidth * 1.5f
            for (j in from until rows.size) {
                val r = rows[j]
                r.coins?.removeAll { kotlin.math.abs(r.z + it.dz - pz) < PICKUP_AIR && kotlin.math.abs(it.x - p.pickupX) < reachX }
            }
        }
    }

    /** A coin laid inside an obstacle (or where a moving one will pass through it) is left out. */
    private fun clearCoinsInObstacles() {
        for (i in max(0, rows.size - 3) until rows.size) {
            val r = rows[i]
            r.coins?.removeAll { coinClearY(it.x, it.y, r.z + it.dz) != it.y }
        }
    }

    /**
     * The nearest height to [y] where a coin at [x] and world [z] is clear of every
     * obstacle: [y] itself when nothing is there, else just over the obstacle (or
     * under an overhead bar, if that is nearer). A moving obstacle counts
     * everywhere it moves.
     */
    fun coinClearY(x: Float, y: Float, z: Float): Float {
        var out = y
        for (row in rows) {
            if (z > row.z + 2f || z < row.z - 8f) continue // a platform reaches its length back from its front
            for (ob in row.obs) {
                if (!inFootprint(row, ob, x, z)) continue
                val lo = if (ob.anim == ObAnim.PISTON || ob.anim == ObAnim.STOMP || ob.type == ObType.PLAT) 0f else ob.bottom
                val hi = when (ob.anim) { ObAnim.PISTON -> PISTON_TOP; ObAnim.STOMP -> STOMP_TOP; else -> ob.top }
                if (out - COIN_R >= hi || out + COIN_R <= lo) continue
                out = if (lo > COIN_R * 2f && out < (lo + hi) / 2f) lo - COIN_R else hi + COIN_R
            }
        }
        return out
    }

    /** Whether a coin at [x], world [z], is within reach of [ob] along the road and across it. */
    private fun inFootprint(row: Row, ob: Ob, x: Float, z: Float): Boolean {
        if (ob.pit || (ob.type != ObType.SOLID && ob.type != ObType.PLAT)) return false
        val along = if (ob.type == ObType.PLAT) z < row.z + COIN_R && z > row.z - ob.sz - COIN_R
            else kotlin.math.abs(z - row.z) < ob.sz / 2f + COIN_R
        if (!along) return false
        val reach = ob.sx / 2f + COIN_R
        return when {
            ob.anim == ObAnim.SWEEP || ob.anim == ObAnim.PENDULUM -> true // they swing across the whole road
            ob.sliding -> x > min(ob.x, ob.slideTo) - reach && x < max(ob.x, ob.slideTo) + reach
            else -> kotlin.math.abs(x - ob.x) < reach
        }
    }

    /**
     * Height of the jet coin line at world z: cruising height ahead of the
     * descent, on the cube's own path down it, ground level on the runway.
     */
    private fun jetY(z: Float, restY: Float): Float {
        val strip = landing ?: return Player.FLY_Y
        return restY + (Player.FLY_Y - restY) * JetDescent.height(strip.progressAt(z))
    }

    /**
     * How high the cube has climbed when it meets world z just after take-off
     * (Player eases up to its cruising height at a rate of 4 per second while
     * the boost winds up), so the first lifted coins sit where it can take them.
     */
    private fun climbY(z: Float, restY: Float): Float {
        val t = -z / (speed * (1f + JetFlight.SPEED_UP * 0.4f))
        return restY + (Player.FLY_Y - restY) * (1f - kotlin.math.exp(-4f * t))
    }

    /** The jet coin line runs from the pickup down to touchdown; the landing's checkerboard takes over from there. */
    private fun jetLine(z: Float): Boolean = airCoins && landing.let { it == null || z > it.touchZ }

    /** The jet line's three coins for a row at [z], those that come before touchdown. */
    private fun jetLineCoins(row: Row, z: Float, x: Float, rest: Float): ArrayList<Coin> {
        val touch = landing?.touchZ ?: Float.NEGATIVE_INFINITY
        val list = ArrayList<Coin>(3)
        for (k in 0 until 3) { val dz = -1.6f - k * 1.5f; if (z + dz > touch) list.add(Coin(x, jetY(z + dz, rest), dz, restY = rest).also { it.flight = flight }) }
        return list
    }

    private fun groundCoinY(): Float = 0.5f + if (bonus == Bonus.FLOAT) Player.HOVER_Y - 0.45f else 0f

    /** A row of the landing strip: open road, the last of the jet line, and the checkerboard once it is due. */
    private fun spawnStripRow(z: Float) {
        val row = Row(z, ArrayList(0))
        if (bonus == Bonus.WIDE) { row.laneCount = 5; row.safeLane = wideSafe } else row.safeLane = curSafe
        if (jetLine(z)) row.coins = jetLineCoins(row, z, row.safeX(), groundCoinY())
        val strip = landing
        if (strip != null && !strip.gridLaid && z - dodgeGap < strip.touchZ) layGrid(row, strip)
        row.alignLaneSpacing(Lanes.w)
        rows.add(row)
        rowsSpawned++
        prevKind = Step.EM
    }

    /** The landing's checkerboard: coins on the ground in every other lane, alternating, from touchdown to the strip's end. */
    private fun layGrid(row: Row, strip: LandingStrip) {
        strip.gridLaid = true
        val coins = row.coins ?: ArrayList<Coin>().also { row.coins = it }
        val y = groundCoinY()
        var k = 0
        while (strip.gridZ(k) >= strip.endZ + 1f) {
            for (l in 0 until row.laneCount) if (strip.coinAt(k, l)) {
                val x = (l - (row.laneCount - 1) / 2f) * row.laneWidth
                coins.add(Coin(x, y, strip.gridZ(k) - row.z, restY = y))
            }
            k++
        }
    }

    /**
     * A flight just began: rows already laid in its landing zone (still far off
     * in the haze) lose their hazards and pickups, and the checkerboard goes
     * down if it is due already. A pad cleared away takes the walls only it
     * could carry you over with it.
     */
    fun clearStrip() {
        val strip = landing ?: return
        var nearest: Row? = null
        var padGone = false
        for (row in rows.sortedByDescending { it.z }) { // near to far: a pad comes before its walls
            if (row.portal == Bonus.NONE && strip.covers(row.z)) {
                if (row.obs.any { it.type == ObType.PAD }) padGone = true
                row.obs.clear()
                row.pickup = Pickup.NONE
                row.coins?.removeAll { row.z + it.dz <= strip.touchZ }
                if (nearest == null || row.z > nearest.z) nearest = row
            } else if (row.obs.any { it.type == ObType.PAD }) padGone = false
            else if (row.needsLaunch) { if (padGone) row.obs.clear() }
            else if (row.obs.isNotEmpty() && row.z < strip.endZ) padGone = false
        }
        nearest?.let { if (rows.any { r -> r.z < strip.touchZ }) layGrid(it, strip) } // otherwise the spawning lays it
    }

    /** Jetpack on: every coin ahead rises onto the flight line (cruise, descent or runway, by where it will be met). */
    fun liftCoins() {
        val end = landing?.touchZ ?: Float.NEGATIVE_INFINITY
        for (row in rows) {
            if (row.z > -4f || row.z <= end) continue
            val coins = row.coins
            if (coins == null) row.coins = jetLineCoins(row, row.z, row.safeX(), 0.5f).onEach { it.y = min(it.y, climbY(row.z + it.dz, it.restY)) }
            else {
                for (c in coins) if (!c.taken) {
                    c.y = min(jetY(row.z + c.dz, c.restY), climbY(row.z + c.dz, c.restY))
                    // Only the walk lane joins the flight's line: a coin field's other lanes fly too, as a bonus.
                    if (kotlin.math.abs(c.x - row.safeX()) < row.laneWidth / 2f) c.flight = flight
                }
            }
        }
    }

    /** Jetpack off: anything still in the air ahead settles back to where it belongs. */
    fun dropCoins() {
        for (row in rows) {
            if (row.z > -3f) continue
            row.coins?.let { for (c in it) if (!c.taken) c.y = c.restY }
        }
    }

    /** Move the walk toward [wanted], at most one lane; returns the new safe lane. */
    private fun walkTo(wanted: Int): Int {
        curSafe = wanted.coerceIn(curSafe - 1, curSafe + 1).coerceIn(0, 2)
        return curSafe
    }

    /**
     * Coins come in trails of a few rows at a time, always on the walk lane: an
     * arc over jump rows, a low run under duck rows, a line trailing every other row.
     */
    private fun layCoins(row: Row, code: Int, platLane: Int, continued: Boolean = false) {
        val x = fx.laneX(curSafe)
        val coins = ArrayList<Coin>(5)
        if (bonus == Bonus.SPACE && !jetLine(row.z) && SpaceCoins.lay(row, code, x, continued, speed, coins) { fx.laneX(COMET_WEAVE[cometStep++ % COMET_WEAVE.size]) }) return
        val hover = if (bonus == Bonus.FLOAT) Player.HOVER_Y - 0.45f else 0f
        if (jetLine(row.z)) { // jetpack: a line every row, cruising or coming down
            row.coins = jetLineCoins(row, row.z, x, 0.5f + hover)
            return
        }
        if (code == Step.CF) { // coin field: a long line in every lane
            for (l in 0..2) { val lx = fx.laneX(l); for (k in 0 until 4) coins.add(Coin(lx, 0.5f + hover, -k * 1.5f)) }
            row.coins = coins
            return
        }
        if (Step.isPad(code)) { // the bounce always pays: a high arc after the pad
            coins.add(Coin(x, 1.6f, -2.2f)); coins.add(Coin(x, 2.5f, -3.8f)); coins.add(Coin(x, 2.9f, -5.4f)); coins.add(Coin(x, 2.5f, -7.0f))
            row.coins = coins
            return
        }
        if (platLane >= 0) { // the high road always pays: a line along the roof (past the ramp)
            val px = fx.laneX(platLane)
            val y = ObstacleFactory.PLAT_TOP + 0.5f
            if (prevPlatLane != platLane) { coins.add(Coin(px, y, -4.2f)); coins.add(Coin(px, y, -5.6f)) }
            else { coins.add(Coin(px, y, -1.2f)); coins.add(Coin(px, y, -3.0f)); coins.add(Coin(px, y, -4.8f)) }
            row.coins = coins
            return
        }
        if (Step.isTall(code)) return // you're mid-bounce here: the pad's arc already covers it
        if (coinRowsLeft <= 0) {
            val chance = if (bonus != Bonus.NONE) 1f else coinTrailChance
            if (rnd.nextFloat() < chance) coinRowsLeft = 3 + rnd.nextInt(4) else return
        }
        coinRowsLeft--
        when {
            Step.isJump(code) -> { // an arc over the obstacle — collected by the jump that clears it
                coins.add(Coin(x, 1.35f, 1.7f)); coins.add(Coin(x, 1.75f, 0f)); coins.add(Coin(x, 1.35f, -1.7f))
            }
            Step.isDuck(code) -> { // hugging the floor under the bar — collected by the roll
                coins.add(Coin(x, 0.36f, 1.4f)); coins.add(Coin(x, 0.36f, 0f)); coins.add(Coin(x, 0.36f, -1.4f))
            }
            code == Step.EM -> for (k in 0 until 5) coins.add(Coin(x, 0.5f + hover, -k * 1.5f)) // a long free line
            else -> { // a short line just past the row, in the lane you must be in anyway
                coins.add(Coin(x, 0.5f + hover, -1.6f)); coins.add(Coin(x, 0.5f + hover, -3.1f)); coins.add(Coin(x, 0.5f + hover, -4.6f))
            }
        }
        row.coins = coins
    }

    /**
     * Regular pickups on the walk lane. A shuffled bag prevents any one kind
     * from disappearing for a whole run; Lucky boxes fills normally skipped box slots.
     * Red Pill slots only materialize from a score of 600, then 1 in 30 times, in every ordinary run
     * including developer mode. A pill only lands in the default world with no portal queued (one
     * that comes up elsewhere waits for the next such slot, so the rate stays the same), and then
     * holds portals back until its effect is over.
     */
    private fun layPickup(row: Row, code: Int) {
        if (cube.run.BuildConfig.DEBUG && cube.run.BuildConfig.JACKPOT_TEST_WORLD) return
        if (noPickups() || Step.isPlatform(code) || Step.isPad(code) || Step.isTall(code) || code == Step.RF || bonus == Bonus.FLOAT) return
        if (bonus == Bonus.INVERTED && (trickOn || InvertedSections.isTwist(code))) return // a trick is enough to take in
        val galore = Settings.devMode // dev mode: a pickup every few rows, boxes included, so everything can be tried
        if (!galore && (rowsSpawned < pickupMinRows || rowsSincePickup < pickupSpacing)) return
        if (galore && rowsSincePickup < 3) return
        if (pickupBag.isEmpty()) {
            val kinds = arrayListOf(Pickup.MAGNET, Pickup.MULT, Pickup.JET, Pickup.BUBBLE, Pickup.BOX, Pickup.RED_PILL, Pickup.SHARD_EMBER)
            pickupBag.addAll(kinds.shuffled(rnd))
        }
        if (pillOwed && pillFits()) { layPill(row); return }
        val kind = pickupBag.removeFirst()
        // Empty slots still consume the normal spacing: neither gated nor
        // skipped rare pickups turn into extra magnets, multipliers or bubbles.
        val zen = Progress.zenRun || Progress.skin == Skins.ZEN_ID
        row.pickup = if (zen && (kind == Pickup.BOX || Pickup.shardType(kind) >= 0)) Pickup.NONE else when (kind) {
            Pickup.RED_PILL -> if (runScore >= 600 && rnd.nextInt(30) == 0) {
                if (pillFits()) { layPill(row); return } else { pillOwed = true; Pickup.NONE }
            } else Pickup.NONE
            Pickup.SHARD_EMBER -> if ((galore || runScore >= 100) && ++shardOffers % 2 == 0) Pickup.SHARD_EMBER + rnd.nextInt(3) else Pickup.NONE
            Pickup.JET -> if ((galore || runScore >= 100) && ++jetOffers % 2 == 0) kind else Pickup.NONE
            Pickup.BOX -> {
                if (!galore && runScore < 100) Pickup.NONE
                else if (++boxOffers % 2 == 0) kind
                else {
                    // One fifth of the skipped slots per level: ×1.2 through ×2, with no
                    // extra bag entries or random draws to dilute/change the other pickups.
                    bonusBoxProgress += Progress.level(Progress.LUCKYBOX).coerceIn(0, Progress.LUCKYBOX.max)
                    if (bonusBoxProgress >= Progress.LUCKYBOX.max) {
                        bonusBoxProgress -= Progress.LUCKYBOX.max
                        kind
                    } else Pickup.NONE
                }
            }
            else -> kind
        }
        rowsSincePickup = 0
        pickupSpacing = rnd.nextInt(10, 19)
        row.pickupX = row.safeX()
    }

    private fun pillFits() = bonus == Bonus.NONE && portalPending == Bonus.NONE

    private fun layPill(row: Row) {
        row.pickup = Pickup.RED_PILL
        pillOwed = false
        pillHoldRows = PILL_HOLD_ROWS
        rowsSincePickup = 0
        pickupSpacing = rnd.nextInt(10, 19)
        row.pickupX = row.safeX()
    }
}

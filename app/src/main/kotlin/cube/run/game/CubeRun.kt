package cube.run.game

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g3d.Environment
import com.badlogic.gdx.graphics.g3d.ModelBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import cube.run.BuildConfig
import cube.run.core.Gdx3DGame
import cube.run.core.GameSession
import cube.run.core.Stage
import cube.run.core.SoundFx
import cube.run.core.Haptics
import cube.run.data.Skins
import cube.run.game.track.Ob
import com.badlogic.gdx.math.Vector3
import cube.run.data.Bonus
import cube.run.data.BubbleSkins
import cube.run.data.Progress
import cube.run.data.RunVault
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.data.Stats
import cube.run.game.stage.GiftStage
import cube.run.game.stage.Showcase
import cube.run.game.space.SpaceWorld
import cube.run.game.inverted.InvertedWorld
import cube.run.game.track.Coin
import cube.run.game.track.ZenDissolve
import cube.run.game.track.Debris
import cube.run.game.track.ObType
import cube.run.game.track.ObstacleFactory
import cube.run.game.track.Pickup
import cube.run.game.track.Row
import cube.run.game.track.Track
import cube.run.game.track.TrackRenderer
import cube.run.game.world.Fog
import cube.run.game.world.Scenery
import cube.run.game.world.WorldRunner
import cube.run.core.gfx.WorldBend
import cube.run.core.hsvInto
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Cube Run — 3-lane endless runner. The world rushes toward the camera;
 * swipe LEFT/RIGHT to snap lanes, UP to jump, DOWN to roll (on the ground)
 * or slam (mid-air). Double-tap to pop a bubble shield (if you have one).
 *
 * This class is the conductor: it owns the run state (started / dead), routes
 * input, resolves collisions + pickups + scoring against the [Track], and
 * hands everything else to its pieces:
 *  - [Track] + [TrackRenderer] — the lane-walk director and how it looks
 *  - [Player] — physics (platforms, bounces, jetpack flight), pose, skin, trail
 *  - [Bubble] — the shield; [PowerUps] — magnet / 2× / jetpack timers + HUD bars
 *  - [Difficulty] + [FireBoost] — speed / tier and the opening boost button
 *  - [WorldRunner] + [Scenery] — the worlds, their sky and roadside, the gates
 *  - [RunCamera] — the chase rig; [RunFx] — every sound / flash / burst
 *  - [Jackpot] — the Gambler's jackpot show, which holds the run while it plays
 *  - [GiftStage] / [Showcase] — the 3D stages the run-over and wardrobe screens use
 *
 * +1 per row (2× with the multiplier), near-miss bonus for shaving an
 * obstacle; coins and shards are banked when collected, and mystery boxes
 * open after the run.
 */
class CubeRun(session: GameSession, @Transient private var autoStart: Boolean = false, @Transient private val idleBotStart: Boolean = false, launchOpening: Boolean = false, openingClock: cube.run.intro.OpeningClock? = null,
              @Transient private val firstWorld: Int? = null,
              /** A run kept for later: the app opens straight into it, frozen until a tap (see [thaw]). */
              @Transient private var thawing: RunVault.Snapshot? = null) : Gdx3DGame(session) {

    // Fields marked @Transient are the host's, not the run's: a frozen run (FrozenRun) leaves them as they are.
    @Transient private val opening = CubeOpening(launchOpening, openingClock)
    @Transient override val hasLaunchOpening = launchOpening
    @Transient var onOpeningProgress: ((Float) -> Unit)? = null
    fun finishOpening() { opening.finish() }

    private val tmpCol = Color()
    private val phasePosition = Vector3()

    private class CourseRandom : Random() {
        private var course = Settings.performanceCourse
        private var source = if (course) Random(73) else Random(System.nanoTime())
        override fun nextBits(bitCount: Int) = source.nextBits(bitCount)
        fun reset() {
            val selected = Settings.performanceCourse
            if (selected) source = Random(73)
            else if (course) source = Random(System.nanoTime())
            course = selected
        }
    }
    private val rnd = CourseRandom()
    private val obstacles = ObstacleFactory(rnd)
    private val track = Track(rnd, obstacles)
    private val trackArt = TrackRenderer(this)
    private val debris = Debris(this)
    private val zenDissolve = ZenDissolve(this)
    private val player = Player(this, rnd)
    private val bubble = Bubble(this)
    private var shownBubbleCooldown = 0
    private val powerUps = PowerUps()
    private val redPill = RedPill()
    private val difficulty = Difficulty()
    private val fire = FireBoost(this, difficulty)
    private val startWarp = StartWarp()
    private val scenery = Scenery(this, rnd)
    private val worlds = WorldRunner(this, scenery, rnd)
    init { scenery.biome.prebuild(firstWorld) }
    // Built on the GL thread when the scene first starts: its voxel planets take a good part of
    // the launch intro's budget if the main thread builds them inside onCreate.
    internal val space by lazy { SpaceWorld(this) }
    private val inverted = InvertedWorld(this)
    private var lastPx = 0f          // the cube's x last frame (the space camera banks with its glide)
    @Transient private val gift = GiftStage(this)
    @Transient private val showcase = Showcase(this, player, bubble)
    private val fx = RunFx(this, rnd)
    private val jackpot = Jackpot(this, rnd)
    private val voidFall = VoidFall()
    private val fallSeen = Vector3()  // where the falling cube is on screen
    private lateinit var rig: RunCamera
    @Transient private var shopMenuIntroT = 0f

    // ---- run state ----
    @Transient private val idlePilot = IdlePilot()
    @Transient private var initialInteraction = 0
    @Volatile private var started = false
    private var dead = false
    private var spd = 4.5f
    private var launchSpeed = 4.5f
    private var dist = 0f
    private var rowsPassed = 0
    private var curTier = 0          // last tier reached (a chime marks each unlock)
    private var runT = 0f            // seconds alive this run (a resumed run carries its time on)
    private var rampFrom = 0f        // runT when the start ease began: the launch, or the resume
    private var lastCheckpointT = 0f // runT of the last checkpoint (see checkpoint)
    private var resumes = 0          // how many times this run has been continued
    private var statsFlushT = 0f     // runT of the last lifetime-stats write
    private var countedTakeOffs = 0  // the player's take-offs / rolls already in Stats
    private var countedRolls = 0
    private var startGateRunT = -1f  // Stage Fright starts when the gate actually passes the cube
    private var introT = 0f          // seconds since launch (the menu shot's swoop in)
    private var introAtStart = 0f    // where the swoop was when the run began (the start eases on from there)
    private var skyBlend = 0f        // 1 → 0: the stage's sky fading back into the world's after a page closes
    private var bonus = Bonus.NONE   // the bonus world we are in
    private var kaleido = 0f         // eased 0..1: the Kaleidoscope's colour cycling + sway
    private var kaleidoHue = 0f
    private var coinsRunF = 0.0     // preserve fractional Rich coins / Gold rewards
    private var lottery = Lottery(rnd)
    private var runBubble = BubbleSkins.get(0)
    private var jetBoost = 0f        // eased 0..1: how much of the jetpack's speed boost is on
    private lateinit var jetFlight: JetFlight
    private var jetGroundT = 0f      // dev: seconds on the ground since the last flight (Settings.testJetEvery)

    // ---- death: let the crash animation play before the run-over screens ----
    private val deathAnimTime = 1.5f
    private var deathT = 0f
    private var gameOverShown = false

    // ---- style points: tap mid-air for an ascending combo (purely for flair) ----
    private var styleCombo = 0
    private var runSkin = Skins.get(0)
    /** The Zen cube is out: obstacles melt away; only Monk counts. */
    private var zen = false
    private var zenStreak = 0
    private val zenCeiling = 0.4f     // the auto-climb rests at an unhurried pace
    /** The Ghost's slips used this run, out of [Skins.PHASES_PER_RUN]. */
    private var phasesUsed = 0
    private var groundObstacle: Ob? = null
    private var lastTapT = -9f       // for double-tap detection (bubble activation)

    // ---- goodies ----
    private var coinsRun = 0         // collected this run (already banked by the session)
    private var lastCollectedBox: Row? = null
    // Separate from the course generator: poison rolls do not change obstacle layouts.
    private var coalRandom: Random = Random.Default
    private var toxicRandom: Random = Random.Default
    private var boxesRun = 0         // mystery boxes collected this run (opened on the run-over screens)
    private var coinStreak = 0       // consecutive pickups without a miss (the milestone chimes)
    private var coinPitch = 0        // rising coin pitch; resets after a short gap without a coin
    private var lastCoinT = -9f
    private val nearMissBonus = 2
    /** Pound Magnet: how far ahead a slam reaches for coins. */
    private val poundReach = 10f
    /** Slow Motion: the road's speed while the bubble is up. */
    private val bubbleSlowSpeed = 0.7f
    private var bubbleSlow = 0f      // eased 0..1: how much of Slow Motion is on
    // ---- Sky Sweeper: every coin on one flight's line ----
    private var sweepFlight = 0      // the flight being judged (Track.flight), 0 = none
    private var sweepClean = false   // no coin of its line has slipped past yet
    private var sweepTaken = 0
    private var scoreBoostShown = false

    // smooth-control gesture state (positional steering within one continuous touch)
    private var smoothAnchorX = 0f
    private var smoothAnchorLane = 1
    /** Last told to the HUD: the pause chip is hidden while the cube is down. */
    private var pausable = true
    private var smoothVAccum = 0f
    private var sideBounces = 0
    private var smoothWall = 0

    /**
     * Count the same edge contact that plays the visible bonk. Classic input
     * emits once per swipe segment; smooth input calls this only on wall entry.
     * Do not debounce using simulation time: Android can queue several separate
     * flicks before one GL frame, and slow motion must not discard real touches.
     */
    private fun sideBounce(dir: Int) {
        // Outer Space has no walls: the cube rolls on off the edge (see tick).
        if (bonus == Bonus.SPACE && live() && !player.flying) { player.stepOff(dir); return }
        player.bonk(dir)
        sideBounces++
        Progress.recordRunProgress(session.score, sideBounces)
    }

    /** Obstacles and the cube's classic skin key off the current world's hue. */
    private fun worldHue() = worlds.hue

    /** The middle of the two-tone road new rows stand on; Outer Space paints its own road. */
    private fun roadHue(bonus: Int) = if (bonus == Bonus.SPACE) Float.NaN else worlds.spawnWorld.floorH + 7f

    /** Only the world on screen is uploaded before the first scene frame; the others follow in [tick]. */
    override fun prepareSceneResources() { scenery.biome.prepare(worlds.world) }
    @Transient private var biomesReady = false

    override fun init() {
        Stage.reset()
        initialInteraction = Stage.interactions.get()
        Lanes.reset(); Terrain.reset()
        setTerrain { z -> Terrain.y(z) }
        zen = false; zenStreak = 0; Progress.zenRun = false
        worlds.reset(firstWorld)
        scenery.init(worlds.world)
        scenery.space = space
        bgTop.set(worlds.skyTop); bgBottom.set(worlds.skyBottom)
        player.init(worldHue(), time)
        bubble.init()
        scenery.spawnStartGate(hsvInto(tmpCol, worldHue() + 180f, 0.7f, 1f))
        rig = RunCamera(cam)
        jetFlight = JetFlight(track, player)
        if (hasLaunchOpening) { introT = 1.8f; rig.intro = 0f }
        cam.position.set(0f, 3.7f, 6.4f)
        cam.lookAt(0f, 1.0f, -8f)
        cam.update()
        if (opening.active) {
            player.update(0f, 0f, time, worldHue(), trail = false, groundH = 0f)
            opening.pose(player, cam, worldHue())
            bgTop.set(CubeOpening.INK); bgBottom.set(CubeOpening.INK)
        }
        session.setBubbles(Progress.bubbles)
        session.setWorld(worlds.world.name)
    }

    /** GL-thread navigation: reset the run, retaining renderer allocations and the live surface. */
    fun resetToMenu() {
        // Leaving a run behind quits it, unless it was just kept to continue (suspendRun).
        if (started && !suspended) RunVault.clear()
        suspended = false
        lastCollectedBox = null
        finishRendererStartup()
        idlePilot.stop()
        opening.finish()
        if (gift.active) gift.exit()
        if (showcase.active) showcase.exit(bgTop, bgBottom)
        jackpot.reset()
        Stage.reset(); Lanes.reset(); Terrain.reset()
        initialInteraction = Stage.interactions.get()
        autoStart = false; started = false; dead = false; gameOverShown = false
        spd = 0f; dist = 0f; rowsPassed = 0; curTier = 0; runT = 0f; deathT = 0f
        voidFall.reset()
        introT = 1.8f; introAtStart = 0f; skyBlend = 0f; bonus = Bonus.NONE
        kaleido = 0f; kaleidoHue = 0f; jetBoost = 0f; jetGroundT = 0f; bubbleSlow = 0f; sweepFlight = 0; padWall = null
        phasesUsed = 0; groundObstacle = null
        zen = false; zenStreak = 0; Progress.zenRun = false; difficulty.ceiling = 1f; calmWash = 0f
        styleCombo = 0; sideBounces = 0; smoothWall = 0; smoothVAccum = 0f
        smoothAnchorX = 0f; smoothAnchorLane = 1; lastTapT = -9f
        coinsRun = 0; coinsRunF = 0.0; boxesRun = 0; coinStreak = 0; coinPitch = 0; lastCoinT = -9f
        powerUps.reset(); redPill.reset(); bubble.reset(); shownBubbleCooldown = 0
        track.rows.clear(); debris.clear(); zenDissolve.clear()
        space.reset(); inverted.reset(); invert = 0f; mirrorX = 1f; worlds.hold = false
        rnd.reset()
        worlds.reset()
        scenery.init(worlds.world)
        scenery.biome.prepare(worlds.world)
        scenery.spawnStartGate(hsvInto(tmpCol, worldHue() + 180f, 0.7f, 1f))
        bgTop.set(worlds.skyTop); bgBottom.set(worlds.skyBottom)
        player.resetToMenu(worldHue(), time)
        rig.reset(); rig.intro = 0f; rig.roll = 0f; rig.wide = 0f
        rig.chase(0f, player.px, player.py, player.ground, 0f, 0f)
        resetPresentation()
        session.setWorld(worlds.world.name)
    }

    // --------------------------------------------------------------- events

    /** Start over without recreating the Android host, surface, or renderer. GL thread only. */
    fun restartRun(idleBot: Boolean = false) {
        resetToMenu()
        Stage.homeScreen = false
        start()
        if (idleBot && Settings.devMode) idlePilot.start(time)
    }

    /**
     * GL thread, from the pause card: keep this run to continue later. False when
     * there is nothing live to keep. Its score is recorded now, in case it is never continued.
     */
    fun suspendRun(): Boolean {
        if (!keep()) return false
        recordScore()
        suspended = true
        return true
    }
    @Transient @Volatile private var suspended = false

    /** A suspended run's score is a real score, even if the run is never continued. */
    private fun recordScore() { if (!RunVault.testRun && !zen) Scores.submit("cuberun", session.score) }

    /** GL thread: MENU / RESTART quit this run. Its rewards are banked; nothing is left to continue. */
    fun abandonRun() { if (started) session.abandonRun() }

    /**
     * Everything a resumed run needs to carry on as it was, or null when no live run
     * is worth keeping. The road is not in it: a resumed run gets a fresh, safe start
     * of road in the same world. Called on the GL thread between slices, so the run
     * is never half-updated.
     */
    fun checkpoint(): org.json.JSONObject? {
        if (!live() || track.isPillTest) return null
        val sessionState = session.checkpoint() ?: return null
        fun timer(t: PowerUps.Timer) = org.json.JSONObject().put("left", t.left).put("duration", t.duration)
        lastCheckpointT = runT
        return sessionState
            .put("skin", runSkin.id).put("bubbleSkin", runBubble.id).put("trail", Progress.trail)
            .put("coinsF", coinsRunF).put("runBoxes", boxesRun).put("dist", dist).put("rowsPassed", rowsPassed)
            .put("runT", runT).put("tier", curTier).put("diff", difficulty.diff)
            .put("world", worlds.world.id).put("worldsVisited", worlds.visited).put("sinceGate", worlds.rowsSinceGate(rowsPassed))
            .put("bonus", bonus).put("spaceSeed", space.trip?.seed ?: 0)
            .put("bubble", timer(bubble.timer)).put("bubbleCooldown", bubble.cooldownLeft)
            .put("magnet", timer(powerUps.magnet)).put("mult", timer(powerUps.mult)).put("jet", timer(powerUps.jet))
            .put("pill", timer(redPill.timer))
            .put("phasesUsed", phasesUsed).put("zenStreak", zenStreak).put("sideBounces", sideBounces).put("coinStreak", coinStreak)
            .put("boostPresses", fire.presses).put("boostTime", fire.windowTime)
            .put("lottery", lottery.save()).put("track", track.checkpoint()).put("resumes", resumes).put("zen", zen)
    }

    private fun live() = started && !dead && !session.isOver

    /** What [FrozenRun] walks: the game itself, and the road's shape kept in singletons. */
    private fun frozenRoots() = listOf(FrozenRun.Root(CubeRun::class.java, this), FrozenRun.Root(Lanes::class.java, null),
        FrozenRun.Root(Terrain::class.java, null), FrozenRun.Root(WorldBend::class.java, null))

    /** The whole live run as bytes (see [FrozenRun]); [report] lists what went in, for tests. */
    internal fun freeze(report: StringBuilder? = null, trace: MutableList<String>? = null): ByteArray =
        FrozenRun.capture(frozenRoots(), report, trace)

    /**
     * Checkpoint the live run, named keys and exact image both. False when there is nothing live
     * to keep. Only while the run stands still (paused, leaving, thawed): the image takes a while.
     */
    private fun keep(): Boolean {
        val state = checkpoint() ?: return false
        RunVault.save(state, freeze())
        return true
    }

    @Transient private var heldStill = false

    override fun paused(): Boolean {
        if (Stage.paused) {
            player.clearJumpInput(); idlePilot.stop(); space.pauseAudio()
            if (!heldStill) { heldStill = true; if (live() && !suspended) keep() } // the pause card: kept exactly, in case the app is killed on it
        } else if (heldStill) {
            heldStill = false
            // A dev idle-bot launch plays on after every pause and resume, so resume drills can run unattended.
            if (idleBotStart && Settings.devMode && live()) idlePilot.start(time)
        }
        return Stage.paused
    }

    /** A new run (the tap on the menu, RESTART, the dev attract run, instrumentation). */
    private fun start() = begin(null)

    /**
     * Begin a run, or continue [saved] from its named keys. [quiet]: no launch
     * sounds or bursts, because the run is about to be thawed exactly as it was.
     */
    private fun begin(saved: RunVault.Snapshot?, quiet: Boolean = false) {
        if (started || session.isOver) return
        if (saved == null) RunVault.clear()
        // Continuing in the cube, bubble and trail the run was locked to (if they are still owned).
        if (saved != null) {
            for ((cat, key) in listOf(cube.run.data.Wardrobe.CUBE to "skin", cube.run.data.Wardrobe.BUBBLE to "bubbleSkin",
                    cube.run.data.Wardrobe.TRAIL to "trail")) {
                val id = saved.int(key, -1, -1)
                if (id in 0 until cube.run.data.Wardrobe.count(cat)) Progress.equip(cat, id)
            }
            if (worlds.world.id != saved.world) {
                worlds.reset(saved.world)
                scenery.init(worlds.world)
                scenery.spawnStartGate(hsvInto(tmpCol, worldHue() + 180f, 0.7f, 1f))
                bgTop.set(worlds.skyTop); bgBottom.set(worlds.skyBottom)
            }
        }
        lastCollectedBox = null
        finishRendererStartup()
        opening.finish()
        started = true
        rnd.reset() // menu idle duration must not change the course sequence
        runSkin = Skins.get(Progress.skin)
        runBubble = BubbleSkins.get(Progress.bubbleSkin)
        zen = Skins.Ability.ZEN in runSkin.abilities
        Progress.zenRun = zen
        zenStreak = 0
        player.zappyEnabled = Skins.Ability.ZAPPY in runSkin.abilities
        player.floaty = Skins.Ability.FLOATY in runSkin.abilities
        player.smol = Skins.Ability.SMOL in runSkin.abilities
        player.doubleJumpEnabled = false
        player.tripleJumpEnabled = false
        player.gigajumpEnabled = false
        trackArt.coalCoins = Skins.Ability.COAL in runSkin.abilities
        lottery = Lottery(rnd, if (Settings.devMode) Lottery.DEV_COIN_CHANCE else Lottery.COIN_CHANCE)
        phasesUsed = 0; player.phaseSpent = false; lastTapT = -9f
        runT = 0f; rampFrom = 0f; lastCheckpointT = 0f; statsFlushT = 0f; resumes = 0
        startGateRunT = -1f
        sideBounces = 0; smoothWall = 0
        introAtStart = rig.intro
        scenery.release() // the start gate comes at you
        if (!quiet) fx.launch(player.px, player.py, player.trailCol())
        player.squashForLaunch()
        styleCombo = 0
        coinsRun = 0; coinsRunF = 0.0; boxesRun = 0; coinStreak = 0
        if (saved == null && Settings.devMode && Settings.testBoxes > 0) { boxesRun = Settings.testBoxes; session.setBoxes(boxesRun) } // dev: boxes to open
        track.portalPool = when {
            Settings.performanceCourse -> emptyList()
            Settings.testLoopWorld >= 0 -> listOf(Settings.testLoopWorld)
            Settings.testBonus >= 0 -> listOf(Settings.testBonus)
            Settings.devMode -> Bonus.all.map { it.id }
            else -> Bonus.unlocked(Scores.best("cuberun")).map { it.id }
        }
        track.portalRecent = Progress.portalHistory
        track.portalEvery = if (Settings.devMode || Settings.testLoopWorld >= 0) 28 else 110 - 14 * Progress.level(Progress.PORTALS) // dev: portals galore too
        powerUps.reset(); redPill.reset()
        if (BuildConfig.DEBUG && BuildConfig.JACKPOT_TEST_WORLD && !Settings.performanceCourse) {
            track.portalPool = emptyList()
            powerUps.magnet.start(3600f)
        }
        bubble.reset(); shownBubbleCooldown = 0; session.setBubbleCooldown(0); bubbleSlow = 0f; sweepFlight = 0; padWall = null; showScoreBoost(false)
        bubble.cooldownDuration = Progress.bubbleCooldownSeconds * runSkin.bubbleCooldownMultiplier
        bubble.duration = bubbleDuration()
        difficulty.ceiling = if (zen) zenCeiling else 1f
        difficulty.reset()
        // Reset first: resetting after the preset erased its boost before the first frame.
        fire.reset()
        startWarp.reset()
        if (fire.presses > 0) startWarp.boost(fire.presses, fire.mostPresses, launch = true) // pre-pressed: launch straight into the warp
        launchSpeed = if (Settings.effectiveStartSpeed > 0) difficulty.speed() * runSkin.speedMultiplier else 4.5f
        spd = launchSpeed
        track.speed = difficulty.speed() * runSkin.speedMultiplier
        curTier = difficulty.tier()
        track.tier = curTier
        val oldCount = Lanes.count
        val startBonus = when {
            saved != null -> saved.int("bonus", Bonus.NONE, Bonus.NONE, Bonus.all.maxOf { it.id })
            Settings.testLoopWorld >= 0 -> Settings.testLoopWorld // section explorer: inside the world from the first row
            Settings.devMode -> Settings.testBonusNow
            else -> Bonus.NONE
        }
        obstacles.roadHue = roadHue(startBonus)
        track.reset(coinTrailChance = 0.2f, hue = worldHue(), initialBonus = startBonus)
        prepareToxicCoins()
        space.reset(); inverted.reset(); invert = 0f; mirrorX = 1f
        if (!track.isPillTest && startBonus >= 0) { // debug: begin inside a bonus world
            bonus = startBonus
            player.remapLane(oldCount, Lanes.count)
            Terrain.set(bonus == Bonus.HILLS)
            if (bonus == Bonus.SPACE) space.enter(saved?.int("spaceSeed", 0, Int.MIN_VALUE, Int.MAX_VALUE) ?: Random.nextInt(), instant = true)
            if (bonus == Bonus.INVERTED) inverted.enter(instant = true)
            if (saved == null) session.setBonus(bonus)
        }
        countedTakeOffs = player.takeOffs; countedRolls = player.rolls
        if (saved != null) { resume(saved, quiet); return }
        session.runStarted()
        if (bonus >= 0) session.setBonus(bonus)
        session.laneChanged(player.lane, Lanes.count)
        refreshJumpAbility()
        fx.runStart(worldHue())
        rig.punch(0.8f)
    }

    /**
     * The rest of [start] for a suspended run: its score, haul, timers, cube and
     * world carry on; the road ahead is new and opens with its usual safe intro.
     * It goes on at its own speed with the camera in place: no launch, no warp.
     * Nothing is paid again: the session picks up at the banked total.
     */
    private fun resume(saved: RunVault.Snapshot, quiet: Boolean) {
        val maxSeconds = 24f * 3600f
        session.resumeRun(saved)
        coinsRunF = saved.double("coinsF", saved.coins.toDouble(), 0.0, Int.MAX_VALUE.toDouble())
        coinsRun = (coinsRunF + .0000001).toInt()
        boxesRun = saved.int("runBoxes")
        dist = saved.float("dist", 0f, 0f, 1e9f); rowsPassed = saved.int("rowsPassed")
        // The start ease is long over (rampFrom), the camera already down (intro): no wind-up, no swoop.
        runT = saved.float("runT", 0f, 0f, maxSeconds); rampFrom = runT - 1.5f; lastCheckpointT = runT; statsFlushT = runT
        introAtStart = 1f; rig.intro = 1f
        resumes = saved.int("resumes") + 1
        difficulty.resumeAt(saved.float("diff", difficulty.diff, 0f, if (zen) zenCeiling else 1f))
        curTier = difficulty.tier(); track.tier = curTier
        track.speed = difficulty.speed() * runSkin.speedMultiplier
        fire.resume(saved.int("boostPresses"), saved.float("boostTime", 99f, 0f, maxSeconds))
        // begin() launched the start speed's presses into the warp: a resumed run is past its launch.
        startWarp.reset(); rig.warp = 0f
        spd = difficulty.speed() * runSkin.speedMultiplier
        worlds.resume(saved.world, saved.int("worldsVisited", 1, 1), saved.int("sinceGate"), rowsPassed)
        session.setWorld(worlds.world.name)
        track.resume(saved.part("track"))
        lottery.restore(saved.part("lottery"))
        // Runs kept before the Ghost had three slips saved one flag: a used slip counts as one of three.
        phasesUsed = if (Skins.Ability.PHASE !in runSkin.abilities) 0
            else saved.int("phasesUsed", if (saved.bool("phaseUsed")) 1 else 0, 0, Skins.PHASES_PER_RUN)
        player.phaseSpent = phasesUsed >= Skins.PHASES_PER_RUN
        zenStreak = if (zen) saved.int("zenStreak", 0, 0, 100) else 0
        sideBounces = saved.int("sideBounces"); coinStreak = saved.int("coinStreak")
        fun RunVault.Snapshot.left(key: String) = part(key).float("left", 0f, 0f, 3600f)
        fun RunVault.Snapshot.duration(key: String) = part(key).float("duration", 1f, .1f, 3600f).coerceAtLeast(left(key))
        fun PowerUps.Timer.carryOn(key: String) { if (saved.left(key) > 0f) { start(saved.duration(key)); hold(saved.left(key)) } }
        powerUps.magnet.carryOn("magnet"); powerUps.mult.carryOn("mult")
        if (saved.left("pill") > 0f) { redPill.collect(saved.duration("pill")); redPill.timer.hold(saved.left("pill")) }
        if (saved.left("jet") > 0f) { // a fresh landing strip, as if the jetpack had just been picked up with this much left
            val left = saved.left("jet")
            powerUps.jet.start(saved.duration("jet")); powerUps.jet.hold(left)
            player.setFlying(true)
            jetFlight.begin(left, difficulty.speed() * runSkin.speedMultiplier, jetBoost)
        }
        if (saved.left("bubble") > 0f) {
            bubble.duration = saved.duration("bubble")
            bubble.activate(player.px, player.py, quiet = true)
            bubble.timer.hold(saved.left("bubble"))
            bubble.duration = bubbleDuration()
        } else bubble.resumeCooldown(saved.float("bubbleCooldown"))
        session.setBubbles(Progress.bubbles)
        session.laneChanged(player.lane, Lanes.count)
        refreshJumpAbility()
        if (quiet) return
        fx.runStart(worldHue())
        rig.punch(0.8f)
        RunVault.save(checkpoint() ?: return) // the resumed run is the checkpoint now: the snapshot is spent
    }

    /**
     * The app opened on a run kept for later (RESUME LATER, or a killed app): put it back
     * exactly as it was (the road ahead, the cube mid-air, every timer, the camera) and hold
     * it frozen under TAP TO RESUME. The named keys set up the run first (cosmetics, world,
     * the session's counters and HUD); the image then overwrites the live state. Without a
     * usable image (an app update changed the classes) the run carries on from the named
     * keys alone, on a fresh stretch of road. GL thread, before a frame.
     */
    private fun thaw(saved: RunVault.Snapshot) {
        if (started || session.isOver) return
        begin(saved, quiet = true)
        val image = saved.image
        val exact = image != null && try {
            FrozenRun.restore(image, frozenRoots()).also { if (!it) Gdx.app.log("CubeRun", "frozen run refused: ${FrozenRun.lastRefusal}") } &&
                (!dead && !session.isOver || throw IllegalStateException("the image holds a run already over"))
        } catch (e: Exception) {
            // Half a run is no run: start again from the named keys alone (the vault keeps the run meanwhile).
            Gdx.app.error("CubeRun", "frozen run failed", e)
            suspended = true
            resetToMenu()
            begin(saved, quiet = true)
            false
        }
        resumes = saved.int("resumes") + 1
        // A kept run comes back without the start's warp, even one frozen mid-warp: from the frozen picture straight into play.
        startWarp.reset(); rig.warp = 0f
        if (exact) {
            // The HUD shows what the image brought back.
            fire.resume(fire.presses, fire.windowTime)
            session.setScoreBoost(scoreBoostShown)
            session.setBubbleCooldown(shownBubbleCooldown)
            session.setBubbles(Progress.bubbles)
            session.setWorld(worlds.world.name)
            session.laneChanged(player.lane, Lanes.count)
            refreshJumpAbility()
        }
        // The engine's picture settings follow the Inverted world each tick, and a frozen run does not tick yet.
        invert = inverted.screenInvert; mirrorX = inverted.mirrorX
        Stage.paused = true; heldStill = true
        session.awaitResumeTap()
        keep() // the thawed run is the checkpoint now
    }

    /** The image's [Stage] is the host's: thawed only once the GL surface draws (see [render]). */
    override fun render() {
        thawing?.let { thawing = null; thaw(it) }
        super.render()
    }

    // Instrumentation installs this for protected performance runs. Ordinary release
    // builds use the normal fatal-collision path, even if reflection sets it.
    @Transient private var testCrashObserver: (() -> Unit)? = null
    // Observation only: counts contacts even when a legitimately collected shield saves them.
    @Transient internal var pilotContacts = 0
        private set

    /** A fatal hit. */
    private fun crash() {
        if (dead) return
        if ((BuildConfig.DEBUG || BuildConfig.PERFORMANCE_TEST) && testCrashObserver != null) { testCrashObserver!!.invoke(); return }
        if (Progress.useRevive()) { secondWind(); return }
        if (reachingForBox()) session.riskyBoxDeath()
        die()
    }

    /** Poison bypasses bubble saves, phase and revives; ordinary obstacles use crash(). */
    private fun die() {
        if (dead) return
        lost()
        if (startGateRunT >= 0f) session.runCrashed(runT - startGateRunT)
        if (player.flying) session.diedFlying()
        dead = true
        player.setFlying(false)
        fx.crash(player.px, player.py, player.col)
        // NB: the run-over screens are deferred (see tick) so the crash animation is visible.
    }

    /**
     * Space's voids (a rift in the glass, the road's edge) take the cube
     * whatever it carries: no bubble, Zen, phase or second wind saves it.
     */
    private fun fallIntoSpace(kind: VoidFall.Kind, row: Row? = null) {
        if (dead) return
        if (BuildConfig.DEBUG && testCrashObserver != null) { testCrashObserver!!.invoke(); return }
        if (reachingForBox()) session.riskyBoxDeath()
        loseRoad(kind, row)
    }

    /**
     * The cube has lost the road. Nothing explodes: it carries on over the lip
     * at the run's speed and drops, the camera gliding on after it
     * ([VoidFall]), and the run-over pages wait until it has fallen away.
     */
    private fun loseRoad(kind: VoidFall.Kind, row: Row?) {
        if (dead) return
        lost()
        if (startGateRunT >= 0f) session.runCrashed(runT - startGateRunT)
        dead = true
        player.setFlying(false)
        if (bubble.active) bubble.pop(player.px, player.py)
        // Off the road in space the pull fades further: the cube drifts down and away slowly enough to watch it go.
        val gravity = if (player.lowGravity) 26f * SPACE_FALL_G else 26f
        voidFall.start(kind, spd, player.px, player.py, row)
        slowMo(0.4f, 0.3f) // the moment it goes over hangs a beat, then the drop runs at full speed
        player.fall(spd, player.lateralVelocity, gravity, drag = if (player.lowGravity) SPACE_FALL_DRAG else 0f)
        fx.loseRoad()
    }

    /** The run is over the moment it is lost: nothing is left to continue, even if the app dies during the fall. */
    private fun lost() {
        Stats.add(Stats.CRASHES)
        RunVault.clear()
        session.runLost()
    }

    private fun reachingForBox(): Boolean {
        if (!live() || player.py >= 1.7f) return false
        // A box sits 3.2 units behind its row. Include the obstacle immediately
        // before/after it, but never an old pickup or a box in another lane.
        fun near(row: Row) = !row.idle &&
            abs(row.z + Row.PICKUP_DZ) <= abs(Row.PICKUP_DZ) + .9f &&
            abs(player.px - row.pickupX) < .95f
        return lastCollectedBox?.let(::near) == true || track.rows.any {
            it.pickup == Pickup.BOX && !it.pickupMissed && near(it)
        }
    }

    /** A second wind: the crash becomes a smash — the row shatters, a bubble goes up, the run goes on. */
    private fun secondWind() {
        Stats.add(Stats.SECOND_WINDS)
        val zone = -(spd * 2.5f) - 4f
        var smashed = 0
        for (r in track.rows) {
            if (r.z > zone && r.z < 1.2f && r.obs.isNotEmpty()) smashed += shatter(r, impact = r.z > -8f)
        }
        session.obstaclesSmashed(smashed)
        fx.smashFeedback()
        bubble.duration = 3f * bubbleDurationMultiplier()
        bubble.activate(player.px, player.py)
        bubble.duration = bubbleDuration()
        rig.punch(1f)
        slowMo(0.2f, 0.5f)
        flash(Color.WHITE, 0.6f)
    }

    private fun phase(ob: Ob): Boolean {
        if (phasesUsed >= Skins.PHASES_PER_RUN || Skins.Ability.PHASE !in runSkin.abilities) return false
        phasesUsed++
        player.phaseSpent = phasesUsed >= Skins.PHASES_PER_RUN
        ob.phased = true
        session.obstaclePhased()
        SoundFx.play("whoosh", rate = 1.4f)
        Haptics.success()
        flash(Color.CYAN, 0.25f)
        burst3d(phasePosition.set(player.px, player.py, 0f), Color.CYAN, n = 20, speed = 3f, size = 0.12f, life = 0.6f)
        return true
    }

    /** One frame of a cube that lost the road: it flies on and drops away. */
    private fun fallStep(dt: Float, mv: Float) {
        player.update(dt, mv, time, worldHue(), trail = true, groundH = 0f, stream = spd * 0.55f)
    }

    /** Below the road's surface in space: down in a rift. There is no floor until the cube climbs back out. */
    private fun inRift() = bonus == Bonus.SPACE && started && player.py < player.ground - 0.05f

    /**
     * In a rift the cube is not lost yet: a jump (the double jump, if it
     * already jumped) can carry it back up, and coming up just short of the
     * far lip it scrambles onto the road. It is lost once it is too deep to
     * climb out, has no jump left to climb with, or has drifted in under the
     * road beyond the rift.
     */
    private fun riftRules() {
        if (!live() || !inRift() || player.flying) return
        val overVoid = voidBeneath(player.px)
        val ledge = player.ground - LEDGE
        when {
            player.py < DEEP -> fallIntoSpace(VoidFall.Kind.RIFT)
            !overVoid && player.py >= ledge -> if (player.catchLedge(player.ground)) { fx.ledgeCatch(player.px, space.neon); session.nearMiss() }
            !overVoid -> fallIntoSpace(VoidFall.Kind.RIFT)
            player.py < ledge && player.verticalVelocity < 0f && !player.canAirJump -> fallIntoSpace(VoidFall.Kind.RIFT)
        }
    }

    /** On the glass road every pit is an open hole into space (a rift, or the lanes beside a bridge), not tar. */
    private fun isRift(ob: Ob) = space.blend > 0f && ob.pit

    /**
     * True when a void in space is open beneath the cube's x: there is no floor
     * there to land on. A tar pit is never a hole: touching it is a crash.
     */
    private fun voidBeneath(px: Float): Boolean {
        if (BuildConfig.DEBUG && testCrashObserver != null) return false
        if (bonus == Bonus.SPACE && abs(px) > Lanes.halfRoad) return true
        for (row in track.rows) {
            if (abs(row.z) >= 0.86f) continue
            for (ob in row.obs) {
                if (!isRift(ob) || ob.type != ObType.SOLID || ob.phased || ob.lateral(px) >= 0f) continue
                // A hole in space opens under the cube's centre, and its slices overlap into one void (each spans its whole depth).
                if (abs(row.z) < ob.sz / 2f && abs(px - ob.x) < ob.sx / 2f) return true
            }
        }
        return false
    }

    /** A collision with a row: the bubble takes it if one is up; otherwise Zen melts it, or it is fatal. */
    private fun hit(row: Row) {
        when {
            bubble.active -> { zenStreak = 0; smash(row) } // a bubble keeps its job, even on the Zen cube
            zen -> melt(row)
            else -> crash()
        }
    }

    /** Zen: release a visual copy before removing the collision geometry. */
    private fun melt(row: Row) {
        for (ob in row.obs) if (ob.type == ObType.SOLID) zenDissolve.melt(ob, row.z)
        zenStreak = (zenStreak + row.obs.count { it.type == ObType.SOLID }).coerceAtMost(100)
        Progress.recordZenStreak(zenStreak)
        fx.melt(row)
        row.obs.removeAll { it.type == ObType.SOLID }
    }

    /** Ran into the side of a platform: fatal, or the bubble hoists you onto it. */
    private fun sideHit(groundH: Float) {
        if (idlePilot.active) pilotContacts++
        if (zen && !bubble.active) { // Zen lifts you onto the platform; a bubble still hoists (and pops) as usual
            player.forceGround(groundH)
            fx.zenLift(player.px, player.py)
            return
        }
        if (!bubble.active) {
            if (groundObstacle?.let { phase(it) } == true) return
            crash(); return
        }
        player.forceGround(groundH)
        Stats.add(Stats.BUBBLE_SAVES)
        bubble.pop(player.px, player.py)
        rig.punch(0.5f)
        fx.hoist()
    }

    /**
     * The bubble's one save: the row you hit shatters, everything in a short
     * breather zone ahead dissolves so you can recover, and the bubble pops.
     */
    private fun smash(row: Row) {
        val zone = -(spd * 2.2f) - 4f // ≈ 2 s of clean track
        var smashed = shatter(row, impact = true)
        for (r in track.rows) {
            if (r !== row && r.z > zone && r.z < 0f && r.obs.isNotEmpty()) smashed += shatter(r, impact = false)
        }
        session.obstaclesSmashed(smashed)
        Stats.add(Stats.BUBBLE_SAVES)
        fx.smashFeedback()
        bubble.pop(player.px, player.py)
        rig.punch(0.6f)
        session.addScore(3)
    }

    /** Returns how many solid obstacles broke. */
    private fun shatter(row: Row, impact: Boolean): Int {
        fx.smashRow(row, impact)
        var solids = 0
        for (ob in row.obs) if (ob.type == ObType.SOLID) { debris.smash(ob, row.z); solids++ }
        row.obs.removeAll { it.type == ObType.SOLID }
        return solids
    }

    /** Rows score double: the 2× pickup or a Double Score bubble. */
    private fun scoreBoosted() = powerUps.mult.active || (bubble.active && Skins.Ability.BUBBLE_SCORE in runBubble.abilities)

    private fun showScoreBoost(on: Boolean) {
        if (on != scoreBoostShown) { scoreBoostShown = on; session.setScoreBoost(on) }
    }

    private fun scoreRow(row: Row) {
        // Stairs/platforms and empty stretches are exempt; dodging a solid breaks Monk.
        if (zen && row.obs.any { it.type == ObType.SOLID }) zenStreak = 0
        rowsPassed++
        // The 2× pickup and a Double Score bubble stack.
        val factor = (if (powerUps.mult.active) 2 else 1) *
            (if (bubble.active && Skins.Ability.BUBBLE_SCORE in runBubble.abilities) 2 else 1)
        session.addScore(factor)
        if (row.minClear < 0.34f) { // shaved it — reward a close dodge with an air-rush
            session.nearMiss()
            val bonus = nearMissBonus * (if (Skins.Ability.CLOSE_SHAVE in runSkin.abilities) 3 else 1)
            session.addScore(bonus * factor)
            fx.nearMiss(player.px, player.py)
        }
        if (!track.isPillTest) worlds.onRow(rowsPassed)
    }

    /** Pound Magnet: every coin a short way ahead, in any lane, flies to the cube (the magnet's pull does the rest). */
    private fun poundMagnet() {
        for (row in track.rows) for (c in row.coins.orEmpty()) {
            if (c.taken || c.missed || c.toxic) continue
            val cz = row.z + c.dz
            if (cz < -poundReach || cz > 0.8f) continue
            c.pullStarted = true
        }
        fx.poundMagnet(player.px, trackArt.gold)
    }

    private fun prepareCoalGems() {
        if (Skins.Ability.COAL !in runSkin.abilities) return
        val chance = if (session.score < 1000) 0f else (.01f + .99f * (session.score - 1000) / 2000f).coerceAtMost(1f)
        for (row in track.rows) for (coin in row.coins.orEmpty()) {
            if (coin.taken || coin.missed) continue
            if (coin.coalGemRoll < 0f) coin.coalGemRoll = coalRandom.nextFloat()
            if (coin.coalGemRoll < chance) coin.gem = true
        }
    }

    private fun prepareToxicCoins() {
        if (Skins.Ability.TOXIC_FORTUNE !in runSkin.abilities) return
        for (row in track.rows) for (coin in row.coins.orEmpty()) {
            if (!coin.toxicAssigned) {
                coin.toxic = toxicRandom.nextFloat() < .01f
                coin.toxicAssigned = true
            }
        }
    }

    private fun collectCoin(coin: Coin, cz: Float) {
        if (dead || coin.taken || coin.missed) return
        coin.taken = true
        if (coin.flight != 0 && coin.flight == sweepFlight && !coin.toxic) sweepTaken++
        if (bonus == Bonus.INVERTED && inverted.flipped) session.worldFeat("head_over_heels", ++inverted.coinsFlipped)
        if (Skins.Ability.COAL !in runSkin.abilities || coin.gem) session.coinPickedUp()
        if (coin.toxic && Skins.Ability.TOXIC_FORTUNE in runSkin.abilities) {
            die()
            return
        }
        val value = Progress.coinValue * (if (bonus == Bonus.KALEIDO) 2f else 1f) *
            (if (bubble.active && Skins.Ability.GOLD_BUBBLE in runBubble.abilities) 1.6f else 1f)
        if (Skins.Ability.COAL in runSkin.abilities && !coin.gem) {
            session.coalCollected()
            if (Settings.roadCoins) SoundFx.play("tap", rate = .75f, vol = .35f)
            burst3d(phasePosition.set(coin.x, coin.y, cz), trackArt.coal, n = 6, speed = 2.5f, size = .12f, life = .35f)
            return
        }
        if (Skins.Ability.LOTTERY in runSkin.abilities) {
            awardJackpot(lottery.collectCoin(value))
            if (Settings.roadCoins) SoundFx.play("tap", rate = 1.25f, vol = .25f)
            burst3d(phasePosition.set(coin.x, coin.y, cz), Color.RED, n = 3, speed = 2f, size = .07f, life = .2f)
            return
        }
        val preciseValue = if (coin.gem && Skins.Ability.COAL in runSkin.abilities) 3.0 else kotlin.math.round(value.toDouble() * runSkin.coinMultiplier * 1_000_000.0) / 1_000_000.0
        val before = coinsRun
        coinsRunF = (coinsRunF + preciseValue).coerceAtMost(Int.MAX_VALUE.toDouble())
        coinsRun = (coinsRunF + .0000001).toInt()
        if (Skins.Ability.BUBBLE_DIVIDEND in runSkin.abilities) {
            val earned = coinsRun / 60 - before / 60
            if (earned > 0) {
                Progress.addBubble(earned)
                session.setBubbles(Progress.bubbles)
            }
        }
        coinStreak++
        session.setCoins(coinsRun)
        if (time - lastCoinT > 0.4f) coinPitch = 0 // the pitch climbs coin after coin and falls back as soon as the line breaks
        lastCoinT = time
        coinPitch++
        fx.coin(coin.x, coin.y, cz, coinPitch, if (coin.gem) trackArt.gem else trackArt.gold, quiet = !Settings.roadCoins)
        if (coinStreak == 20 || coinStreak == 50 || coinStreak % 100 == 0) fx.coinMilestone(trackArt.gold, quiet = !Settings.roadCoins)
    }

    private fun collectPickup(row: Row, cz: Float) {
        val kind = row.pickup
        row.pickup = Pickup.NONE
        if (zen && (kind == Pickup.BOX || Pickup.shardType(kind) >= 0)) return
        if (kind != Pickup.NONE && kind != Pickup.BOX && Pickup.shardType(kind) < 0) {
            Progress.recordPowerup()
            if (kind != Pickup.BUBBLE) session.powerupPickedUp() // Untouchable: a road bubble goes into the stock, it is not a power-up (#97)
        }
        when (kind) {
            Pickup.SHARD_EMBER, Pickup.SHARD_FROST, Pickup.SHARD_VOID -> {
                session.addShard(Pickup.shardType(kind))
                fx.coin(row.pickupX, .85f, cz, 1, trackArt.colorOf(kind))
            }
            Pickup.BUBBLE -> { // Ocean quadruples the pickup; its coin milestone reward is separate. Zen stocks nothing.
                if (!zen) Progress.addBubble(if (Skins.Ability.BUBBLE_HAUL in runSkin.abilities) 4 else 1)
                session.setBubbles(Progress.bubbles)
                fx.pickup(hsvInto(tmpCol, 190f, 0.5f, 1f), row.pickupX, cz)
            }
            Pickup.BOX -> {
                lastCollectedBox = row
                session.boxCollected()
                if (Skins.Ability.LOTTERY in runSkin.abilities) {
                    val won = lottery.collectBox()
                    awardJackpot(won)
                    if (won == 0) {
                        SoundFx.play("tap", rate = .7f, vol = .5f)
                        burst3d(phasePosition.set(row.pickupX, .8f, cz), Color.RED, n = 10, speed = 3f, size = .1f, life = .4f)
                    }
                } else {
                    if (!zen) { boxesRun++; session.setBoxes(boxesRun) } // a Zen run never reaches the boxes page
                    fx.boxPickup(trackArt.colorOf(Pickup.BOX), trackArt.colorOf(Pickup.NONE), row.pickupX, cz)
                }
            }
            Pickup.MAGNET -> { powerUps.magnet.start(Progress.MAGNET.duration(Progress.magnetLevel) * runSkin.powerupDurationMultiplier); fx.pickup(trackArt.colorOf(kind), row.pickupX, cz) }
            Pickup.MULT -> { powerUps.mult.start(Progress.MULT.duration(Progress.multLevel) * runSkin.powerupDurationMultiplier); fx.pickup(trackArt.colorOf(kind), row.pickupX, cz) }
            Pickup.RED_PILL -> {
                redPill.collect(RedPill.DURATION * runSkin.powerupDurationMultiplier)
                fx.pickup(trackArt.colorOf(kind), row.pickupX, cz)
                rig.punch(.5f)
            }
            Pickup.JET -> {
                val dur = Progress.JET.duration(Progress.jetLevel) * runSkin.powerupDurationMultiplier
                powerUps.jet.start(dur)
                player.setFlying(true)
                jetFlight.begin(dur, difficulty.speed() * runSkin.speedMultiplier, jetBoost)
                sweepFlight = track.flight; sweepClean = true; sweepTaken = 0
                fx.pickup(trackArt.colorOf(kind), row.pickupX, cz)
                rig.punch(1f)
            }
        }
    }

    /** The win is the run's at once; the HUD only shows it once the show has counted it in. */
    private fun awardJackpot(amount: Int) {
        if (amount <= 0) return
        val before = coinsRun
        coinsRunF = (coinsRunF + amount).coerceAtMost(Int.MAX_VALUE.toDouble())
        coinsRun = coinsRunF.toInt()
        val won = coinsRun - before
        if (won <= 0) return
        session.bankRunCoins(coinsRun)
        val first = !jackpot.active
        jackpot.start(won, player.px, player.py + Terrain.y(0f), cam, bgTop, bgBottom)
        if (first) {
            // The show's camera stands behind the cube: whatever the run has already passed would block it.
            // The hit's flash covers them going.
            scenery.clearPassedGates()
            for (r in track.rows) if (r.z > 0.9f) r.obs.removeAll { it.type == ObType.SOLID } // platforms may still carry the cube
            session.jackpotWon(won)
        }
    }

    /**
     * The run holds while the jackpot plays: nothing scrolls, no timer runs,
     * no input lands. Only the shockwave shatters the road ahead of it.
     */
    private fun tickJackpot(dt: Float) {
        jackpot.update(dt)
        val front = jackpot.waveZ
        for (r in track.rows) {
            if (r.z > front && r.z < 1.2f && r.obs.any { it.type == ObType.SOLID }) shatter(r, impact = r.z > -16f)
        }
        debris.update(dt, 0f)
        zenDissolve.update(dt, 0f)
        if (jackpot.takeBanked()) session.setCoins(coinsRun)
        if (!jackpot.active) { session.setCoins(coinsRun); return }
        jackpot.tintSky(bgTop, bgBottom)
        jackpot.aimCamera(cam)
    }

    private fun mintSynergy() = Skins.mintSynergy(runSkin.id, runBubble.id)
    private fun bubbleDurationMultiplier() = runSkin.powerupDurationMultiplier * runBubble.durationMultiplier *
        (if (mintSynergy()) 1.3f else 1f)
    private fun bubbleDuration() = Progress.BUBBLE.duration(Progress.bubbleLevel) * bubbleDurationMultiplier()
    private fun refreshJumpAbility() {
        val shielded = live() && bubble.active
        // Down in a rift Outer Space lends a double jump: it is how you climb back out.
        // Above the road nothing does, so a jump over a rift is still one jump.
        player.doubleJumpEnabled = shielded && (Skins.Ability.DOUBLE_JUMP in runSkin.abilities || Skins.Ability.DOUBLE_JUMP in runBubble.abilities) ||
            live() && inRift()
        player.tripleJumpEnabled = shielded && mintSynergy()
        player.gigajumpEnabled = shielded && Skins.Ability.GIGAJUMP in runBubble.abilities
    }

    private fun jetLandingY() = if (bonus == Bonus.FLOAT) Player.HOVER_Y else player.ground

    private fun endJet() {
        if (!player.flying) { track.airCoins = false; track.dropCoins(); return }
        jetFlight.touchDown(jetLandingY() + if (bonus == Bonus.FLOAT) 0f else groundAt(player.px))
        fx.jetEnd()
    }

    /** Try to spend a stocked bubble (double tap). Returns true when one went up. */
    private fun tryBubble(): Boolean {
        if (!live() || !bubble.ready) return false
        // Zen bubbles are free; so is one at an empty stock in developer mode, to test saves on any run.
        if (!zen && !Progress.useBubble(runSkin.bubbleSaveChance) && !Settings.devMode) { fx.emptyStock(); return false }
        session.setBubbles(Progress.bubbles)
        bubble.activate(player.px, player.py)
        refreshJumpAbility()
        rig.punch(1f)
        return true
    }

    // ---------------------------------------------------------------- input

    /** Called on the GL thread, through the same guarded actions as touch input. */
    fun onPhysicalAction(action: cube.run.core.PhysicalAction) {
        idlePilot.stop()
        if (opening.active) { finishOpening(); return }
        if (!started && !Stage.homeScreen) return
        if (action == cube.run.core.PhysicalAction.CONFIRM) onTap(0f, 0f)
        else action.swipe?.let { onSwipe(it) }
    }

    override fun onDown(x: Float, y: Float) {
        idlePilot.stop()
        if (jackpot.active || gift.active || showcase.active || Stage.paused) return
        smoothAnchorX = x; smoothAnchorLane = player.lane; smoothVAccum = 0f
        smoothWall = 0
    }

    override fun onDrag(x: Float, y: Float, dx: Float, dy: Float) {
        if (!Settings.smoothControl || !live() || jackpot.active || Stage.paused || Stage.mode != Stage.NONE || player.steppedOff) return
        refreshJumpAbility()
        val laneTravel = sw * (0.32f - 0.20f * Settings.smoothSensitivity) // finger px per lane
        val turned = bonus == Bonus.INVERTED
        val rawTarget = smoothAnchorLane + ((x - smoothAnchorX) * (if (turned) inverted.dragX else 1f) / laneTravel).roundToInt()
        val target = rawTarget.coerceIn(0, Lanes.last)
        val fromLane = player.lane
        if (player.moveToLane(target)) session.userLaneSwipe(fromLane, target)
        val wall = when { rawTarget < 0 -> -1; rawTarget > Lanes.last -> 1; else -> 0 }
        if (wall != 0 && wall != smoothWall) sideBounce(wall)
        smoothWall = wall
        val vStep = sw * (0.16f - 0.08f * Settings.smoothSensitivity)
        if (abs(dy) > abs(dx)) smoothVAccum += if (turned && inverted.jumpsOnly) -abs(dy) else dy else smoothVAccum *= 0.6f
        if (smoothVAccum <= -vStep) { smoothVAccum = 0f; player.jump() }
        else if (smoothVAccum >= vStep) { smoothVAccum = 0f; player.downAction() }
    }

    override fun onTap(x: Float, y: Float) {
        if (jackpot.active || Stage.paused || Stage.mode != Stage.NONE || gift.active || showcase.active) return
        if (!started) { start(); return }
        if (!live()) return
        if (time - lastTapT < 0.38f) { // a quick double tap pops a bubble shield (anywhere, any time)
            lastTapT = -9f
            if (tryBubble()) return
        } else {
            lastTapT = time
        }
        if (player.air) { styleCombo++; fx.styleTap(styleCombo, player.px, player.py) } // flair only — never scored
    }

    override fun smoothSwipeEnabled(): Boolean = Settings.smoothControl
    override fun multiSwipeEnabled(): Boolean = Settings.multiSwipe

    /** A swipe as the player made it on screen: the Inverted world may turn it round first. */
    override fun onSwipe(dir: Int) = steer(if (bonus == Bonus.INVERTED) inverted.steer(dir) else dir)

    /** A swipe in the road's own directions (the idle pilot plans in these). */
    private fun steer(dir: Int) {
        if (session.isOver || dead || jackpot.active || Stage.paused || gift.active || showcase.active) return
        if (!started || Stage.mode != Stage.NONE || player.steppedOff) { return }
        refreshJumpAbility()
        when (dir) {
            LEFT, RIGHT -> {
                val d = if (dir == LEFT) -1 else 1
                if (player.lane + d in 0..Lanes.last) {
                    val fromLane = player.lane
                    if (player.moveToLane(fromLane + d)) session.userLaneSwipe(fromLane, fromLane + d)
                }
                else sideBounce(d)
            }
            UP -> player.jump()
            DOWN -> player.downAction()
        }
    }

    // ----------------------------------------------------------------- loop

    /**
     * Walkable height under x = [px] at the player's z: the top of any platform
     * whose segment is passing (rising linearly along its front ramp), else 0.
     */
    private fun groundAt(px: Float): Float {
        if (player.hover) return 0f
        groundObstacle = null
        if (voidBeneath(px) || inRift()) return NO_FLOOR
        var h = 0f
        for (row in track.rows) {
            if (row.z < 0f || row.z > 6.6f) continue
            for (ob in row.obs) {
                if (ob.phased || ob.type != ObType.PLAT || abs(px - ob.x) > ob.halfW + 0.3f) continue
                val local = row.z // how far the front has passed the player
                if (local > ob.sz) continue
                val top = ob.clear
                val here = if (ob.ramp > 0f && local < ob.ramp) top * (local / ob.ramp) else top
                if (here > h) { h = here; groundObstacle = ob }
            }
        }
        return h
    }

    // ---- the launch rehearsal: the world draws hidden behind the native cube before the shot
    @Transient private var rehearsalFrames = 0
    @Transient private var rehearsalCalm = 0
    @Transient private var rehearsalStart = 0L
    override fun sceneHidden() = opening.waitingForScene

    /**
     * Draw the real scene unseen until its frames settle, then start the shot. The first second of
     * drawing it costs three times a settled frame in a debuggable build (JIT, driver first use):
     * played during the shot, the road faded in at 30 to 40 frames a second on a Moto G7 Power.
     * A release build settles within a few frames; [REHEARSAL_LIMIT] bounds a slow device.
     */
    private fun rehearse() {
        val now = System.nanoTime()
        if (rehearsalFrames++ == 0) rehearsalStart = now
        rehearsalCalm = if (rehearsalFrames > 2 && lastFrameWorkNanos < REHEARSAL_CALM) rehearsalCalm + 1 else 0
        if (rehearsalCalm >= 4 || now - rehearsalStart > REHEARSAL_LIMIT) {
            cube.run.core.LaunchTrace.mark("rehearsed $rehearsalFrames frames")
            opening.sceneReady()
        }
    }
    /** What the world is drawn at: the shot's fade, or half and full in turn while rehearsing (both paths warm). */
    private val openingWorld: Float get() = if (opening.waitingForScene) (if (rehearsalFrames % 2 == 0) 1f else .5f) else opening.worldAmount

    override fun tickOpening() {
        opening.tick(0f)
        opening.pose(player, cam, worldHue())
        alignOpeningTime(opening.motionSeconds)
    }

    override fun tick(dt: Float) {
        // Navigation can become available before the intro finishes. Its camera
        // must not be applied again when returning from a wardrobe/shop preview.
        if (Stage.mode != Stage.NONE) opening.finish()
        val wasOpening = opening.active
        if (opening.waitingForScene) rehearse()
        opening.tick(dt)
        if (wasOpening) alignOpeningTime(opening.motionSeconds)
        // The other biomes upload a piece per frame once the launch shot is over.
        if (!biomesReady && !opening.active) biomesReady = scenery.biome.prepareStep()
        onOpeningProgress?.invoke(opening.uiAmount)
        if (!opening.active) onOpeningProgress = null
        if (idlePilot.ready(dt, !started && Stage.homeScreen && Stage.mode == Stage.NONE && !session.isOver)) {
            start()
            idlePilot.start(time)
        }
        // ---- showcase stages take over the scene when the HUD asks
        if (Stage.mode == Stage.BOX) {
            if (!gift.active) gift.enter(bgTop, bgBottom)
        } else if (gift.active) gift.exit()
        if (gift.active || Stage.mode == Stage.SKINS || Stage.mode == Stage.RESULT || Stage.mode == Stage.SHOP) {
            invert = 0f; mirrorX = 1f // the stages are drawn in their own colours, the right way round
        }
        if (gift.active) {
            gift.update(dt, time)
            gift.aimCamera(cam)
            return
        }
        if (Stage.mode == Stage.SKINS || Stage.mode == Stage.RESULT || Stage.mode == Stage.SHOP) {
            if (!showcase.active) {
                if (Stage.mode == Stage.SHOP) shopMenuIntroT = introT
                showcase.enter(bgTop, bgBottom, worldHue())
            }
            showcase.update(dt, time, worldHue())
            showcase.tintSky(bgTop, bgBottom)
            showcase.aim(rig)
            return
        } else if (showcase.active) {
            showcase.exit(bgTop, bgBottom)
            introT = if (showcase.shop) shopMenuIntroT else 1.8f
            if (!showcase.shop) {
                rig.reset(); rig.intro = 0f; rig.roll = 0f; rig.wide = 0f
            }
            // The shop's reverse transition already restored the menu sky. Replaying the older
            // showcase fade here jumps back to a dark sky and flashes brightly in Sunset Dunes.
            skyBlend = if (showcase.shop) 0f else 1f
        }

        if (!started && autoStart && time > 0.05f) {
            start()
            if (idleBotStart && Settings.devMode && Stage.interactions.get() == initialInteraction) idlePilot.start(time)
        }
        // Player/track still describe the start of this simulation slice.
        if (idlePilot.active && live()) idlePilot.drive(time - dt, spd, timeScale, track,
            player.pilotBody(powerUps.jet.left),
            if (runT >= 1.5f) cube.run.bot.JetMotion(difficulty.speed() * runSkin.speedMultiplier,
                jetBoost, if (player.flying) powerUps.jet.left else 0f) else null, ::steer)
        if (jackpot.active) { tickJackpot(dt); if (jackpot.active) return }
        if (Stage.endRun) { Stage.endRun = false; if (live()) crash() } // dev tool: END RUN from the pause card

        startWarp.update(dt)
        rig.warp = startWarp.fov
        // the Calm filter settles in with the run and lifts again for the menus
        val calmTarget = if (started && !dead && Skins.Ability.CALM in runSkin.abilities) 1f else 0f
        calmWash += (calmTarget - calmWash) * min(1f, dt * 0.8f)
        if (started && !dead) {
            jetBoost += ((if (player.flying) 1f else 0f) - jetBoost) * min(1f, dt * 2f)
            val slowing = bubble.active && Skins.Ability.BUBBLE_SLOWMO in runBubble.abilities
            bubbleSlow += ((if (slowing) 1f else 0f) - bubbleSlow) * min(1f, dt * 3f)
            runT += dt
            session.runSeconds(runT.toInt())
            // A killed app (force stop, a crash) loses at most these seconds of the run. Only the named keys:
            // the exact image costs the GL thread a frame or more, so it is taken when the run stands still.
            if (runT - lastCheckpointT >= CHECKPOINT_SECONDS && live()) {
                checkpoint()?.let { RunVault.save(it) }
                if (runT - statsFlushT >= STATS_SECONDS) { statsFlushT = runT; Stats.flush() }
            }
            val ease = min(1f, (runT - rampFrom) / 1.5f).let { it * it * it * (it * (it * 6f - 15f) + 10f) } // the start: the road winds up, the camera drops in
            rig.intro = introAtStart + (1f - introAtStart) * ease
            spd = launchSpeed + (difficulty.speed() * runSkin.speedMultiplier * (1f + JetFlight.SPEED_UP * jetBoost) - launchSpeed) * ease
            spd *= 1f - (1f - bubbleSlowSpeed) * bubbleSlow
            if (fire.tick(dt, player.px, player.py) > 0) { rig.punch(0.45f); startWarp.boost(fire.presses, fire.mostPresses) }
            difficulty.ramp(dt)
        } else if (!started) {
            spd = 0f // nothing moves before the run: the cube waits at the line
            player.idle(dt)
            introT = if (opening.active) 1.8f else introT + dt
            val k = min(1f, introT / 1.8f).let { it * it * it * (it * (it * 6f - 15f) + 10f) }
            rig.intro = -2.2f + 2.2f * k // the menu shot swoops in from high and far back and settles
        } else {
            if (voidFall.active) { voidFall.update(dt, player.forward); spd = voidFall.speed } // a fall: the camera glides on after the cube
            else spd = max(0f, spd - spd * 2.4f * dt) // death: world glides to a stop
            deathT = min(deathT + dt, 2.5f)
            if (!gameOverShown && (if (voidFall.active) voidFall.done else deathT >= deathAnimTime)) { gameOverShown = true; session.gameOver() }
        }
        if (dead == pausable) { pausable = !dead; session.setPausable(pausable) }
        val mv = spd * dt
        dist += mv
        if (started && !dead) session.distanceCovered(dist.toInt())
        Lanes.tick(dt)
        track.alignLaneSpacing()
        Terrain.scroll(mv, dt)
        // the Kaleidoscope: the sky and the road never hold a colour; the camera sways
        kaleido += ((if (bonus == Bonus.KALEIDO) 1f else 0f) - kaleido) * min(1f, dt * 1.5f)
        val glide = if (dt > 0f && !dead) (player.px - lastPx) / dt else 0f // a falling cube does not bank the camera
        lastPx = player.px
        if (kaleido > 0.001f) {
            kaleidoHue += dt * 70f
            rig.roll = 7f * kaleido * sin(time * 1.1f)
        } else rig.roll += (space.bank(glide) + inverted.roll - rig.roll) * min(1f, dt * 4f)
        rig.wide += ((if (Lanes.count > 3) 1f else 0f) - rig.wide) * min(1f, dt * 2f)
        if (started && !dead && !Settings.devMode) {
            val t = difficulty.tier()
            if (t > curTier) { curTier = t; fx.tierUp(t, worldHue()); rig.punch(0.5f) }
        }
        track.tier = curTier
        if (BuildConfig.DEBUG && Settings.devMode && Settings.testJetEvery >= 0f && started && !dead && !player.flying && runT > 2f) {
            jetGroundT += dt // dev: another flight after a beat on the ground
            if (jetGroundT >= Settings.testJetEvery) { jetGroundT = 0f; collectPickup(Row(-0.5f, arrayListOf()).apply { pickup = Pickup.JET }, -0.5f) }
        }

        // ---- the world: sky cross-fade, roadside, the next gate
        worlds.tick(dt)
        bgTop.set(worlds.skyTop); bgBottom.set(worlds.skyBottom)
        if (skyBlend > 0f) {
            skyBlend = max(0f, skyBlend - dt * 2.2f)
            bgTop.lerp(showcase.stageTop, skyBlend); bgBottom.lerp(showcase.stageBottom, skyBlend)
        }
        if (kaleido > 0.001f) {
            bgTop.lerp(hsvInto(tmpCol, kaleidoHue, 0.85f, 1f), kaleido * 0.85f)
            bgBottom.lerp(hsvInto(tmpCol, kaleidoHue + 120f, 0.9f, 0.55f), kaleido * 0.85f)
        }
        space.tintSky(bgTop, bgBottom)
        when (scenery.scroll(mv)) {
            Scenery.PASSED_WORLD -> worlds.gatePassed()?.let { scenery.enter(it); fx.worldGate(worlds.gateColor()); rig.punch(0.7f); session.setWorld(it.name) }
            Scenery.PASSED_START -> {
                startGateRunT = runT
                fx.startGate(player.trailCol())
                rig.punch(0.9f)

            }
        }
        scenery.tick(dt, mv)
        if (live()) {
            track.speed = difficulty.speed() * runSkin.speedMultiplier
            obstacles.roadHue = roadHue(track.bonus)
            track.spawn(mv, worldHue(), session.score, dt)
            prepareToxicCoins()
            prepareCoalGems()
        }

        val pillWasOn = redPill.timer.active
        redPill.tick(dt, started && !dead)
        // A crash stops the pill before it runs out, so only a survived trip ends on its own.
        if (pillWasOn && !redPill.timer.active && started && !dead) session.redPillSurvived()
        bgTop.lerp(Color.BLACK, redPill.blend)
        bgBottom.lerp(Color.BLACK, redPill.blend)
        if (opening.active) {
            bgTop.lerp(CubeOpening.INK, 1f-opening.worldAmount)
            bgBottom.lerp(CubeOpening.INK, 1f-opening.worldAmount)
        }

        // ---- timed power-ups
        if (started && !dead) {
            powerUps.magnet.tick(dt)
            powerUps.mult.tick(dt)
            if (bubble.active && powerUps.magnet.active && powerUps.mult.active && powerUps.jet.active) session.fullKitHeld()
            if (player.flying) jetFlight.secondsLeft(spd)?.let { powerUps.jet.hold(it) } // the strip's arrival is the clock
            if (powerUps.jet.tick(dt)) endJet()
            else if (player.flying) jetFlight.steer(powerUps.jet.left, jetLandingY())
        }

        if (!dead) {
            refreshJumpAbility()
            player.hover = bonus == Bonus.FLOAT
            player.lowGravity = bonus == Bonus.SPACE
            val gh = if (player.flying) 0f else groundAt(player.px)
            padWall?.let { wall -> if (wall.z > PadArc.REACH || !player.holdOver(wall.z, wallTop(wall), spd, dt)) padWall = null }
            when (val event = player.update(dt, mv, time, worldHue(), trail = started, groundH = gh, stream = spd * 0.55f)) {
                Player.EV_LANDED, Player.EV_GROUND_POUND -> {
                    if (event == Player.EV_GROUND_POUND && live()) {
                        session.groundPounded()
                        Stats.add(Stats.SLAMS)
                        if (bubble.active && Skins.Ability.POUND_MAGNET in runBubble.abilities) poundMagnet()
                    }
                    if (styleCombo > 0) { fx.styleLand(styleCombo, player.px, player.py); styleCombo = 0 }
                }
                Player.EV_SIDE_HIT -> if (started) sideHit(gh)
            }
            if (live()) countMoves()
            // Off the edge in space: once its centre is past the kerb, nothing holds it up.
            if (live() && player.steppedOff && abs(player.px) > Lanes.halfRoad) fallIntoSpace(VoidFall.Kind.EDGE)
            riftRules()
        } else if (player.falling) fallStep(dt, mv)
        bubble.update(dt, time, player.px + player.nudge, player.py + Terrain.y(0f))
        refreshJumpAbility()
        showScoreBoost(live() && scoreBoosted())
        val cooldown = kotlin.math.ceil(bubble.cooldownLeft).toInt()
        if (cooldown != shownBubbleCooldown) { shownBubbleCooldown = cooldown; session.setBubbleCooldown(cooldown) }

        // ---- obstacle rows: move, collide, score; coins: magnet + collect; pickups
        track.scroll(mv, time, dt)
        space.tick(dt, mv, time, alive = !dead)
        inverted.tick(dt, if (dt > 0f) mv / dt else track.speed, track)
        invert = inverted.screenInvert; mirrorX = inverted.mirrorX
        worlds.hold = space.inside
        fx.stardust = bonus == Bonus.SPACE
        debris.update(dt, mv)
        zenDissolve.update(dt, mv)
        collide(dt)
        judgeSweep()

        rig.holdHigh = player.flying && player.descending
        if (voidFall.active) chaseFall(dt)
        else rig.chase(dt, player.px, player.py, player.ground, deathT, spd)
        if (opening.active) opening.pose(player, cam, worldHue())
    }

    /**
     * The shot while the cube falls: the chase as it was when the cube was
     * lost, gliding on by its own momentum and never turning (Space's sky is
     * painted to the view). It stays above the road, so the road is always a
     * floor: it drifts after the cube and leans down a little over the lip,
     * and you watch the cube drop away through the glass.
     */
    private fun chaseFall(dt: Float) {
        rig.chase(dt, voidFall.startX, voidFall.startY, player.ground, 0f, spd)
        val follow = if (voidFall.kind == VoidFall.Kind.EDGE) 0.85f else 0.5f
        cam.position.x += (player.px - voidFall.startX) * follow * voidFall.drift
        cam.position.y = max(FALL_CAMERA_FLOOR, cam.position.y - FALL_DIP * voidFall.drift)
        cam.update()
        cam.project(fallSeen.set(player.px + WorldBend.dx(player.pz), player.py + Terrain.y(0f) + WorldBend.dy(player.pz), player.pz))
        voidFall.seen(showFallingCube() && fallSeen.y > -sh * 0.03f && fallSeen.x > -sw * 0.05f && fallSeen.x < sw * 1.05f, dt)
    }

    /** The wall the pad just launched from has to carry the cube over ([PadArc]); null when no arc is held. */
    private var padWall: Row? = null

    /** The wall only a launch clears on the row right after [pad]'s, if there is one (the road never lays it anywhere else). */
    private fun wallAfter(pad: Row): Row? {
        var next: Row? = null
        for (r in track.rows) if (r.z < pad.z && (next == null || r.z > next.z)) next = r
        return next?.takeIf { it.needsLaunch && wallTop(it) > 0f }
    }

    private fun wallTop(row: Row): Float {
        var top = 0f
        for (ob in row.obs) if (ob.type == ObType.SOLID) top = max(top, ob.top)
        return top
    }

    /** One pass over the rows: obstacles (box overlap), pads, pickups, coins, scoring. */
    private fun collide(dt: Float) {
        val cubeBottom = player.cubeBottom
        val headY = player.headY
        val px = player.px; val py = player.py
        val immune = player.flying && !player.descending // cruising above it all; coming down, the road counts again
        val pull = if (powerUps.magnet.active) 7.5f else 0f // only a MAGNET pulls; otherwise you have to touch them
        for (row in track.rows) {
            if (row.portal >= 0 && started && !dead && row.z > 0f) crossPortal(row)
            if (row.twist != 0 && started && !dead && row.z > 0f) { inverted.twist(row.twist); row.twist = 0 }
            if (started && !dead && abs(row.z) < 0.95f) {
                for (ob in row.obs) {
                    if (ob.type == ObType.PAD) { // a springboard: harmless, launches you when you run onto it
                        if (!ob.used && !player.air && !player.flying && abs(row.z) < 0.75f && abs(px - ob.x) < 0.85f) {
                            ob.used = true
                            player.launch(12.5f)
                            padWall = wallAfter(row)
                            fx.bounce(px, py, ob.col)
                            rig.punch(0.7f)
                        }
                        continue
                    }
                    if (immune || ob.phased || ob.type != ObType.SOLID || ob.pit && isRift(ob)) continue
                    val lat = ob.lateral(px)
                    if (lat >= 0f) { row.minClear = min(row.minClear, lat); continue } // beside it: the lateral gap is the clearance
                    val vert = max(cubeBottom - ob.top, ob.bottom - headY)              // over / under it: the vertical gap (positive = clear)
                    row.minClear = min(row.minClear, vert)
                    if (abs(row.z) < 0.82f && vert < -0.02f) {
                        if (idlePilot.active) pilotContacts++
                        if (!bubble.active && phase(ob)) continue
                        hit(row); break
                    }
                }
            }
            if (started && !dead && row.pickup != Pickup.NONE) { // run into it
                val cz = row.z + Row.PICKUP_DZ
                if (!row.pickupMissed && abs(cz) < 0.9f && abs(px - row.pickupX) < 0.95f && py < 1.7f) collectPickup(row, cz)
                else if (!row.pickupMissed && cz > 1.1f) {
                    row.pickupMissed = true
                    if (row.pickup == Pickup.BOX && !row.idle) session.mysteryBoxMissed()
                }
            }
            row.coins?.let { coins ->
                if (row.z > -12f && started && !dead) {
                    for (c in coins) {
                        if (dead) break
                        if (c.taken) continue
                        val cz = row.z + c.dz
                        if (c.missed) continue
                        if (!c.toxic && ((pull > 0f && abs(cz) < pull) || c.pullStarted)) { // magnet: coins fly to you
                            c.pullStarted = true
                            val k = min(1f, dt * 11f)
                            c.x += (px - c.x) * k
                            c.y += (py - c.y) * k
                            c.dz += (-cz / 2) * k
                        }
                        if (abs(cz) < 0.8f && abs(px - c.x) < 0.85f && abs(py - c.y) < 0.85f) {
                            collectCoin(c, cz)
                        } else if (cz > 1.1f) { // it's behind you — the streak breaks; the coin keeps sliding past the camera
                            c.missed = true
                            coinStreak = 0
                            if (c.flight != 0 && c.flight == sweepFlight && !c.toxic) sweepClean = false
                        }
                    }
                }
            }
            if (!row.scored && row.z > 1.2f) {
                row.scored = true
                if (started && !dead && !row.idle && !row.scoreless) scoreRow(row)
            }
        }
    }

    /**
     * Sky Sweeper: once the flight is down and nothing of its line is left
     * ahead, it counts if every coin on it was taken. Green Toxic coins are
     * never asked for; the landing's checkerboard is not on the line.
     */
    private fun judgeSweep() {
        if (sweepFlight == 0 || player.flying || !live()) return
        if (!sweepClean) { sweepFlight = 0; return }
        for (row in track.rows) for (c in row.coins.orEmpty()) {
            if (c.flight == sweepFlight && !c.taken && !c.missed && !c.toxic) return
        }
        if (sweepTaken > 0) session.skySwept()
        sweepFlight = 0
    }

    /** Jumps and rolls since the last frame go into the lifetime stats (two int compares a frame). */
    private fun countMoves() {
        if (player.takeOffs != countedTakeOffs) { Stats.add(Stats.JUMPS, (player.takeOffs - countedTakeOffs).toLong()); countedTakeOffs = player.takeOffs }
        if (player.rolls != countedRolls) { Stats.add(Stats.ROLLS, (player.rolls - countedRolls).toLong()); countedRolls = player.rolls }
    }

    /** Through a portal: the world changes shape (or back). */
    private fun crossPortal(row: Row) {
        val oldCount = Lanes.count
        val wasSpace = bonus == Bonus.SPACE
        if (bonus == Bonus.INVERTED) inverted.exit()
        val id = track.crossPortal(row)
        bonus = id
        if (id != Bonus.NONE) Stats.add(Stats.PORTALS)
        // Only real runs shape the next pick: dev mode's and the test worlds' forced portals would skew it.
        if (id != Bonus.NONE && !Settings.devMode && Settings.testLoopWorld < 0 && Settings.testBonus < 0) Progress.setPortalHistory(track.portalRecent)
        player.remapLane(oldCount, Lanes.count)
        if (id == Bonus.NONE) player.hover = false
        Terrain.set(id == Bonus.HILLS)
        session.setBonus(id)
        if (id == Bonus.INVERTED) inverted.enter()
        if (id == Bonus.SPACE || wasSpace) { // into space and out: a warp, not a bang
            if (id == Bonus.SPACE) space.enter(Random.nextInt()) else space.exit()
            fx.warp(if (id == Bonus.SPACE) space.neon else hsvInto(tmpCol, 200f, 0.5f, 1f))
            rig.punch(0.6f)
            return
        }
        val col = hsvInto(tmpCol, if (id == Bonus.NONE) 200f else Bonus.get(id).hue, 0.5f, 1f)
        fx.worldGate(col)
        flash(Color.WHITE, 0.7f)
        slowMo(0.35f, 0.4f)
        rig.punch(1f)
    }

    // ------------------------------------------------------------- rendering

    override fun renderHud(shapes: ShapeRenderer, w: Float, h: Float) {
        if (gift.active || showcase.active || dead || Stage.paused || jackpot.active) return
        startWarp.render(shapes, cam, w, h)
        powerUps.drawBars(shapes, w, h, time, if (bubble.active) bubble.timer else null, redPill.timer)
    }

    override fun renderWorldBatched() {
        setMatrixAmount(if (gift.active || showcase.active) 0f else redPill.blend)
        if (gift.active) { fogColor.set(bgBottom); syncFog(); gift.render(time); return }
        if (showcase.active) {
            if (showcase.shop && showcase.menuVisibility > 0f) {
                setWorldOpacity(showcase.menuVisibility)
                renderTrackScene(backdrop = false)
                setWorldOpacity(1f)
            }
            fogColor.set(bgBottom); syncFog(); showcase.render(time)
            return
        }
        setWorldOpacity(openingWorld)
        if (openingWorld > .001f) renderTrackScene()
        setWorldOpacity(1f)
    }

    /** The road scene. [backdrop] false leaves out Space's opaque sky (the shop fades the road in and out). */
    private fun renderTrackScene(backdrop: Boolean = true) {
        // haze target ≈ the sky gradient at the horizon, so the far track end and
        // freshly spawned rows dissolve into the background instead of popping in
        fogColor.set(bgBottom).lerp(bgTop, space.fogMix(worlds.fogMix))
        syncFog()
        space.rifts.update(track.rows)
        trackArt.glassRifts = space.blend > 0f
        renderProbe?.invoke("road")
        // Coins near the lens shrink away while the cube falls: the camera glides on into the arc it missed.
        trackArt.coinFade = if (voidFall.active) (voidFall.t / 0.3f).coerceIn(0f, 1f) else 0f
        trackArt.passedCoinsFade = bonus == Bonus.SPACE || voidFall.active
        scenery.renderRoad()
        renderProbe?.invoke("course")
        trackArt.render(track, time, kaleido, kaleidoHue)
        if (space.blend > 0f) space.rifts.render()
        debris.render()
        zenDissolve.render()
        val wind = if (dead) 0f else ((spd - 13f) / 15f).coerceIn(0f, 1f)
        scenery.biome.veil = redPill.blend
        inverted.renderGates(track, time)
        renderProbe?.invoke("roadside")
        scenery.render(if (player.flying) 1f else wind, time)
        if (backdrop) space.sky.render(time, if (dead) 0f else ((spd - 8f) / 20f).coerceIn(0f, 1f))
        if (jackpot.active) jackpot.render()
    }

    override fun renderWorldBackdrop(shapes: ShapeRenderer) {
        if (showcase.active && showcase.shop) showcase.renderShapes(shapes, time)
        else if (!showcase.active && !gift.active) {
            bendShapes(shapes, on = false) // the painted sky never bends
            scenery.renderBackdrop(shapes, cam, time, openingWorld)
            space.deco.render(shapes, cam, time)
            bendShapes(shapes, on = true)
        }
    }

    override fun renderWorldShapes(shapes: ShapeRenderer) {
        if (gift.active) gift.renderShapes(shapes, time)
        else if (showcase.active && !showcase.shop) showcase.renderShapes(shapes, time)
        else if (!showcase.active) {
            bendShapes(shapes, on = false)
            scenery.renderShapes(shapes, time, openingWorld)
            space.sky.renderShapes(shapes, time)
            bendShapes(shapes, on = true)
            trackArt.renderCues(shapes, track, openingWorld, redPill.blend)
            if (jackpot.active) jackpot.renderShapes(shapes, time)
        }
    }

    override fun renderWorld(batch: ModelBatch, env: Environment) {
        if (gift.active) return
        if (showcase.active) { player.render(batch, env); return }
        if (jackpot.active) {
            player.jackpotPose(time, worldHue(), player.px, jackpot.cubeY, jackpot.cubeYaw, jackpot.cubeTip, jackpot.cubeScale, jackpot.cubeGold, trackArt.gold)
            player.render(batch, env)
            return
        }
        if (!dead || showFallingCube() && !beneathGlass()) player.render(batch, env, Terrain.y(0f))
    }

    /** A falling cube shows until the run-over pages. */
    private fun showFallingCube() = voidFall.active && player.falling

    // The glass road writes depth: a cube dropping through it must be drawn first to show beneath.
    override fun beneathGlass() = showFallingCube() && space.blend > 0f && !gift.active && !showcase.active && !jackpot.active

    override fun renderBeneathGlass(batch: ModelBatch, env: Environment) = player.render(batch, env, Terrain.y(0f))

    override fun renderBlended() {
        if (gift.active) { gift.renderBlended(cam, time); return }
        if (showcase.active) { showcase.renderBlended(cam, time); return }
        if (!dead && !jackpot.active) bubble.render(cam, time)
        for (r in track.rows) { // floating bubble pickups: little soap bubbles
            if (r.pickup != Pickup.BUBBLE) continue
            val cz = r.z + Row.PICKUP_DZ
            if (cz < -Fog.end) continue
            val s = 1.25f + 0.06f * sin(time * 5f + r.visualPhase)
            bubbles.draw(cam, r.pickupX, 0.95f + 0.12f * sin(time * 3f + r.visualPhase), cz, s, s, s, time * 50f, time, 170f, 270f, 0.6f, 2.4f, 0.12f, 1f - Fog.at(cz), BubbleSkins.IRIS)
        }
    }
    /**
     * The app is leaving the foreground (home, a call, the task swiped away): keep the run
     * first. Only a host that is closing on purpose ([closing]) leaves nothing behind.
     */
    override fun pause() {
        idlePilot.stop(); space.pauseAudio()
        if (suspended) Unit // kept for later: already saved, and the app is closing
        else if (closing) { if (live()) RunVault.clear() }
        else if (keep()) recordScore()
        super.pause()
    }

    /** Set by the activity when it is finishing rather than going to the background. */
    @Transient @Volatile var closing = false

    /** Tests only (see [RunVault.instrumented]): a test closing its host drops the run it left live. */
    fun dropLiveRun() { if (started && !suspended) RunVault.clear() }
    override fun dispose() { Progress.zenRun = false; idlePilot.close(); scenery.biome.sky.dispose(); space.deco.dispose(); showcase.dispose(); super.dispose() }

    private companion object {
        /** A rehearsal frame this quick (simulation plus issuing the draw) counts as settled. */
        const val REHEARSAL_CALM = 10_000_000L
        const val REHEARSAL_LIMIT = 1_200_000_000L
        /** Seconds of run between automatic checkpoints. */
        const val CHECKPOINT_SECONDS = 3f
        /** Seconds of run between lifetime-stats writes (run ends and pauses write too). */
        const val STATS_SECONDS = 30f
        /** [groundAt] over a void: far below anything the cube could land on. */
        const val NO_FLOOR = -100f
        /** Gravity's share once a cube has fallen off the road in space (it is [Player.LOW_G] on it). */
        const val SPACE_FALL_G = 0.34f
        /** Off the road in space a fall settles to a slow drift (terminal speed = gravity / drag). */
        const val SPACE_FALL_DRAG = 2.2f
        /** How far below the road (cube centre) a cube coming up at the far lip can still scramble onto it. */
        const val LEDGE = 0.75f
        /** Below this (cube centre) not even a double jump climbs out of a rift. */
        const val DEEP = -1.9f
        /** How far the fall camera sinks towards the lip in space (it never goes below the road). */
        const val FALL_DIP = 0.7f
        /** The fall camera's lowest height: the road stays a floor beneath the shot. */
        const val FALL_CAMERA_FLOOR = 1.6f
    }
}

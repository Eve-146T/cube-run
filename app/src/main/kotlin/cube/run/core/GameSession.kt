package cube.run.core

/**
 * Bridge between a game and its host (HUD, scoring, lifecycle).
 * Safe to call from any thread (3D games call from the GL thread).
 */
interface GameSession {
    val score: Int
    val isOver: Boolean

    /** Sets the HUD score. Ignored after gameOver(). */
    fun setScore(v: Int)

    fun addScore(d: Int = 1)

    /** Called once when a run actually begins (first input), e.g. to hide pre-run options. */
    fun runStarted() {}

    /** Accepted lane changes and road remaps, reported immediately rather than sampled per frame. */
    fun laneChanged(lane: Int, laneCount: Int) {}
    fun userLaneSwipe(from: Int, to: Int) {}

    /** A physical track coin was collected, even if its net coin reward is zero. */
    fun coinPickedUp() {}

    /** One uncollected mystery box passed out of reach. Called once per box. */
    fun mysteryBoxMissed() {}

    /** Present a jackpot already included in the run coin total; never bank it twice. */
    fun jackpotWon(amount: Int) {}
    fun nearMiss() {}
    fun powerupPickedUp() {}
    fun boxCollected() {}
    /** A fatal collision while reaching for a nearby mystery box. Saves do not count. */
    fun riskyBoxDeath() {}
    /** One airborne slam reached the ground during a live run. */
    fun groundPounded() {}
    fun coalCollected() {}
    /** Bubbles or a second wind shattered [count] solid obstacles. The jackpot's shockwave does not count. */
    fun obstaclesSmashed(count: Int) {}
    /** The Ghost cube slipped through an obstacle. */
    fun obstaclePhased() {}
    /** The run ended mid jetpack flight. */
    fun diedFlying() {}
    fun fullKitHeld() {}
    /** Every coin on a jetpack flight's line was collected (the landing's checkerboard aside). */
    fun skySwept() {}
    /** A red pill ran its whole course without a crash. */
    fun redPillSurvived() {}
    /** A bonus world's feat ([value] for counted ones): the achievement metric [id] reached it this run. */
    fun worldFeat(id: String, value: Int = 1) {}
    fun distanceCovered(metres: Int) {}
    fun runSeconds(seconds: Int) {}
    fun runCrashed(seconds: Float) {}
    /** False while the cube is down: the crash plays out, nothing to pause. */
    fun setPausable(on: Boolean) {}

    /** Bank the cumulative run total now, without advancing a jackpot presentation on the HUD. */
    fun bankRunCoins(total: Int) {}

    /** Coins collected so far this run; banked immediately and shown on the HUD. */
    fun setCoins(v: Int) {}

    /** Bubble shields left in stock (shown as a HUD hint). */
    fun setBubbles(v: Int) {}
    fun setBubbleCooldown(seconds: Int) {}
    /** Rows score double right now (the 2× pickup or a Double Score bubble): the HUD score turns pink. */
    fun setScoreBoost(on: Boolean) {}

    /** Mystery boxes collected so far this run (opened on the run-over screens). */
    fun setBoxes(v: Int) {}

    /** One collectible shard; banked immediately. */
    fun addShard(kind: Int) {}

    /** The world the player is running through (shown on the results). */
    fun setWorld(name: String) {}

    /** The fire-boost window opened/closed ([taps] used so far, [max] allowed). */
    fun setBoost(open: Boolean, taps: Int, max: Int) {}

    /** A portal was entered (a `data.Bonus` id) or left (-1). */
    fun setBonus(id: Int) {}

    /**
     * The 3D gift stage just opened a box (see [Stage]); [kind] is a
     * `Progress.BoxReward` kind; [cat]/[id] name the wardrobe item for SKIN.
     */
    fun boxOpened(kind: Int, amount: Int, cat: Int, id: Int) {}

    /**
     * Ends the run: saves the high score, plays the
     * success/fail sound + haptic, and shows the run-over screens.
     * The game's update loop keeps running afterwards (for death animation) —
     * guard gameplay logic with [isOver].
     */
    fun gameOver()

    /** The run is lost (the crash, before its animation): settle what must survive a kill during the fall. */
    fun runLost() {}

    /** MENU / RESTART quit the run early (see GameHostSession.abandonRun). */
    fun abandonRun() {}

    /** The run's own counters for a checkpoint; null when this session keeps none. */
    fun checkpoint(): org.json.JSONObject? = null

    /** A suspended run continues from [state] instead of starting anew. */
    fun resumeRun(state: cube.run.data.RunVault.Snapshot) {}

    /** The resumed run waits, frozen, for the one tap that lets it go on (the HUD's TAP TO RESUME). */
    fun awaitResumeTap() {}
}

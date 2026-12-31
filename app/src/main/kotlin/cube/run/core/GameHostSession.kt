package cube.run.core

import android.app.Activity
import cube.run.data.Skins
import cube.run.data.Progress
import cube.run.data.Settings
import cube.run.data.Trails
import cube.run.data.Scores
import cube.run.ui.Hud
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The GameSession implementation: marshals score/coins/game-over to the HUD on the UI thread. */
class GameHostSession(
    private val activity: Activity,
    private val id: String,
    private var chrome: Hud? = null,
) : GameSession {

    private val scoreV = AtomicInteger(0)
    private val coinsV = AtomicInteger(0)
    private val boxesV = AtomicInteger(0)
    private val over = AtomicBoolean(false)
    private val shardsV = java.util.concurrent.atomic.AtomicIntegerArray(3)

    @Synchronized override fun addShard(kind: Int) {
        if (!over.get() && kind in 0..2) {
            shardsV.incrementAndGet(kind)
            if (!Progress.zenRun) Progress.addShards(kind, 1)
            if (runHasStarted) {
                shardMask = shardMask or (1 shl kind)
                Progress.bestMetric("shard_hunter", shardMask)
            }
        }
    }

    private var runHasStarted = false
    private var centerLaneObserved = false
    private var stayedCentered = true
    private var stayedCoinless = true
    private var missedBoxes = 0
    private var noPowerup = true
    private var runBoxesCollected = 0
    private var runGroundPounds = 0
    private var runSmashed = 0
    /** Boost presses this run has made, the start speed setting's included. */
    private var runBoosts = 0
    /** Whole seconds alive this run: Long Con's record is the exact time, not the last ten. */
    private var runAlive = 0
    private var bonusMask = 0
    private var shardMask = 0
    private var lastDistance = 0
    private var observedDistance = 0
    private var lastSwipeFrom = -1
    private var lastSwipeTo = -1
    private var lastSwipeAt = 0L
    private var reversals = 0
    private var runSkin = 0
    private var silentAtStart = false
    private var silentRevision = 0
    /** Silent, and stripped of everything else too: free bubble, no trail, quiet coins, no head start. */
    private var barestAtStart = false
    /** Silent but Deadly: the Toxic cube with quiet coins, kept on all run (its green coins barely show). */
    private var quietToxic = false

    init {
        // Older versions saved dev scores to the leaderboard while excluding
        // achievement progress. Reconcile that existing best without requiring
        // another record-breaking run or a full process restart.
        Progress.recordRunProgress(Scores.best(id), 0)
    }

    override val score: Int get() = scoreV.get()
    override val isOver: Boolean get() = over.get()

    /** A new run can share its host and GL resources without sharing any scoring state. */
    @Synchronized fun resetToMenu() {
        over.set(false); scoreV.set(0); coinsV.set(0); boxesV.set(0)
        for (i in 0..2) shardsV.set(i, 0)
        runHasStarted = false; centerLaneObserved = false; stayedCentered = true; stayedCoinless = true; quietToxic = false
        missedBoxes = 0; noPowerup = true; runBoxesCollected = 0; runGroundPounds = 0; bonusMask = 0; shardMask = 0
        runSmashed = 0; runBoosts = 0; runAlive = 0
        lastDistance = 0; observedDistance = 0; lastSwipeFrom = -1; lastSwipeTo = -1
        lastSwipeAt = 0L; reversals = 0
        Progress.clearRunCoins()
    }

    @Synchronized override fun setScore(v: Int) {
        if (over.get()) return
        scoreV.set(v)
        Progress.recordRunProgress(v, 0)
        recordRunChallenges(v)
        ui { it.setScore(v) }
    }

    @Synchronized override fun addScore(d: Int) {
        if (over.get()) return
        val v = scoreV.addAndGet(d)
        Progress.recordRunProgress(v, 0)
        recordRunChallenges(v)
        ui { it.setScore(v) }
    }

    @Synchronized override fun runStarted() {
        runHasStarted = true
        centerLaneObserved = false
        stayedCentered = true
        stayedCoinless = true
        missedBoxes = 0
        noPowerup = true; runBoxesCollected = 0; runGroundPounds = 0; bonusMask = 0; shardMask = 0; runSmashed = 0; runAlive = 0
        lastDistance = 0; observedDistance = 0; lastSwipeFrom = -1; lastSwipeTo = -1; reversals = 0
        runSkin = Progress.skin
        quietToxic = runSkin == Skins.TOXIC_ID && Settings.quietCoins
        silentAtStart = runSkin == 0 && !Settings.soundEnabled && !Settings.hapticsEnabled
        silentRevision = Settings.audioHapticRevision
        barestAtStart = silentAtStart && Progress.bubbleSkin == 0 && Progress.trail == Trails.NONE_ID &&
            Settings.quietCoins && Settings.effectiveStartSpeed == 0
        Progress.clearRunCoins()
        Progress.addMetric("regular")
        ui { it.hideOptions() }
    }

    @Synchronized override fun laneChanged(lane: Int, laneCount: Int) {
        if (!runHasStarted || over.get()) return
        centerLaneObserved = true
        // Once lost, eligibility stays lost even when two opposite inputs are
        // processed before the next render frame. Portal remaps preserve center.
        if (laneCount <= 0 || lane != laneCount / 2) stayedCentered = false
    }

    override fun userLaneSwipe(from: Int, to: Int) {
        if (!runHasStarted || over.get() || from == to) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (from == lastSwipeTo && to == lastSwipeFrom && now - lastSwipeAt <= 1_000L) {
            reversals++
            Progress.bestMetric("two_ez", reversals)
        }
        lastSwipeFrom = from; lastSwipeTo = to; lastSwipeAt = now
    }

    private fun recordRunChallenges(score: Int) {
        if (runHasStarted && !over.get() && runSkin == Skins.COAL_ID && score >= 1000) Progress.revealCoalAlchemy()
        if (runHasStarted && centerLaneObserved && stayedCentered) Progress.recordCenteredScore(score)
        if (runHasStarted && stayedCoinless) Progress.recordCoinlessScore(score)
        if (runHasStarted && noPowerup) Progress.bestMetric("untouchable", score.coerceAtMost(150))
        if (quietToxic && !Settings.quietCoins) quietToxic = false // the coins came back to full view: not this run
        if (runHasStarted && quietToxic) Progress.bestMetric(SILENT_BUT_DEADLY, score.coerceAtMost(SILENT_BUT_DEADLY_SCORE))
        // Live in steps of 50 so the bar needs no save on every point; game over records the exact score.
        if (runHasStarted && runBoosts >= FULL_THROTTLE_BOOSTS) Progress.bestMetric("full_throttle", score / 50 * 50)
    }

    @Synchronized override fun coinPickedUp() {
        if (runHasStarted && !over.get()) stayedCoinless = false
    }

    @Synchronized override fun mysteryBoxMissed() {
        if (!runHasStarted || over.get()) return
        missedBoxes = saturatedAdd(missedBoxes, 1)
        Progress.recordMissedBoxes(missedBoxes)
    }

    override fun jackpotWon(amount: Int) {
        if (over.get() || amount <= 0) return
        if (amount >= 5000) Progress.bestMetric("house_loses", 1)
        ui { it.showJackpot(amount) }
    }

    override fun nearMiss() { if (runHasStarted && !over.get()) Progress.addMetric("near_miss") }
    override fun powerupPickedUp() { noPowerup = false }
    override fun boxCollected() {
        if (!runHasStarted || over.get()) return
        runBoxesCollected++
        Progress.bestMetric("greedy", runBoxesCollected)
    }
    override fun coalCollected() { if (runHasStarted && !over.get()) Progress.addMetric("coal_miner") }
    override fun riskyBoxDeath() { if (runHasStarted && !over.get()) Progress.bestMetric("greed", 1) }
    override fun groundPounded() {
        if (!runHasStarted || over.get() || runGroundPounds >= 300) return
        runGroundPounds++
        Progress.bestMetric("pile_driver", runGroundPounds)
    }
    override fun obstaclesSmashed(count: Int) {
        if (!runHasStarted || over.get() || count <= 0) return
        runSmashed = saturatedAdd(runSmashed, count)
        Progress.bestMetric("juggernaut", runSmashed)
    }
    override fun obstaclePhased() { if (runHasStarted && !over.get()) Progress.addMetric("poltergeist") }
    override fun diedFlying() { if (runHasStarted && !over.get() && runSkin == Skins.TOXIC_ID) Progress.bestMetric("icarus", 1) }
    override fun fullKitHeld() { if (runHasStarted && !over.get()) Progress.bestMetric("full_kit", 1) }
    override fun skySwept() { if (runHasStarted && !over.get()) Progress.bestMetric("sky_sweeper", 1) }
    override fun redPillSurvived() { if (runHasStarted && !over.get()) Progress.bestMetric("neo", 1) }
    override fun worldFeat(id: String, value: Int) { if (runHasStarted && !over.get()) Progress.bestMetric(id, value) }
    override fun distanceCovered(metres: Int) {
        if (!runHasStarted || over.get() || metres <= lastDistance) return
        observedDistance = metres
        if (metres - lastDistance >= 100) {
            Progress.addMetric("long_hauler", metres - lastDistance)
            lastDistance = metres
        }
    }
    override fun runSeconds(seconds: Int) {
        if (!runHasStarted || over.get()) return
        runAlive = seconds
        if (seconds % 10 == 0) Progress.bestMetric("long_con", seconds)
    }
    override fun setPausable(on: Boolean) { ui { it.setPausable(on) } }
    override fun runCrashed(seconds: Float) {
        if (runHasStarted && !over.get() && seconds < 2f) Progress.addMetric("stage_fright")
    }

    @Synchronized override fun bankRunCoins(total: Int) {
        if (over.get()) return
        val value = total.coerceAtLeast(coinsV.get())
        val delta = value - coinsV.getAndSet(value)
        if (delta > 0 && !Progress.zenRun) Progress.addCoins(delta)
        if (value >= 10000) Progress.bestMetric("magpie", 10000)
    }

    @Synchronized override fun setCoins(v: Int) {
        bankRunCoins(v)
        if (!over.get()) ui { it.setRunCoins(coinsV.get()) }
    }

    override fun setBubbles(v: Int) {
        ui { it.setBubbles(v) }
    }

    override fun setBubbleCooldown(seconds: Int) { ui { it.setBubbleCooldown(seconds) } }
    override fun setScoreBoost(on: Boolean) { ui { it.setScoreBoost(on) } }

    override fun setBoxes(v: Int) {
        if (over.get()) return
        boxesV.set(v)
        ui { it.setBoxes(v) }
    }

    override fun setWorld(name: String) {
        ui { it.setWorld(name) }
    }

    override fun setBoost(open: Boolean, taps: Int, max: Int) {
        runBoosts = taps
        ui { it.setBoost(open, taps, max) }
    }

    override fun setBonus(id: Int) {
        if (runHasStarted && !over.get() && cube.run.data.Bonus.exists(id)) {
            bonusMask = bonusMask or (1 shl id)
            Progress.bestMetric("scenic_route", bonusMask)
            Progress.markMetricBit("globetrotter", id)
        }
        ui { it.setBonus(id) }
    }

    override fun boxOpened(kind: Int, amount: Int, cat: Int, id: Int) {
        ui { it.onBoxOpened(kind, amount, cat, id) }
    }

    @Synchronized override fun gameOver() {
        if (!over.compareAndSet(false, true)) return
        Progress.addMetric("long_hauler", observedDistance - lastDistance)
        // Zen cannot crash; only the developer's END RUN gets here, and a Zen run still keeps nothing.
        val zen = Progress.zenRun
        val finalScore = if (zen) 0 else scoreV.get()
        val runCoins = if (zen) 0 else coinsV.get()
        val boxes = if (zen) 0 else boxesV.get()
        val runShards = IntArray(3) { if (zen) 0 else shardsV.get(it) }
        Progress.bestMetric("magpie", runCoins)
        // Untouchable and Silent but Deadly are capped while they count live; the whole run's score is their record.
        if (runHasStarted && noPowerup && !zen) Progress.bestMetric("untouchable", finalScore)
        if (runHasStarted && runBoosts >= FULL_THROTTLE_BOOSTS && !zen) Progress.bestMetric("full_throttle", finalScore)
        if (runHasStarted && quietToxic && Settings.quietCoins && !zen) Progress.bestMetric(SILENT_BUT_DEADLY, finalScore)
        if (runHasStarted) Progress.bestMetric("long_con", runAlive)
        if (finalScore == 67) Progress.bestMetric("exactly_67", 1)
        if (finalScore >= 100 && silentAtStart && silentRevision == Settings.audioHapticRevision && !Settings.soundEnabled && !Settings.hapticsEnabled)
            Progress.bestMetric("silent_treatment", 1)
        if (finalScore >= 1000 && barestAtStart && silentRevision == Settings.audioHapticRevision && !Settings.soundEnabled &&
            !Settings.hapticsEnabled && Settings.quietCoins)
            Progress.bestMetric("very_silent_treatment", 1)
        if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) == 3)
            Progress.bestMetric("insomniac", 1)
        Progress.recordRunProgress(finalScore, 0)
        Progress.clearRunCoins()
        if (!zen) Progress.countRun()
        val prevBest = Scores.best(id)
        val isNew = finalScore > 0 && Scores.submit(id, finalScore)
        if (isNew) {
            SoundFx.play("success")
            Haptics.success()
        } else {
            SoundFx.play("fail")
            Haptics.fail()
        }
        ui { it.showRunOver(finalScore, prevBest, isNew, runCoins, boxes, runShards) }
    }

    private fun saturatedAdd(a: Int, b: Int) = (a.toLong() + b).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    private companion object {
        /** Full Throttle: every boost press the Even faster starts upgrade can give. */
        const val FULL_THROTTLE_BOOSTS = 10
        const val SILENT_BUT_DEADLY = "silent_but_deadly"
        /** Silent but Deadly's goal: capped while it counts live, like Untouchable. */
        const val SILENT_BUT_DEADLY_SCORE = 500
    }

    private val waiting = ArrayList<(Hud) -> Unit>()

    /** Attach after the first cube frame; keep every initial score/stock update in order. */
    fun attach(hud: Hud) {
        chrome = hud
        waiting.forEach { it(hud) }
        waiting.clear()
    }

    private fun ui(block: (Hud) -> Unit) = activity.runOnUiThread {
        val hud = chrome
        if (hud == null) waiting.add(block) else block(hud)
    }
}

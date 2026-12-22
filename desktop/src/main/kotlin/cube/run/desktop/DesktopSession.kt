package cube.run.desktop

import cube.run.core.GameSession
import cube.run.core.SoundFx
import cube.run.data.Progress
import cube.run.data.Scores
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray

/**
 * The desktop's [GameSession]: the minimal host the run needs — score, run
 * coins (banked into the persistent wallet), collected boxes and shards, and
 * the game-over handover (best score + success/fail sound). The Android
 * host's achievements and jackpot presentation stay on the phone.
 */
class DesktopSession : GameSession {

    private val scoreV = AtomicInteger(0)
    private val coinsV = AtomicInteger(0)
    private val boxesV = AtomicInteger(0)
    private val shardsV = AtomicIntegerArray(3)
    private val over = AtomicBoolean(false)

    @Volatile var runStarted = false; private set
    @Volatile var scoreBoost = false; private set
    /** The finished run's results, for the results screen. */
    @Volatile var finalScore = 0; private set
    @Volatile var prevBest = 0; private set
    @Volatile var runCoins = 0; private set
    @Volatile var runBoxes = 0; private set
    @Volatile var bubbles = 0; private set
    @Volatile var boostOpen = false; private set
    @Volatile var boostTaps = 0; private set
    @Volatile var boostMax = 0; private set
    @Volatile var world = ""; private set
    @Volatile var newBest = false; private set

    override val score: Int get() = scoreV.get()
    override val isOver: Boolean get() = over.get()
    val coins: Int get() = coinsV.get()
    val boxes: Int get() = boxesV.get()

    override fun setScore(v: Int) { if (!over.get()) scoreV.set(v) }
    override fun addScore(d: Int) { if (!over.get()) scoreV.addAndGet(d) }

    override fun runStarted() {
        runStarted = true
        coinsV.set(0); boxesV.set(0)
        for (i in 0..2) shardsV.set(i, 0)
    }

    override fun bankRunCoins(total: Int) {
        if (over.get()) return
        val value = total.coerceAtLeast(coinsV.get())
        val delta = value - coinsV.getAndSet(value)
        if (delta > 0 && !Progress.zenRun) Progress.addCoins(delta)
    }

    override fun setCoins(v: Int) = bankRunCoins(v)
    override fun setBubbles(v: Int) { bubbles = v }
    override fun setBubbleCooldown(seconds: Int) {}
    override fun setScoreBoost(on: Boolean) { scoreBoost = on }
    override fun setBoxes(v: Int) { if (!over.get()) boxesV.set(v) }

    override fun addShard(kind: Int) {
        if (!over.get() && kind in 0..2) {
            shardsV.incrementAndGet(kind)
            Progress.addShards(kind, 1)
        }
    }

    override fun setWorld(name: String) { world = name }
    override fun setBoost(open: Boolean, taps: Int, max: Int) {
        boostOpen = open; boostTaps = taps; boostMax = max
    }
    override fun setBonus(id: Int) {}
    /** The 3D gift stage just opened a box; the results flow polls this. */
    @Volatile var rewardSeq = 0; private set
    @Volatile var rewardKind = 0; private set
    @Volatile var rewardAmount = 0; private set
    @Volatile var rewardCat = -1; private set
    @Volatile var rewardId = -1; private set

    override fun boxOpened(kind: Int, amount: Int, cat: Int, id: Int) {
        rewardKind = kind; rewardAmount = amount; rewardCat = cat; rewardId = id
        rewardSeq++
    }

    override fun gameOver() {
        if (!over.compareAndSet(false, true)) return
        val zen = Progress.zenRun
        this.finalScore = if (zen) 0 else scoreV.get()
        runCoins = coinsV.get()
        runBoxes = boxesV.get()
        prevBest = Scores.best(SCORE_ID)
        newBest = finalScore > 0 && Scores.submit(SCORE_ID, finalScore)
        if (newBest) SoundFx.play("success") else SoundFx.play("fail")
        if (!zen) Progress.countRun()
        Progress.clearRunCoins()
    }

    /** A fresh run shares the session; like the Android host's reset, nothing carries over. */
    fun resetRun() {
        over.set(false); scoreV.set(0); coinsV.set(0); boxesV.set(0)
        for (i in 0..2) shardsV.set(i, 0)
        runStarted = false; newBest = false; scoreBoost = false; boostOpen = false
        finalScore = 0; prevBest = 0; runCoins = 0; runBoxes = 0
        Progress.clearRunCoins()
    }

    companion object {
        const val SCORE_ID = "cuberun"
    }
}

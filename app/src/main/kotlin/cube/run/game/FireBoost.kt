package cube.run.game

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.Vector3
import cube.run.core.Gdx3DGame
import cube.run.core.Haptics
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.core.hsvInto
import cube.run.data.Progress
import cube.run.data.Settings

/**
 * The fire boost: for the first [window] seconds of a run the HUD shows a
 * BOOST button; each tap (delivered through [Stage.boostRequests])
 * front-loads your speed. Five taps reach 80% of cruise speed; the
 * Even faster starts perk unlocks up to five further steps to maximum speed. The start speed
 * setting presses some of them before the run begins. This class owns the rules and tells the HUD
 * (through the session) when the window opens and closes.
 */
class FireBoost(private val game: Gdx3DGame, private val difficulty: Difficulty) {

    private val window = 15f
    private val maxTaps get() = Progress.maxStartPresses
    private val maxSpd = difficulty.cruiseSpd * 0.8f
    private val maxDiff = (maxSpd - difficulty.minSpd) / (difficulty.maxSpd - difficulty.minSpd)
    private var taps = 0
    /** Presses so far this run, and the most there can be. */
    val presses: Int get() = taps
    val mostPresses: Int get() = maxTaps
    private var runTime = 0f
    private var shown = false
    private val tmp = Vector3()
    private val tmpCol = Color()

    fun reset() {
        runTime = 0f
        shown = true
        Stage.boostRequests.set(0)
        // The chosen start speed is already pressed: the run launches into it, the rest stay to tap.
        taps = Settings.effectiveStartSpeed.coerceIn(0, maxTaps)
        if (taps > 0) difficulty.boostTo(target(taps))
        game.session.setBoost(available(), taps, maxTaps)
    }

    /** A resumed run keeps the presses it made and the part of the window it has used. */
    fun resume(presses: Int, seconds: Float) {
        runTime = seconds
        taps = presses.coerceIn(0, maxTaps)
        shown = available()
        game.session.setBoost(shown, taps, maxTaps)
    }

    val windowTime: Float get() = runTime

    /** Advance the window; apply any taps the HUD queued. Returns how many taps counted this frame. */
    fun tick(dt: Float, px: Float, py: Float): Int {
        runTime += dt
        var counted = 0
        var n = Stage.boostRequests.getAndSet(0)
        while (n-- > 0 && available()) { tap(px, py); counted++ }
        if (shown && !available()) { shown = false; game.session.setBoost(false, taps, maxTaps) }
        return counted
    }

    private fun target(presses: Int): Float =
        if (presses <= 5) difficulty.startDiff + (maxDiff - difficulty.startDiff) * (presses / 5f)
        else maxDiff + (1f - maxDiff) * ((presses - 5) / 5f)

    private fun available(): Boolean = runTime < window && taps < maxTaps

    /** One tap: bump difficulty a notch with a hot orange punch. */
    private fun tap(px: Float, py: Float) {
        taps += 1
        difficulty.boostTo(target(taps))
        SoundFx.play("rise", rate = 0.85f + taps * 0.12f)
        Haptics.click()
        game.flash(hsvInto(tmpCol, if (taps > 5) 205f else 22f, 0.85f, 1f), 0.12f)
        game.burst3d(tmp.set(px, py + 0.3f, 0.3f), hsvInto(tmpCol, 26f, 0.9f, 1f), n = 14, speed = 6f, size = 0.12f, life = 0.55f)
        game.burst3d(tmp.set(px, py, 0.6f), hsvInto(tmpCol, 40f, 0.9f, 1f), n = 10, speed = 3f, size = 0.09f, life = 0.7f, biasZ = 9f)
        game.session.setBoost(available(), taps, maxTaps)
    }
}

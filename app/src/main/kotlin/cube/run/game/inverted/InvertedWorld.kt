package cube.run.game.inverted

import com.badlogic.gdx.graphics.Color
import cube.run.core.Gdx3DGame
import cube.run.core.Haptics
import cube.run.core.SoundFx
import cube.run.core.gfx.TouchInput
import cube.run.game.track.Track
import cube.run.game.world.Fog
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The Inverted world. Through its portal every colour turns to its opposite over half a
 * second (a final blend pass, [cube.run.core.gfx.Inversion]); after a calm way in, the road
 * plays one trick, announced by a rising tone and a gate on the road
 * [InvertedSections.SIGN_SECONDS] before it lands:
 *
 *  - **Headstand** ([InvertedSections.FLIP]): the camera rolls over and the road runs along
 *    the top of the screen.
 *  - **Looking glass** ([InvertedSections.MIRROR]): the picture folds over into its mirror
 *    image, left for right.
 *
 * Controls follow the screen: the cube goes the way the finger goes, as it looks. Upside down
 * a swipe either way up or down is a jump (the road lays no bars there), so neither habit
 * (up is a jump) nor the picture (away from the road is down) is punished.
 *
 * Each trick is undone by its own gate, and the exit portal undoes whatever is left.
 */
class InvertedWorld(private val game: Gdx3DGame) {

    var inside = false
        private set
    /** 0 → 1: the colour flip. */
    var invert = 0f
        private set
    /** Upside down (the camera's roll eases after it, see [roll]). */
    var flipped = false
        private set
    /** Reflected (the picture's fold eases after it, see [mirrorX]). */
    var mirrored = false
        private set
    private var flipEase = 0f
    private var mirrorEase = 0f
    /** Coins taken upside down this run (Head Over Heels). */
    var coinsFlipped = 0

    /** The code of a gate coming up, 0 for none. */
    private var incoming = 0

    private val gateA = Color(1f, 0.55f, 0.05f, 1f)   // turns sky blue on the inverted screen
    private val gateB = Color(0.05f, 0.05f, 0.1f, 1f) // turns near white

    fun enter(instant: Boolean = false) {
        inside = true
        if (instant) invert = 1f
        flipped = false; mirrored = false
    }

    fun exit() {
        inside = false
        if (flipped || mirrored) SoundFx.play("whoosh", rate = 0.8f, vol = 0.5f)
        flipped = false; mirrored = false
    }

    /** A new run, or a resumed one (its road is new, so no trick is half-done). */
    fun reset() {
        inside = false; invert = 0f
        flipped = false; mirrored = false; flipEase = 0f; mirrorEase = 0f
        incoming = 0; coinsFlipped = 0
    }

    /** The cube crossed a twist gate. */
    fun twist(code: Int) {
        when (code) {
            InvertedSections.FLIP -> flipped = true
            InvertedSections.UNFLIP -> flipped = false
            InvertedSections.MIRROR -> mirrored = true
            InvertedSections.UNMIRROR -> mirrored = false
        }
        val opens = InvertedSections.opens(code)
        SoundFx.play("whoosh", rate = if (opens) 0.7f else 1.2f, vol = 0.7f)
        SoundFx.play("rise", rate = if (opens) 1.2f else 0.8f, vol = 0.4f)
        Haptics.success()
    }

    /** [speed]: how fast the road comes at the cube now, so the warning sounds a fixed time ahead. */
    fun tick(dt: Float, speed: Float, track: Track) {
        // Half a second: long enough to see it happen, short enough to be a snap.
        invert = if (inside) min(1f, invert + dt / FADE) else max(0f, invert - dt / FADE)
        flipEase = ease(flipEase, flipped, dt)
        // The fold runs at an even pace, so its edge-on moment is seen rather than flashed.
        mirrorEase = if (mirrored) min(1f, mirrorEase + dt / FOLD) else max(0f, mirrorEase - dt / FOLD)
        val reach = min(Fog.end - 4f, max(24f, speed * InvertedSections.SIGN_SECONDS))
        val was = incoming
        incoming = 0
        var nearest = 0f
        val rows = track.rows
        for (i in rows.indices) { // indexed: no iterator in the frame loop
            val r = rows[i]
            if (r.twist == 0 || r.z > 0f || r.z < -reach) continue
            if (incoming == 0 || r.z > -nearest) { incoming = r.twist; nearest = -r.z }
        }
        if (incoming != 0 && was == 0) SoundFx.play("rise", rate = 0.7f, vol = 0.35f) // a gate is coming: look
    }

    /** Eases toward [on] at the pace of the camera's roll (most of the way in about a second). */
    private fun ease(v: Float, on: Boolean, dt: Float): Float {
        val goal = if (on) 1f else 0f
        val next = v + (goal - v) * min(1f, dt * TURN_RATE)
        return if (abs(next - goal) < 0.002f) goal else next
    }

    /** The colour flip on screen. */
    val screenInvert: Float get() = invert * invert * (3f - 2f * invert)

    /** The camera's extra roll (degrees): over the top and back. */
    val roll: Float get() = 180f * flipEase * flipEase * (3f - 2f * flipEase)

    /** The picture's horizontal scale: 1, folding through 0 to −1 for the looking glass. */
    val mirrorX: Float get() = cos(PI.toFloat() * mirrorEase)

    /** The view is past halfway over: the controls follow the screen from here. */
    private val screenFlipped: Boolean get() = flipEase > 0.5f
    private val screenMirrored: Boolean get() = mirrorEase > 0.5f

    /** A swipe as the player saw it, in the road's directions. */
    fun steer(dir: Int): Int = turn(dir, screenFlipped, screenMirrored)

    /** Smooth steering: −1 when the finger's sideways motion runs the other way on the road. */
    val dragX: Float get() = if (screenFlipped != screenMirrored) -1f else 1f
    /** Smooth steering: upside down every vertical stroke is a jump. */
    val jumpsOnly: Boolean get() = screenFlipped

    companion object {
        /** How fast the view turns: about a second for most of a roll or a fold. */
        const val TURN_RATE = 3.2f
        private const val FADE = 0.5f
        /** Seconds the looking glass takes to fold over. */
        private const val FOLD = 1.1f

        /** [dir] on screen, in the road's directions, when the view is [upsideDown] and/or [mirrored]. */
        fun turn(dir: Int, upsideDown: Boolean, mirrored: Boolean): Int {
            val swapX = upsideDown != mirrored
            return when (dir) {
                TouchInput.LEFT -> if (swapX) TouchInput.RIGHT else TouchInput.LEFT
                TouchInput.RIGHT -> if (swapX) TouchInput.LEFT else TouchInput.RIGHT
                TouchInput.DOWN -> if (upsideDown) TouchInput.UP else TouchInput.DOWN
                else -> dir
            }
        }
    }

    /**
     * The gates: a ring of blocks rolling round the road for a headstand (and unrolling the
     * other way to end it), two chevrons sliding through each other for the mirror.
     */
    fun renderGates(track: Track, time: Float) {
        val rows = track.rows
        for (j in rows.indices) {
            val r = rows[j]
            if (r.twist == 0 || r.pop <= 0.001f) continue
            val fog = Fog.at(r.z); val p = r.pop
            when (r.twist) {
                InvertedSections.FLIP, InvertedSections.UNFLIP -> {
                    val dir = if (r.twist == InvertedSections.FLIP) 1f else -1f
                    for (i in 0 until 14) {
                        val a = dir * time * 2.6f + i * (6.2832f / 14)
                        val s = 0.42f
                        game.worldBoxSpin(cos(a) * 2.6f, 2.3f + sin(a) * 2.6f, r.z, s, s, s, time * 160f + i * 25f, if (i % 2 == 0) gateA else gateB, fog, p)
                    }
                }
                else -> {
                    val slide = sin(time * 2.4f) * 1.2f
                    chevron(-slide, r.z, -1f, gateA, fog, p)
                    chevron(slide, r.z, 1f, gateB, fog, p)
                    game.worldBox(-3.1f, 1.6f, r.z, 0.35f, 3.2f, 0.35f, gateA, fog, p)
                    game.worldBox(3.1f, 1.6f, r.z, 0.35f, 3.2f, 0.35f, gateA, fog, p)
                }
            }
        }
    }

    /** A chevron of blocks pointing [dir] (−1 left), floating over the road. */
    private fun chevron(x: Float, z: Float, dir: Float, col: Color, fog: Float, p: Float) {
        for (k in -3..3) {
            val dx = dir * (1.2f - abs(k) * 0.4f)
            game.worldBox(x + dx, 2.6f + k * 0.35f, z, 0.34f, 0.34f, 0.34f, col, fog, p)
        }
    }
}

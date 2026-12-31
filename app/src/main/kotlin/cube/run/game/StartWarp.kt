package cube.run.game

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.PerspectiveCamera
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector3
import cube.run.core.SoundFx
import cube.run.core.hsvInto
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The fast start's warp: every boost press (and the presses the start speed makes for you)
 * throws the run into hyperspace for a moment. Star streaks shoot out of the road's vanishing
 * point, each drawn three times (a magenta and a cyan fringe around a white core, the cheap
 * chromatic split), the screen's edges glow in the boost's colour like the walls of a tunnel,
 * a star blooms on the horizon and the field of view stretches the world ([fov]). The more
 * presses, the longer, brighter and bluer it gets: past five it turns from fire to ice.
 *
 * Screen space, a fixed pool of streaks, no allocation per frame: a few hundred flat quads in
 * the HUD pass.
 */
class StartWarp {
    private val angle = FloatArray(STREAKS)
    private val dist = FloatArray(STREAKS)    // 0 at the vanishing point, 1 at the screen's corner
    private val speed = FloatArray(STREAKS)
    private var seed = 0x2545F491
    /** 0..1: how many presses this run has had, out of the most there can be. */
    private var power = 0f
    private var presses = 0
    /** Seconds the warp still holds at [power] before it lets go. */
    private var hold = 0f
    /** Eased 0..1: the sustained warp. */
    private var level = 0f
    /** 1 → 0: the punch of the latest press. */
    private var kick = 0f
    /** 0 → 1: the shock ring of the latest press, racing out from the horizon. */
    private var ring = 1f
    private val horizon = Vector3()
    private val core = Color()
    private val fringeA = Color()
    private val fringeB = Color()
    private val clear = Color()
    private val edge = Color()

    /** Extra field of view (degrees): the world stretches while the warp is on. */
    val fov: Float get() = level * 13f + kick * kick * 9f
    val active: Boolean get() = level > 0.01f || kick > 0.01f

    init { for (i in 0 until STREAKS) respawn(i, rnd()) }

    fun reset() { power = 0f; presses = 0; hold = 0f; level = 0f; kick = 0f; ring = 1f }

    /** A press (or the start's pre-pressed ones): [count] of at most [max] presses so far. */
    fun boost(count: Int, most: Int, launch: Boolean = false) {
        presses = count
        power = (count.toFloat() / max(1, most)).coerceIn(0f, 1f)
        hold = 0.9f + 0.18f * count + if (launch) 0.6f else 0f
        kick = 1f; ring = 0f
        SoundFx.play("warp", rate = 0.8f + 0.06f * count, vol = 0.45f + 0.5f * power)
    }

    fun update(dt: Float) {
        hold = max(0f, hold - dt)
        val target = if (hold > 0f) 0.35f + 0.65f * power else 0f
        level += (target - level) * min(1f, dt * if (target > level) 7f else 1.4f)
        kick = max(0f, kick - dt * 1.4f)
        ring = min(1f, ring + dt * 2.2f)
        if (!active) return
        val rush = 0.25f + 2.6f * level + 2f * kick
        for (i in 0 until STREAKS) {
            // Hyperspace: everything accelerates away from the centre.
            dist[i] += (speed[i] * (0.15f + dist[i] * 2.2f)) * rush * dt
            if (dist[i] > 1.15f) respawn(i, 0.02f + 0.08f * rnd())
        }
    }

    fun render(shapes: ShapeRenderer, cam: PerspectiveCamera, w: Float, h: Float) {
        if (!active) return
        val k = min(1f, level + kick * 0.6f)
        // Fire for the first five presses, ice past them, matching the boost's flash.
        val hue = if (presses <= 5) 28f + 4f * presses else 190f + 4f * (presses - 5)
        cam.project(horizon.set(0f, 1.2f, -60f))
        val cx = horizon.x.coerceIn(w * 0.2f, w * 0.8f)
        val cy = horizon.y.coerceIn(h * 0.4f, h * 0.9f)
        val reach = kotlin.math.sqrt(w * w + h * h) * 0.75f

        // The tunnel's walls: the screen's edges glow in the boost's colour.
        hsvInto(edge, hue, 0.75f, 1f); edge.a = 0.45f * k
        clear.set(edge); clear.a = 0f
        val band = w * 0.2f
        shapes.rect(0f, 0f, band, h, edge, clear, clear, edge)
        shapes.rect(w - band, 0f, band, h, clear, edge, edge, clear)
        shapes.rect(0f, h - band * 0.8f, w, band * 0.8f, clear, clear, edge, edge)

        // The shock ring: one fat circle of light per press, thinning as it flies out.
        if (ring < 1f) {
            val radius = reach * ring * (2f - ring)
            hsvInto(core, hue, 0.3f, 1f); core.a = 0.7f * (1f - ring)
            val thick = h * 0.012f * (1f - ring)
            var a0 = 0f
            for (j in 1..RING_STEPS) {
                val a1 = j * 6.2832f / RING_STEPS
                shapes.rectLine(cx + cos(a0) * radius, cy + sin(a0) * radius, cx + cos(a1) * radius, cy + sin(a1) * radius, thick, core, core)
                a0 = a1
            }
        }

        val shown = (STREAKS * min(1f, 0.35f + k)).toInt()
        val width = w * (0.005f + 0.007f * k)
        for (i in 0 until shown) {
            val d = dist[i]
            val len = (0.08f + 0.85f * k) * d * d + 0.03f
            val r0 = d * reach; val r1 = (d + len) * reach
            val ca = cos(angle[i]); val sa = sin(angle[i])
            // Streaks heading down to the cube stay faint, so they never hide it.
            val fade = (if (sa < 0f) 1f - 0.75f * sa * sa else 1f) * min(1f, d * 4f) * k
            val x0 = cx + ca * r0; val y0 = cy + sa * r0
            val x1 = cx + ca * r1; val y1 = cy + sa * r1
            val split = width * (1.2f + 2.5f * d)
            hsvInto(fringeA, 315f, 0.9f, 1f); fringeA.a = 0.5f * fade
            hsvInto(fringeB, 185f, 0.9f, 1f); fringeB.a = 0.5f * fade
            clear.set(fringeA); clear.a = 0f
            shapes.rectLine(x0 - sa * split, y0 + ca * split, x1 - sa * split, y1 + ca * split, width, clear, fringeA)
            clear.set(fringeB); clear.a = 0f
            shapes.rectLine(x0 + sa * split, y0 - ca * split, x1 + sa * split, y1 - ca * split, width, clear, fringeB)
            hsvInto(core, hue, 0.2f, 1f); core.a = 0.95f * fade
            clear.set(Color.WHITE); clear.a = 0f
            shapes.rectLine(x0, y0, x1, y1, width * 1.3f, clear, core)
        }

        // A star blooms on the horizon with every press.
        val s = h * (0.02f + 0.06f * kick + 0.02f * level)
        core.set(Color.WHITE); core.a = 0.9f * k
        hsvInto(clear, hue, 0.6f, 1f); clear.a = 0f
        shapes.triangle(cx - s * 2.2f, cy, cx, cy + s * 0.35f, cx, cy - s * 0.35f, clear, core, core)
        shapes.triangle(cx + s * 2.2f, cy, cx, cy + s * 0.35f, cx, cy - s * 0.35f, clear, core, core)
        shapes.triangle(cx, cy + s * 1.4f, cx - s * 0.3f, cy, cx + s * 0.3f, cy, clear, core, core)
        shapes.triangle(cx, cy - s * 1.4f, cx - s * 0.3f, cy, cx + s * 0.3f, cy, clear, core, core)
    }

    private fun respawn(i: Int, at: Float) {
        angle[i] = rnd() * 6.2832f
        dist[i] = at
        speed[i] = 0.5f + rnd()
    }

    /** A tiny xorshift: random enough for streaks, and it never allocates. */
    private fun rnd(): Float {
        seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
        return (seed ushr 8) / 16777216f
    }

    private companion object {
        const val STREAKS = 110
        const val RING_STEPS = 40
    }
}

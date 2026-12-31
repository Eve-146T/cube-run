package cube.run.game

import kotlin.math.max

/**
 * A pad's arc always carries the cube over the wall behind it. The road lays
 * the wall where the arc is high at the run's cruising speed, but the speed it
 * meets the wall at can be lower (a Slow Motion bubble takes 30% off, mid-air
 * too): in Outer Space the hull then arrives deep in the fall. So while the
 * wall is ahead, the launch speed is topped up just enough that the cube's
 * bottom stays [CLEARANCE] above the wall's top for as long as the wall is in
 * reach, at the speed the road is moving now.
 */
object PadArc {
    /** How far a row reaches the cube along the road, either side (as the collision pass checks it). */
    const val REACH = 0.82f
    /** Air left between the cube and the wall's top. */
    const val CLEARANCE = 0.15f
    /** Closer than this (seconds) to an edge of the wall and there is nothing left to fix gracefully. */
    private const val TOO_LATE = 0.05f

    /**
     * The upward speed that clears a wall whose row is at [wallZ] (negative:
     * ahead) with its top at [top], for a cube whose bottom is at [bottom],
     * rising at [vy] under [gravity], with the road moving at [speed]. Integrated
     * the way the cube is (speed first, then height, every [dt]), so the frames
     * agree with the sum. Never less than [vy]: it only ever lifts.
     */
    fun lift(vy: Float, bottom: Float, gravity: Float, wallZ: Float, top: Float, speed: Float, dt: Float): Float {
        if (speed < 1f) return vy
        val need = top + CLEARANCE - bottom
        var v = vy
        v = max(v, over(need, gravity, (-REACH - wallZ) / speed, dt))
        v = max(v, over(need, gravity, (REACH - wallZ) / speed, dt))
        return v
    }

    /** Upward speed to rise [need] in [t] seconds under [gravity], stepped every [dt]. */
    private fun over(need: Float, gravity: Float, t: Float, dt: Float): Float {
        if (t < TOO_LATE) return 0f
        // n steps of v -= g dt; y += v dt rise v t - g dt² n(n+1)/2 = v t - g t (t + dt) / 2
        return (need + 0.5f * gravity * t * (t + dt)) / t
    }
}

package cube.run.game

import cube.run.data.Bonus
import cube.run.game.track.ObstacleFactory
import cube.run.game.track.Step
import cube.run.game.track.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * A pad always carries the cube over the wall the road lays behind it (#92):
 * in every world that lays them, at every speed the run reaches, with the
 * Slow Motion (Ice) bubble up before the pad or raised mid-air, and with the
 * Cloud's soft gravity. The arc is stepped frame by frame in the order
 * CubeRun runs it (the hold, the cube's step, the road's scroll, the
 * collision pass), with the gap the real road leaves between the two rows.
 */
class PadArcTest {
    private val dt = 1f / 60f

    /** The gap [Track] leaves between a pad and its wall in [world] when laid at [speed]. */
    private fun gap(world: Int, speed: Float): Float {
        Lanes.reset()
        val rng = Random(1)
        val track = Track(rng, ObstacleFactory(rng))
        track.forceBonus(world)
        track.speed = speed
        val space = world == Bonus.SPACE
        Track::class.java.getDeclaredField("prevKind").apply { isAccessible = true }.setInt(track, if (space) Step.rg(1) else Step.pd(1))
        val gapFor = Track::class.java.getDeclaredMethod("gapFor", Int::class.javaPrimitiveType).apply { isAccessible = true }
        return (gapFor.invoke(track, if (space) Step.HW else Step.TW) as Float).also { Lanes.reset() }
    }

    private class Flight(val clearance: Float, val peak: Float)

    /**
     * Run the cube at the pad and on over the wall [gap] behind it; the lowest
     * air between its bottom and the wall's top while the wall is in reach.
     * [slowAt] is when the Ice bubble goes up (seconds from the start, or never).
     */
    private fun fly(space: Boolean, floaty: Boolean, cruise: Float, gap: Float, slowAt: Float, hold: Boolean): Flight {
        val g = (if (floaty) 16f else 26f) * (if (space) Player.LOW_G else 1f)
        val launch = 12.5f * (if (space) Player.LOW_G_LAUNCH else 1f)
        val top = if (space) ObstacleFactory.HULL_H else ObstacleFactory.TALL_H
        var padZ = -6f; var wallZ = padZ - gap
        var bottom = 0f; var vy = 0f; var air = false; var used = false; var held = false
        var slow = if (slowAt < 0f) 1f else 0f; var t = 0f // up long before: the road is already at its slowest
        var worst = Float.MAX_VALUE; var peak = 0f
        while (wallZ < 2f && t < 6f) {
            t += dt
            slow += ((if (t >= slowAt) 1f else 0f) - slow) * min(1f, dt * 3f) // CubeRun's bubbleSlow
            val spd = cruise * (1f - 0.3f * slow)
            if (held && air && wallZ <= PadArc.REACH) vy = PadArc.lift(vy, bottom, g, wallZ, top, spd, dt)
            if (air) {
                vy -= g * dt; bottom += vy * dt
                if (bottom <= 0f && vy <= 0f) { bottom = 0f; vy = 0f; air = false }
            }
            padZ += spd * dt; wallZ += spd * dt
            if (!used && !air && abs(padZ) < 0.75f) { used = true; air = true; vy = launch; held = hold }
            peak = max(peak, bottom)
            if (abs(wallZ) < 0.82f) worst = min(worst, bottom - top)
        }
        return Flight(worst, peak)
    }

    private val worlds = listOf(Bonus.NONE, Bonus.WIDE, Bonus.HILLS, Bonus.KALEIDO, Bonus.SPACE, Bonus.INVERTED)
    private val speeds = listOf(10f, 12.4f, 15f, 18f, 21f, 24f, 27f, 30f)
    /** Ice never, up long before, just before the pad, at the launch, half-way up, and late in the fall. */
    private val slowings = listOf(Float.MAX_VALUE, -10f, 0f, 0.35f, 0.6f, 0.9f)

    @Test fun aPadAlwaysClearsItsWall() {
        val failures = ArrayList<String>()
        for (world in worlds) for (speed in speeds) for (slowAt in slowings) for (floaty in listOf(false, true)) {
            val space = world == Bonus.SPACE
            val flight = fly(space, floaty, speed, gap(world, speed), slowAt, hold = true)
            if (flight.clearance < 0.05f) failures.add("world $world speed $speed ice at $slowAt floaty $floaty: ${flight.clearance}")
        }
        assertTrue("A pad left the cube short of its wall:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun theLiftOnlyTopsUpWhatTheRoadSlowedDown() {
        for (world in worlds) for (speed in speeds) {
            val space = world == Bonus.SPACE
            val plain = fly(space, false, speed, gap(world, speed), Float.MAX_VALUE, hold = false)
            val held = fly(space, false, speed, gap(world, speed), Float.MAX_VALUE, hold = true)
            if (plain.clearance > PadArc.CLEARANCE) assertTrue("world $world speed $speed: an arc that clears is left alone", abs(plain.peak - held.peak) < 1e-4f)
            val slowed = fly(space, false, speed, gap(world, speed), -10f, hold = true)
            assertTrue("world $world speed $speed: the slowed arc stays a pad's arc (peak ${slowed.peak} against ${plain.peak})", slowed.peak < 2f * plain.peak)
        }
    }

    /** The report: Outer Space with the Ice bubble up, at any speed, used to crash into the hull. */
    @Test fun outerSpaceWithTheIceBubbleUsedToFallShort() {
        for (speed in speeds)
            fly(true, false, speed, gap(Bonus.SPACE, speed), -10f, hold = false).clearance.let { assertFalse("speed $speed: $it", it > 0f) }
    }
}

package cube.run.game

import cube.run.bot.value
import cube.run.data.Bonus
import cube.run.game.track.ObstacleFactory
import cube.run.game.track.Row
import cube.run.game.track.Step
import cube.run.game.track.Track
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/**
 * #92 in the real game: with the Ice bubble up (the road at 70%), a pad
 * carries the cube over its wall at the gap the road lays, in Outer Space
 * (a ring and a hull, low gravity) and on the ground, from a slow run to the
 * ceiling. A touch would pop the bubble, so the bubble still being up is the
 * proof the cube went over.
 */
class PadArcPlayTest {
    private fun call(game: CubeRun, name: String, vararg args: Any): Any? =
        game.javaClass.declaredMethods.single { it.name == name && it.parameterCount == args.size }
            .apply { isAccessible = true }.invoke(game, *args)

    private fun field(name: String) = CubeRun::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** The gap [Track] leaves between a pad and its wall in [world] at [speed]. */
    private fun gap(world: Int, speed: Float): Float {
        val rng = Random(1)
        val track = Track(rng, ObstacleFactory(rng))
        track.forceBonus(world)
        track.speed = speed
        val space = world == Bonus.SPACE
        Track::class.java.getDeclaredField("prevKind").apply { isAccessible = true }.setInt(track, if (space) Step.rg(1) else Step.pd(1))
        val gapFor = Track::class.java.getDeclaredMethod("gapFor", Int::class.javaPrimitiveType).apply { isAccessible = true }
        return (gapFor.invoke(track, if (space) Step.HW else Step.TW) as Float).also { Lanes.reset() }
    }

    @Test fun iceBubblePadsClearTheirWalls() = playingRun({
        it.putInt("owned_bubble_skins", 0x7ff).putInt("bubble_skin", 6).putInt("bubbles", 40)
    }) { run ->
        val failures = ArrayList<String>()
        try {
            for (world in listOf(Bonus.SPACE, Bonus.NONE)) for (diff in listOf(0.12f, 0.4f, 0.7f, 1f)) {
                run.restart()
                field("bonus").setInt(run.game, world)
                Difficulty::class.java.getDeclaredField("diff").apply { isAccessible = true }.setFloat(run.read("difficulty"), diff)
                val difficulty = run.read<Difficulty>("difficulty")
                difficulty.ceiling = diff // hold the speed where it is
                run.frames(20)
                assertTrue("bubble went up", call(run.game, "tryBubble") as Boolean)
                run.frames(120) // the road eases down to 70%
                val cruise = difficulty.speed()
                assertEquals("world $world: the Ice bubble slows the road", 0.7f, run.read<Float>("spd") / cruise, 0.03f)
                val fx = run.read<ObstacleFactory>("obstacles")
                val padZ = -9f
                val pad = Row(padZ, arrayListOf(if (world == Bonus.SPACE) fx.ring(1, 0f) else fx.pad(1, 0f)))
                val wall = Row(padZ - gap(world, cruise), arrayListOf()).apply {
                    if (world == Bonus.SPACE) fx.hull(0f, obs) else fx.tallWall(0f, obs)
                    needsLaunch = true; scored = true
                }
                pad.scored = true
                run.rows(listOf(pad, wall))
                var n = 0
                while (wall.z < 2f && n++ < 600) run.frames(1)
                val bubbleUp = run.read<Bubble>("bubble").active
                val dead = run.read<Boolean>("dead")
                if (!bubbleUp || dead) failures.add("world $world speed $cruise: bubble ${if (bubbleUp) "up" else "popped"}, ${if (dead) "dead" else "alive"}")
            }
        } finally { field("bonus").setInt(run.game, Bonus.NONE) }
        assertTrue("Pads left the cube short of the wall:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}

package cube.run.bot

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import cube.run.core.gfx.TouchInput
import cube.run.data.Bonus
import cube.run.data.Settings
import cube.run.game.Lanes
import cube.run.game.inverted.InvertedSections
import cube.run.game.inverted.InvertedWorld
import cube.run.game.track.*
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Inverted world's road: every section survivable at every speed the run reaches by a
 * player acting at most every 8 frames (planned in the road's own directions: the tricks only
 * turn the picture and the swipes with it), every trick closed inside its section, a visit
 * paced so each change sits long enough, and controls that follow the screen.
 */
@RunWith(AndroidJUnit4::class)
class InvertedSectionsTest {
    private var previousSection = -1

    @Before fun setup() { previousSection = Settings.testSection; Lanes.reset() }
    @After fun restore() { Settings.testSection = previousSection; Lanes.reset() }

    private val spawn = Track::class.java.getDeclaredMethod("spawnStep", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType).apply { isAccessible = true }
    private val gap = Track::class.java.getDeclaredMethod("gapFor", Int::class.javaPrimitiveType).apply { isAccessible = true }

    private fun track(seed: Int, speed: Float): Track {
        val rng = Random(seed)
        return Track(rng, ObstacleFactory(rng)).also { it.forceBonus(Bonus.INVERTED); it.speed = speed }
    }

    private fun generate(section: Sect, seed: Int, mirror: Boolean, entry: Int, speed: Float): Course {
        val saved = Settings.testSection
        Settings.testSection = 0 // the bare-section policy, without pickups
        try {
            Lanes.reset()
            val track = track(seed, speed)
            field(Track::class.java, "curSafe").setInt(track, entry)
            field(Track::class.java, "mirror").setBoolean(track, mirror && section.mirrorable)
            var z = -16f
            repeat(2) {
                for (code in section.steps) {
                    z -= gap.invoke(track, code) as Float
                    spawn.invoke(track, code, z, 200f)
                }
            }
            return Course(section.id, section.name, section.tier, seed, mirror, entry, BotFixtures.snapshot(track.rows), phase = seed * .37f)
        } finally { Settings.testSection = saved; Lanes.reset() }
    }

    private val speeds = listOf(12.4f, 18f, 24f, 30f)

    @Test fun everyInvertedSectionIsSurvivable() {
        val failures = ArrayList<String>()
        var trials = 0
        for (section in InvertedSections.all) for (speed in speeds) for (v in 0 until 2) {
            val course = generate(section, 91 + v + trials, v % 2 == 1, (trials + v) % 3, speed)
            val survival = course.copy(rows = course.rows.map { it.copy(goodies = emptyList()) })
            val timeline = Timeline(survival, speed)
            var plan = Planner(64, 8).solve(timeline)
            if (!plan.survived) plan = Planner(192, 8).solve(timeline)
            trials++
            if (!plan.survived) failures.add("${section.name} speed=$speed mirror=${course.mirror} entry=${course.entry} reached ${plan.reachedFrame}/${timeline.frames.size}")
        }
        Log.i("INVERTED", "survivability: ${trials - failures.size}/$trials")
        assertTrue("Unsurvivable Inverted sections:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** Every trick is undone inside its own section, with open rows on both sides of each gate; the calm sections hold none. */
    @Test fun everyTrickClosesInsideItsSection() {
        for (s in InvertedSections.all) {
            var flipped = false; var mirrored = false; var gates = 0
            for ((i, code) in s.steps.withIndex()) {
                when (code) {
                    InvertedSections.FLIP -> { assertFalse(s.name, flipped || mirrored); flipped = true }
                    InvertedSections.UNFLIP -> { assertTrue(s.name, flipped); flipped = false }
                    InvertedSections.MIRROR -> { assertFalse(s.name, flipped || mirrored); mirrored = true }
                    InvertedSections.UNMIRROR -> { assertTrue(s.name, mirrored); mirrored = false }
                }
                if (InvertedSections.isTwist(code)) {
                    gates++
                    assertEquals("${s.name}: an open row before the gate", Step.EM, s.steps.getOrNull(i - 1))
                    assertEquals("${s.name}: an open row after the gate", Step.EM, s.steps.getOrNull(i + 1))
                }
                // upside down a swipe either way is a jump: nothing to roll under
                if (flipped) assertFalse("${s.name}: no bars in a headstand", Step.isDuck(code))
            }
            assertFalse("${s.name} leaves a trick on", flipped || mirrored)
            assertEquals(s.name, if (s === InvertedSections.headstand || s === InvertedSections.lookingGlass) 2 else 0, gates)
        }
    }

    /**
     * A whole visit as the director lays it, at every speed: a calm way in before the first sign
     * goes up, one trick that holds long enough to get used to, no row needing a swipe while the
     * view turns, and calm road after it before the exit portal.
     */
    @Test fun aVisitLetsEveryChangeSit() {
        val saved = Settings.testSection
        Settings.testSection = -1
        try {
            for (speed in speeds) for (visit in 0 until 2) {
                Lanes.reset()
                val track = track(7 + visit, speed)
                field(Track::class.java, "headstandNext").setBoolean(track, visit == 0)
                field(Track::class.java, "prevKind").setInt(track, Step.PORTAL)
                @Suppress("UNCHECKED_CAST") val pending = value<ArrayDeque<Int>>(track, "pendingSteps")
                val load = Track::class.java.getDeclaredMethod("loadNextSection").apply { isAccessible = true }
                var z = 0f // the entry portal
                var exitZ = Float.NaN
                while (exitZ.isNaN() && track.rows.size < 200) {
                    if (pending.isEmpty()) load.invoke(track)
                    val code = pending.removeFirst()
                    z -= gap.invoke(track, code) as Float
                    spawn.invoke(track, code, z, 200f)
                    if (track.rows.last().portalExit) exitZ = z
                }
                assertFalse("speed $speed: the visit ends", exitZ.isNaN())
                fun t(row: Row) = -row.z / speed
                val gates = track.rows.filter { it.twist != 0 }
                assertEquals("speed $speed: one trick per visit", 2, gates.size)
                val (open, close) = gates
                val signUp = t(open) - InvertedSections.SIGN_SECONDS
                val held = t(close) - t(open)
                val after = -exitZ / speed - t(close)
                Log.i("INVERTED", "speed $speed visit $visit: sign up at %.1f s, gate at %.1f s, held %.1f s, calm %.1f s to the exit, visit %.1f s"
                    .format(signUp, t(open), held, after, -exitZ / speed))
                assertTrue("speed $speed: calm way in ($signUp s before the sign)", signUp >= 5f)
                assertTrue("speed $speed: the trick holds ($held s)", held >= 8f)
                assertTrue("speed $speed: calm after the trick ($after s)", after >= 5f)
                for (g in gates) for (r in track.rows) {
                    if (r === g || r.obs.isEmpty()) continue
                    val dt = t(r) - t(g)
                    assertTrue("speed $speed: an obstacle ${"%.2f".format(dt)} s from a gate", dt !in -1.1f..1.7f)
                }
                assertTrue("speed $speed: the trick is closed at the exit", t(close) < -exitZ / speed)
            }
        } finally { Settings.testSection = saved; Lanes.reset() }
    }

    /** Controls follow the screen: upside down left and right swap and either vertical swipe jumps; in the mirror left and right swap. */
    @Test fun controlsFollowTheScreen() {
        val l = TouchInput.LEFT; val r = TouchInput.RIGHT; val u = TouchInput.UP; val d = TouchInput.DOWN
        fun t(dir: Int, flip: Boolean, mirror: Boolean) = InvertedWorld.turn(dir, flip, mirror)
        for (dir in listOf(l, r, u, d)) assertEquals(dir, t(dir, false, false))
        assertEquals(r, t(l, true, false)); assertEquals(l, t(r, true, false))
        assertEquals(u, t(u, true, false)); assertEquals(u, t(d, true, false))
        assertEquals(r, t(l, false, true)); assertEquals(l, t(r, false, true))
        assertEquals(u, t(u, false, true)); assertEquals(d, t(d, false, true))
    }

    /** Ids are save keys: Inverted keeps 7 although main has no 5 or 6, and opens at 850. */
    @Test fun worldIdAndUnlock() {
        assertEquals(Bonus.INVERTED, Bonus.get(Bonus.INVERTED).id)
        assertTrue(Bonus.exists(Bonus.INVERTED)); assertFalse(Bonus.exists(6))
        assertFalse(Bonus.unlocked(849).any { it.id == Bonus.INVERTED })
        assertTrue(Bonus.unlocked(850).any { it.id == Bonus.INVERTED })
        assertEquals(Bonus.INVERTED, Bonus.nextLocked(600)?.id)
    }
}

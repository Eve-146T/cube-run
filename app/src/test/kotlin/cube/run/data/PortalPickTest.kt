package cube.run.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Portals lean away from the worlds just visited (#77). */
class PortalPickTest {
    private val worlds = Bonus.all.map { it.id }

    /** [picks] portals in a row from [pool], each remembered as the game does. */
    private fun walk(pool: List<Int>, picks: Int, seed: Int, start: List<Int> = emptyList()): List<Int> {
        val rnd = Random(seed)
        var recent = start
        return List(picks) { PortalPick.choose(pool, recent, rnd).also { recent = PortalPick.remember(recent, it) } }
    }

    @Test fun neverTheSameWorldThreeTimesRunning() {
        for (size in 2..worlds.size) {
            val seen = walk(worlds.take(size), 20_000, size)
            for (i in 2 until seen.size) assertTrue("pool of $size: ${seen[i]} three times at $i", !(seen[i] == seen[i - 1] && seen[i] == seen[i - 2]))
        }
    }

    @Test fun everyWorldStillComesUpAboutAsOften() {
        val seen = walk(worlds, 60_000, 7)
        val share = 1.0 / worlds.size
        for (w in worlds) {
            val got = seen.count { it == w }.toDouble() / seen.size
            assertEquals("world $w", share, got, share * 0.15)
        }
    }

    @Test fun theWorldJustVisitedIsTheLeastLikely() {
        val seen = walk(worlds, 60_000, 11)
        val repeats = (1 until seen.size).count { seen[it] == seen[it - 1] }.toDouble() / (seen.size - 1)
        assertTrue("repeats $repeats against ${1.0 / worlds.size} for a plain random pick", repeats < 0.5 / worlds.size)
        // And the world gone longest comes next most often.
        val rnd = Random(3)
        val recent = worlds // oldest first: worlds[0] the longest ago, worlds.last() the latest
        val counts = IntArray(worlds.size)
        repeat(30_000) { counts[worlds.indexOf(PortalPick.choose(worlds, recent, rnd))]++ }
        for (i in 1 until counts.size) assertTrue("older visits pull harder: ${counts.toList()}", counts[i - 1] > counts[i])
    }

    @Test fun aWorldNotYetVisitedPullsHardest() {
        val visited = worlds.dropLast(1)
        val fresh = worlds.last()
        val rnd = Random(5)
        val n = 30_000
        val got = (0 until n).count { PortalPick.choose(worlds, visited, rnd) == fresh }.toDouble() / n
        assertTrue("a new world comes up $got, a plain pick ${1.0 / worlds.size}", got > 2.0 / worlds.size)
        // A two-world pool (an early player): after one visit the other world is almost sure.
        assertEquals(PortalPick.weight(Bonus.HILLS, listOf(Bonus.WIDE)), 10)
        assertEquals(PortalPick.weight(Bonus.WIDE, listOf(Bonus.WIDE)), 1)
    }

    @Test fun aSingleWorldIsAlwaysThatWorld() {
        assertEquals(List(50) { Bonus.SPACE }, walk(listOf(Bonus.SPACE), 50, 1))
    }

    @Test fun theHistoryIsShortAndSurvivesASave() {
        var recent = emptyList<Int>()
        repeat(20) { recent = PortalPick.remember(recent, worlds[it % worlds.size]) }
        assertEquals(PortalPick.REMEMBER, recent.size)
        assertEquals(recent, PortalPick.decode(PortalPick.encode(recent)))
        assertEquals("unknown worlds and junk are dropped", listOf(Bonus.WIDE, Bonus.INVERTED), PortalPick.decode("0,99,x,7"))
        assertEquals(emptyList<Int>(), PortalPick.decode(null))
    }
}

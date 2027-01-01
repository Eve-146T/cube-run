package cube.run.ui

import org.junit.Assert.*
import org.junit.Test

/** The results' stars rate a run against the player's own best, with a floor for new players. */
class RunStarsTest {
    @Test fun aNewRecordIsAlwaysFiveStars() {
        assertEquals(5, RunOverFlow.stars(12, 0, isNewBest = true))
        assertEquals(5, RunOverFlow.stars(4000, 3999, isNewBest = true))
    }

    @Test fun newPlayersAreRatedAgainstTheFloor() {
        val floor = RunOverFlow.STAR_FLOOR
        assertEquals(1, RunOverFlow.stars(10, 0, false))
        assertEquals(2, RunOverFlow.stars(floor * 15 / 100, 0, false))
        assertEquals(3, RunOverFlow.stars(floor * 40 / 100, 80, false))
        assertEquals(4, RunOverFlow.stars(floor * 65 / 100, floor, false))
        assertEquals(5, RunOverFlow.stars(floor * 90 / 100, floor, false))
    }

    @Test fun fiveStarsNearTheBestAndFewerFurtherFromIt() {
        val best = 2000
        assertEquals(5, RunOverFlow.stars(best, best, false)) // a tie is no record, still the top
        assertEquals(5, RunOverFlow.stars(1800, best, false))
        assertEquals(4, RunOverFlow.stars(1799, best, false))
        assertEquals(4, RunOverFlow.stars(1300, best, false))
        assertEquals(3, RunOverFlow.stars(800, best, false))
        assertEquals(2, RunOverFlow.stars(300, best, false))
        assertEquals(1, RunOverFlow.stars(299, best, false))
        assertEquals("The same score means less once the best has grown", 1, RunOverFlow.stars(270, best, false))
        assertEquals(5, RunOverFlow.stars(270, 0, false))
    }

    @Test fun everyRatingHasItsOwnVividHueAndNoneIsBrown() {
        val hues = (1..5).map { RunOverFlow.rayHue(it, false) } + RunOverFlow.rayHue(1, true)
        assertEquals(hues.size, hues.toSet().size)
        // Orange hues (about 15 to 45) turn brown once the sunburst is washed over the sky; gold is the record's.
        for (hue in hues.dropLast(1)) assertFalse("$hue", hue in 15f..45f)
    }
}

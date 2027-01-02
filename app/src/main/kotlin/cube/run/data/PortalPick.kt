package cube.run.data

import kotlin.random.Random

/**
 * Which bonus world a portal opens to (#77). A plain random pick served the
 * same world three times running far too often, so the pick leans on the
 * player's last visits, kept across runs ([Progress.portalHistory]): a world
 * not among them pulls hardest, the longer ago a world was visited the more
 * likely it is next, the world just visited is the least likely, and never
 * three times in a row.
 */
object PortalPick {
    /** Visits remembered: more than there are worlds, so each one's turn is remembered. */
    const val REMEMBER = 8
    /** The pull of a world missing from the remembered visits (a newly unlocked one, or one long unseen). */
    private const val UNSEEN = REMEMBER + 2

    /**
     * How strongly [world] pulls, given the [recent] visits (oldest first):
     * the visits since it was last there, [UNSEEN] if it is not remembered, 0
     * if the last two visits were both to it.
     */
    fun weight(world: Int, recent: List<Int>): Int {
        val at = recent.lastIndexOf(world)
        if (at < 0) return UNSEEN
        val n = recent.size
        if (n >= 2 && recent[n - 1] == world && recent[n - 2] == world) return 0
        return n - at
    }

    /** The world from [pool] a portal opens to. A pool of one is always that one. */
    fun choose(pool: List<Int>, recent: List<Int>, rnd: Random): Int {
        var total = 0
        for (w in pool) total += weight(w, recent)
        if (total <= 0) return pool[rnd.nextInt(pool.size)]
        var r = rnd.nextInt(total)
        for (w in pool) { r -= weight(w, recent); if (r < 0) return w }
        return pool.last()
    }

    /** [recent] with a visit to [world] added, the oldest forgotten past [REMEMBER]. */
    fun remember(recent: List<Int>, world: Int): List<Int> = (recent + world).takeLast(REMEMBER)

    /** The saved form: ids joined by commas. Unknown ids (a world since removed) are dropped. */
    fun encode(recent: List<Int>): String = recent.joinToString(",")
    fun decode(saved: String?): List<Int> =
        saved.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.filter { Bonus.exists(it) }.takeLast(REMEMBER)
}

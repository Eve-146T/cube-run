package cube.run.data

/**
 * What a wardrobe item asks for besides coins. An item with a requirement can only be bought
 * once it is met; owning it never depends on one, so items bought before keep being yours,
 * and a mystery box may still hand one out early. The table is the whole list: add a line to
 * gate another cube, bubble or trail.
 */
sealed class Requirement {
    abstract val met: Boolean

    /** A best run of at least [score] points. */
    class BestScore(val score: Int) : Requirement() {
        override val met: Boolean get() = Progress.achievementScore >= score
    }

    /** The achievement [id] earned (its first tier, for a medal family). */
    class Earned(val id: String) : Requirement() {
        val definition: Achievements.Definition? get() = Achievements.tracked.firstOrNull { it.id == id }
        override val met: Boolean get() = definition?.let { Achievements.snapshot(it).earnedTiers > 0 } ?: true
    }
}

object Requirements {
    private val table: Map<Long, Requirement> = mapOf(
        key(Wardrobe.CUBE, Skins.GAMBLER_ID) to Requirement.Earned("greed"),   // gamblers are greedy
        key(Wardrobe.CUBE, Skins.SUNSET_ID) to Requirement.Earned("icarus"),   // flew too close to the sun
        key(Wardrobe.CUBE, Skins.MINT_ID) to Requirement.BestScore(2_000),
        key(Wardrobe.BUBBLE, BubbleSkins.NEON_ID) to Requirement.BestScore(3_000),
        key(Wardrobe.TRAIL, Trails.PIXIE_ID) to Requirement.BestScore(1_500),
    )

    private fun key(cat: Int, id: Int): Long = cat.toLong() shl 32 or id.toLong()

    /** What item [id] of [cat] asks for, met or not. */
    fun of(cat: Int, id: Int): Requirement? = table[key(cat, id)]

    /** The requirement still standing between the player and buying the item, if any. */
    fun blocking(cat: Int, id: Int): Requirement? =
        of(cat, id)?.takeIf { !Progress.owns(cat, id) && !it.met }
}

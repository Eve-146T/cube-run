package cube.run.data

import cube.run.data.Skins.Ability
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Cube upgrades, bought in the wardrobe on the ability's own card. A [Ladder] makes one
 * ability of one cube grow a step per level; an [Extra] is a further ability for that cube,
 * for sale once enough levels of its ladder are bought. Levels and extras are saved per cube
 * (see [Progress.abilityLevel]). Players who owned a cube before its ladder existed start at
 * [Ladder.grandfathered], the level worth exactly what the ability gave them then.
 */
object CubeUpgrades {
    /**
     * [ability] on cube [skin] is worth [base] plus [step] per level, up to [max] levels.
     * [key] is the save key: stable, never shown. Prices follow the shop's upgrade curve.
     */
    class Ladder(
        val skin: Int,
        val ability: Ability,
        val key: String,
        val base: Float,
        val step: Float,
        val max: Int,
        val grandfathered: Int,
        private val basePrice: Int,
    ) {
        fun value(level: Int): Float = base + step * level.coerceIn(0, max)
        /** The price of going from [level] to the next one, rounded to 50 coins. */
        fun price(level: Int): Int = (basePrice * (level.coerceIn(0, max - 1) + 1.0).pow(1.5) / 50).roundToInt() * 50
        /** The value as a whole percentage, for the ability's text. */
        fun percent(level: Int): Int = (value(level) * 100f).roundToInt()
    }

    /** A further [ability] for cube [skin], on sale for [price] once [after] levels of [ladder] are bought. */
    class Extra(val skin: Int, val ability: Ability, val key: String, val ladder: Ladder, val after: Int, val price: Int)

    /** Toxic Fortune: coins worth 30% more, up to 70% (60% before levels: level 6). */
    val TOXIC = Ladder(Skins.TOXIC_ID, Ability.TOXIC_FORTUNE, "toxic_fortune", .30f, .05f, max = 8, grandfathered = 6, basePrice = 500)
    /** Midas Little Toe: coins worth 20% more, up to 50% (40% before levels: level 4). */
    val MIDAS = Ladder(Skins.GOLD_ID, Ability.GOLD_COINS, "midas", .20f, .05f, max = 6, grandfathered = 4, basePrice = 500)
    /** Power stretch: power-ups last 50% longer, up to 120% (100% before levels: level 5). */
    val STRETCH = Ladder(Skins.PLASMA_ID, Ability.POWER_STRETCH, "power_stretch", .50f, .10f, max = 7, grandfathered = 5, basePrice = 450)
    /** Bubble saver: a 35% chance, up to 60% (55% before levels: level 4). */
    val SAVER = Ladder(Skins.BUBBLEGUM_ID, Ability.BUBBLE_SAVER, "bubble_saver", .35f, .05f, max = 5, grandfathered = 4, basePrice = 300)
    val ladders = listOf(TOXIC, MIDAS, STRETCH, SAVER)

    /** Antidote: after three Toxic Fortune upgrades, the first green coin of a run is harmless. */
    val ANTIDOTE = Extra(Skins.TOXIC_ID, Ability.ANTIDOTE, "antidote", TOXIC, after = 3, price = 4_000)
    val extras = listOf(ANTIDOTE)

    fun ladder(skin: Int, ability: Ability): Ladder? = ladders.firstOrNull { it.skin == skin && it.ability == ability }
    fun extras(skin: Int): List<Extra> = extras.filter { it.skin == skin }
    fun extra(skin: Int, ability: Ability): Extra? = extras.firstOrNull { it.skin == skin && it.ability == ability }

    /** What [ability] is worth on cube [skin] right now, or [fallback] when it has no ladder. */
    fun value(skin: Int, ability: Ability, fallback: Float): Float =
        ladder(skin, ability)?.let { it.value(Progress.abilityLevel(it)) } ?: fallback

    /** Whether cube [skin] carries the extra [ability] (bought). */
    fun has(skin: Int, ability: Ability): Boolean = extra(skin, ability)?.let { Progress.ownsExtra(it) } ?: false
}

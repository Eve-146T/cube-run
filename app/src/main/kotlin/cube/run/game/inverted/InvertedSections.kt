package cube.run.game.inverted

import cube.run.game.track.Sect
import cube.run.game.track.Step
import kotlin.math.max

/**
 * The Inverted world's road. A visit is paced so that every change sits long enough to
 * get used to: a calm way in to take in the colours ([intro]), then one trick (a headstand or
 * a looking glass, taking turns), then calm rows until the exit portal ([calm]).
 *
 * A trick is written in as gates ([FLIP] … [UNFLIP], [MIRROR] … [UNMIRROR]): the view turns
 * as the cube crosses one. Each opens and closes inside its section, open rows surround every
 * gate (the view turns there; nothing needs a swipe), and the rows in between are gentle
 * ones: the trick is the challenge. Spacing inside the world is measured in seconds of road
 * at the current speed ([gap]), so the pace holds at every speed.
 */
object InvertedSections {
    /** Twist gates (open rows; crossing one turns the view). */
    const val FLIP = 230
    const val UNFLIP = 231
    const val MIRROR = 232
    const val UNMIRROR = 233
    fun isTwist(code: Int) = code in FLIP..UNMIRROR
    fun opens(code: Int) = code == FLIP || code == MIRROR

    /** Seconds of road between a gate's warning tone and the cube reaching it. */
    const val SIGN_SECONDS = 3f
    /** Least seconds between rows: the calm stretches, a trick's rows, before a gate, after one (the view turning), open rows. */
    const val ROW_SECONDS = 0.42f
    const val TRICK_ROW_SECONDS = 0.6f
    const val BEFORE_GATE_SECONDS = 1.2f
    const val AFTER_GATE_SECONDS = 1.8f
    const val OPEN_SECONDS = 0.8f

    private val dg = Step::dg; private val ft = Step::ft; private val sld = Step::sld
    private val hw = Step::hw
    private const val JP = Step.JP; private const val DK = Step.DK; private const val EM = Step.EM
    private const val CF = Step.CF

    /** The way in: open road and lone pillars, about seven seconds to take in the colours before any gate is in sight. */
    val intro = Sect(-40, 0, 1f, "NEGATIVE", intArrayOf(EM, ft(0), EM, ft(2), EM, dg(1), EM, ft(0), EM, ft(2), EM, ft(1)), mirrorable = false)

    /** Upside down for about ten seconds: lone pillars, gentle lane changes, a coin field and one wall late on. */
    val headstand = Sect(400, 0, 1f, "HEADSTAND",
        intArrayOf(EM, FLIP, EM, EM, ft(1), CF, ft(0), dg(1), EM, ft(2), JP, EM, ft(1), dg(1), EM, UNFLIP, EM, EM))

    /** Reflected for about ten seconds: the same gentle rows. */
    val lookingGlass = Sect(401, 0, 1f, "LOOKING GLASS",
        intArrayOf(EM, MIRROR, EM, EM, ft(0), CF, ft(2), dg(1), EM, ft(0), dg(2), EM, ft(1), dg(1), EM, UNMIRROR, EM, EM))

    /** After the trick, until the exit: ordinary shapes at an easy pace, no more changes. */
    val calm = listOf(
        Sect(402, 0, 1f, "WRONG WAY ROUND", intArrayOf(sld(1), EM, sld(2), sld(0), JP)),
        Sect(403, 0, 1f, "AFTERIMAGE", intArrayOf(ft(1), dg(0), EM, dg(2), JP)),
        Sect(404, 1, 0.8f, "PHOTO NEGATIVE", intArrayOf(dg(0), ft(2), hw(1), dg(2), DK)),
    )

    val all: List<Sect> get() = listOf(intro, headstand, lookingGlass) + calm

    fun byId(id: Int): Sect? = all.firstOrNull { it.id == id }

    fun calmOpen(tier: Int, last: Int): List<Sect> = calm.filter { it.tier <= max(1, tier) && it.id != last }

    /**
     * Road before the row [code] (after [prev]): the ordinary [base] gap, stretched to a number of
     * seconds at [speed]. [inTrick] while a trick holds.
     */
    fun gap(code: Int, prev: Int, speed: Float, base: Float, inTrick: Boolean): Float {
        val seconds = when {
            isTwist(prev) -> AFTER_GATE_SECONDS
            isTwist(code) -> BEFORE_GATE_SECONDS
            code == EM || code == Step.PORTAL -> OPEN_SECONDS
            inTrick -> TRICK_ROW_SECONDS
            else -> ROW_SECONDS
        }
        return max(base, speed * seconds)
    }
}

package cube.run.game.stage

import com.badlogic.gdx.graphics.Color
import cube.run.core.Stage
import cube.run.core.hsvInto
import cube.run.data.BubbleSkins
import cube.run.data.Progress
import cube.run.data.Skins
import cube.run.data.Trails
import cube.run.data.Wardrobe
import kotlin.math.exp
import kotlin.math.min

/**
 * The wardrobe's sky follows the item you are looking at: a deep version of its colour,
 * eased round the colour wheel on every swap so the backdrop breathes from one item into
 * the next instead of snapping. It stays dark enough for the white stage text, and
 * colourless items (Ghost, Cloud, Zen, Sparks) get a calm slate instead of a grey.
 */
internal class WardrobeSky {
    private var hue = 0f
    private var sat = 0f
    private var targetHue = 0f
    private var targetSat = 0f

    /** Jump straight to the item on show: the game fades in from the run's sky anyway. */
    fun snap(time: Float, baseHue: Float) {
        target(time, baseHue)
        hue = targetHue; sat = targetSat
    }

    /** Ease towards the item on show and paint the stage's [top], [bottom] and sparkle [spark]. */
    fun update(dt: Float, time: Float, baseHue: Float, top: Color, bottom: Color, spark: Color) {
        target(time, baseHue)
        val k = 1f - exp(-dt * 3.2f)
        hue = wrap(hue + delta(targetHue, hue) * k)
        sat += (targetSat - sat) * k
        // Yellows go muddy when darkened: lean them towards amber, which stays rich.
        val h = hue - 14f * bump(hue, 55f, 40f)
        hsvInto(top, h - 14f, sat * 0.92f, 0.44f)
        hsvInto(bottom, h + 16f, min(1f, sat + 0.12f), 0.11f)
        hsvInto(spark, h + 180f, 0.5f, 1f)
    }

    private fun target(time: Float, baseHue: Float) {
        val cube = Skins.get(if (Stage.previewSkin >= 0) Stage.previewSkin else Progress.skin)
        var h: Float
        var s: Float
        when (Stage.previewCat) {
            Wardrobe.BUBBLE -> {
                val b = BubbleSkins.get(if (Stage.previewBubble >= 0) Stage.previewBubble else Progress.bubbleSkin)
                h = when (b.style) {
                    BubbleSkins.RAINBOW -> time * 30f
                    BubbleSkins.VOID -> 268f
                    else -> mid(b.hue, b.hue2)
                }
                s = if (b.style == BubbleSkins.RAINBOW) 0.85f else b.sat
            }
            Wardrobe.TRAIL -> {
                val t = Trails.get(if (Stage.previewTrail >= 0) Stage.previewTrail else Progress.trail)
                when (t.mode) {
                    Trails.BODY -> { h = cubeHue(cube, time, baseHue); s = cube.sat }
                    Trails.RAINBOW, Trails.CONFETTI -> { h = time * 30f; s = 0.85f }
                    Trails.DUO -> { h = mid(t.hue, t.hue2); s = t.sat }
                    else -> { h = t.hue; s = t.sat }
                }
            }
            else -> { h = cubeHue(cube, time, baseHue); s = cube.sat }
        }
        if (s < 0.12f) { h = 232f; s = 0.3f } // no colour of its own: a calm slate, not a grey
        targetHue = wrap(h)
        targetSat = 0.42f + 0.38f * min(1f, s / 0.8f)
    }

    private fun cubeHue(skin: Skins.Skin, time: Float, baseHue: Float): Float = when (skin.mode) {
        Skins.COMP -> baseHue + 180f
        Skins.RAINBOW -> time * 30f
        Skins.WAVE, Skins.STROBE -> mid(skin.hue, skin.hue2)
        else -> skin.hue
    }

    private fun mid(a: Float, b: Float) = a + delta(b, a) / 2f
    private fun delta(to: Float, from: Float) = ((to - from) % 360f + 540f) % 360f - 180f
    private fun wrap(h: Float) = (h % 360f + 360f) % 360f
    /** 1 at [centre], fading to 0 [width] degrees either side. */
    private fun bump(h: Float, centre: Float, width: Float) = maxOf(0f, 1f - kotlin.math.abs(delta(h, centre)) / width)
}

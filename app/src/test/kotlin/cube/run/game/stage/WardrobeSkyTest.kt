package cube.run.game.stage

import com.badlogic.gdx.graphics.Color
import cube.run.core.Stage
import cube.run.data.BubbleSkins
import cube.run.data.Skins
import cube.run.data.Wardrobe
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WardrobeSkyTest {
    private val sky = WardrobeSky()
    private val top = Color(); private val bottom = Color(); private val spark = Color()

    @After fun clear() { Stage.previewCat = Wardrobe.CUBE; Stage.previewSkin = -1; Stage.previewBubble = -1; Stage.previewTrail = -1 }

    private fun show(cat: Int, id: Int) {
        Stage.previewCat = cat
        Stage.previewSkin = if (cat == Wardrobe.CUBE) id else 0
        Stage.previewBubble = if (cat == Wardrobe.BUBBLE) id else 0
        Stage.previewTrail = if (cat == Wardrobe.TRAIL) id else 0
    }

    private fun hue(c: Color): Float {
        val hsv = FloatArray(3); c.toHsv(hsv); return hsv[0]
    }

    private fun near(expected: Float, actual: Float, tolerance: Float = 4f) =
        assertTrue("hue $actual, expected about $expected", abs(((actual - expected) % 360f + 540f) % 360f - 180f) <= tolerance)

    @Test fun theSkyTakesTheItemsColour() {
        show(Wardrobe.CUBE, 3) // Ice
        sky.snap(0f, 320f); sky.update(0f, 0f, 320f, top, bottom, spark)
        near(Skins.get(3).hue - 14f, hue(top))
        show(Wardrobe.BUBBLE, BubbleSkins.VOID_ID)
        sky.snap(0f, 320f); sky.update(0f, 0f, 320f, top, bottom, spark)
        near(268f - 14f, hue(top))
    }

    @Test fun colourlessItemsGetACalmSlate() {
        show(Wardrobe.CUBE, 13) // Ghost: almost no saturation
        sky.snap(0f, 320f); sky.update(0f, 0f, 320f, top, bottom, spark)
        near(232f - 14f, hue(top))
        val hsv = FloatArray(3); top.toHsv(hsv)
        assertTrue("a slate, not a grey: saturation ${hsv[1]}", hsv[1] > 0.2f)
    }

    @Test fun aSwapEasesRoundTheWheelInsteadOfSnapping() {
        show(Wardrobe.CUBE, 2) // Lava, hue 16
        sky.snap(0f, 320f); sky.update(0f, 0f, 320f, top, bottom, spark)
        val from = hue(top)
        show(Wardrobe.CUBE, 3) // Ice, hue 196: half way round
        sky.update(1f / 60f, 0f, 320f, top, bottom, spark)
        val step = hue(top)
        assertTrue("one frame moves a little: $from -> $step", abs(((step - from) % 360f + 540f) % 360f - 180f) in 0.5f..20f)
        repeat(240) { sky.update(1f / 60f, 0f, 320f, top, bottom, spark) }
        near(196f - 14f, hue(top))
    }

    @Test fun theSkyStaysDarkEnoughForWhiteText() {
        for (id in Skins.all.indices) {
            show(Wardrobe.CUBE, id)
            sky.snap(0f, 320f); sky.update(0f, 0f, 320f, top, bottom, spark)
            assertTrue("${Skins.get(id).name}: top too bright", maxOf(top.r, top.g, top.b) <= 0.45f)
            assertEquals(0.11f, maxOf(bottom.r, bottom.g, bottom.b), 0.01f)
        }
    }
}

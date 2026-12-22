package cube.run.desktop.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The candy picture language of the Android shop tiles (app `ui.CandyArt` /
 * `ShopIcon`), ported onto the ShapeRenderer: flat saturated shapes on a
 * darker lip, white glosses, round-cap strokes drawn as dot chains. The
 * compositions and their coordinates are the Android ones, on the original
 * 48-unit y-down grid — flipped here onto the screen's y-up.
 */
object DCandy {

    private var s: ShapeRenderer? = null
    private var cx = 0f
    private var cy = 0f
    private var sc = 1f

    /** Begin a picture centred on (centerX, centerY), [size] wide. */
    fun begin(shapes: ShapeRenderer, centerX: Float, centerY: Float, size: Float) {
        s = shapes
        cx = centerX
        cy = centerY
        sc = size / 48f
    }

    // ------------------------------------------------------- grid mapping

    private fun X(v: Float) = cx + (v - 24f) * sc
    private fun Y(v: Float) = cy + (24f - v) * sc
    private fun R(v: Float) = v * sc

    private fun fill(c: Color) { s!!.color = c }
    private fun circle(x: Float, y: Float, r: Float, c: Color) { fill(c); s!!.circle(X(x), Y(y), R(r), 18) }
    private fun disc(x: Float, y: Float, r: Float, c: Color) { circle(x, y + 2.5f, r, DTheme.darken(c, 0.3f)); circle(x, y, r, c) }

    /** A round-cap stroke along canvas-grid points, as a chain of discs. */
    private fun dots(c: Color, width: Float, vararg p: Float) {
        fill(c)
        val r = R(width) / 2f
        for (i in 0 until p.size / 2 - 1) {
            val x1 = p[2 * i]; val y1 = p[2 * i + 1]
            val x2 = p[2 * i + 2]; val y2 = p[2 * i + 3]
            val steps = maxOf(1, (hypot(x2 - x1, y2 - y1) * sc / (r * 0.35f)).toInt())
            for (k in 0..steps) {
                val u = k.toFloat() / steps
                s!!.circle(X(x1 + (x2 - x1) * u), Y(y1 + (y2 - y1) * u), r, 10)
            }
        }
    }

    /** A canvas arc stroke (degrees, y-down clockwise) as a dot chain. */
    private fun arcDots(c: Color, x: Float, y: Float, r: Float, startDeg: Float, sweepDeg: Float, width: Float) {
        val pts = ArrayList<Float>()
        val steps = maxOf(2, (abs(sweepDeg) / 6f).toInt())
        for (k in 0..steps) {
            val a = Math.toRadians((startDeg + sweepDeg * k / steps).toDouble())
            pts.add(x + r * cos(a).toFloat())
            pts.add(y + r * sin(a).toFloat())
        }
        dots(c, width, *pts.toFloatArray())
    }

    /** A convex polygon (canvas grid); split concave shapes before calling. */
    private fun poly(c: Color, vararg p: Float) {
        fill(c)
        val n = p.size / 2
        for (i in 1 until n - 1) {
            s!!.triangle(X(p[0]), Y(p[1]), X(p[2 * i]), Y(p[2 * i + 1]), X(p[2 * i + 2]), Y(p[2 * i + 3]))
        }
    }

    /** A four-point twinkle. */
    fun sparkle(x: Float, y: Float, r: Float, c: Color = DTheme.WHITE) {
        poly(c,
            x, y - r, x + r * .28f, y - r * .28f, x + r, y, x + r * .28f, y + r * .28f,
            x, y + r, x - r * .28f, y + r * .28f, x - r, y, x - r * .28f, y - r * .28f)
    }

    // ------------------------------------------------------- primitives

    /** The glossy candy bubble: cyan rim on a lip, pale face, white glint. */
    fun bubble(x: Float, y: Float, r: Float) {
        circle(x, y + r * .12f, r, DTheme.darken(DTheme.CYAN, 0.3f))
        circle(x, y, r, DTheme.CYAN)
        circle(x, y, r * 0.78f, DTheme.lighten(DTheme.CYAN, 0.62f))
        arcDots(DTheme.WHITE, x, y, r * .55f, 195f, 70f, r * 0.16f)
        circle(x + r * .38f, y + r * .38f, r * 0.1f, DTheme.WHITE)
    }

    /** The chunky candy heart: two round lobes on a rounded point. */
    fun heart(x: Float, y: Float, r: Float, c: Color) {
        val side = 2f * r / 1.7071f
        val bottom = y + .914f * r
        val q = side / 1.4142f
        poly(c, x, bottom, x - q, bottom - q, x, bottom - 2f * q, x + q, bottom - q)
        circle(x - q / 2f, bottom - 1.5f * q, side / 2f, c)
        circle(x + q / 2f, bottom - 1.5f * q, side / 2f, c)
    }

    /** The gloss on a heart: a curved stroke on the left lobe. */
    fun shine(x: Float, y: Float, r: Float, c: Color) {
        val side = 2f * r / 1.7071f; val q = side / 1.4142f
        val ccx = x - q / 2f; val ccy = y + .914f * r - 1.5f * q
        arcDots(c, ccx, ccy, side / 2f * .62f, 190f, 75f, maxOf(2.6f, r * 0.16f))
    }

    /** A bevelled gold coin on a lip, with a raised paler centre and a gloss. */
    fun coin(x: Float, y: Float, r: Float) {
        circle(x, y + r * .14f, r, DTheme.darken(DTheme.GOLD, 0.5f))
        circle(x, y, r, DTheme.darken(DTheme.GOLD, 0.3f))
        circle(x, y, r * 0.8f, DTheme.GOLD)
        circle(x, y + r * .06f, r * 0.5f, DTheme.darken(DTheme.GOLD, 0.16f))
        circle(x, y - r * .02f, r * 0.46f, DTheme.lighten(DTheme.GOLD, 0.32f))
        arcDots(DTheme.withAlpha(DTheme.WHITE, 210f / 255f), x, y, r * .64f, 200f, 55f, r * 0.14f)
    }

    /** The portal: a fat mint ring around a dark hole, swirling. */
    fun portal() {
        circle(24f, 26.5f, 20f, DTheme.darken(DTheme.MINT, 0.35f))
        circle(24f, 24f, 20f, DTheme.MINT)
        circle(24f, 24f, 13.5f, Color(0xFF2A1F5C.toInt()))
        arcDots(DTheme.lighten(DTheme.GRAPE, 0.35f), 24f, 24f, 9.5f, 200f, 210f, 3.2f)
        arcDots(DTheme.lighten(DTheme.GRAPE, 0.35f), 24f, 24f, 4.5f, 20f, 210f, 3.2f)
        arcDots(DTheme.withAlpha(DTheme.WHITE, 210f / 255f), 24f, 24f, 16f, 200f, 55f, 2.8f)
        sparkle(42f, 7f, 5f)
        sparkle(6f, 41f, 3.6f)
    }

    /** A chunky horseshoe magnet: a berry bow with white tips and a gloss. */
    fun magnet() {
        // the U, as a round-cap stroke
        val u = ArrayList<Float>()
        fun arcPts(cx0: Float, cy0: Float, r0: Float, a0: Float, sweep: Float) {
            val steps = 16
            for (k in 0..steps) {
                val a = Math.toRadians((a0 + sweep * k / steps).toDouble())
                u.add(cx0 + r0 * cos(a).toFloat()); u.add(cy0 + r0 * sin(a).toFloat())
            }
        }
        u.clear()
        u.add(12f); u.add(8f)
        u.add(12f); u.add(24f)
        arcPts(24f, 24f, 12f, 180f, 180f)
        u.add(36f); u.add(8f)
        dots(DTheme.BERRY, 11f, *u.toFloatArray())
        // white tips
        fill(DTheme.WHITE)
        s!!.circle(X(12f), Y(7f), R(5.5f), 14)
        s!!.circle(X(36f), Y(7f), R(5.5f), 14)
        // the gloss
        arcDots(DTheme.withAlpha(DTheme.WHITE, 200f / 255f), 24f, 25f, 10f, 150f, 40f, 2.6f)
    }

    /** An upright candy rocket: white body, berry nose and fins, porthole, flame. */
    fun rocket() {
        // fins
        poly(DTheme.BERRY, 17f, 22f, 9f, 33f, 9f, 38f, 17f, 34f)
        poly(DTheme.BERRY, 31f, 22f, 39f, 33f, 39f, 38f, 31f, 34f)
        // flame (lipped)
        poly(DTheme.ORANGE, 18f, 34f, 30f, 34f, 24f, 47f)
        poly(DTheme.YELLOW, 20.5f, 34f, 27.5f, 34f, 24f, 42f)
        // body: rounded column with a pointed nose, as a poly + circle
        poly(DTheme.WHITE, 17f, 34f, 17f, 18f, 17f, 12f, 24f, 3f, 31f, 12f, 31f, 18f, 31f, 34f)
        circle(24f, 10f, 7.5f, DTheme.WHITE)
        // nose cap
        poly(DTheme.BERRY, 24f, 3f, 31f, 11f, 17f, 11f)
        // porthole
        circle(24f, 20f, 5.5f, DTheme.darken(DTheme.SKY, 0.35f))
        circle(24f, 20f, 3.8f, DTheme.lighten(DTheme.SKY, 0.45f))
        arcDots(DTheme.withAlpha(DTheme.WHITE, 230f / 255f), 24f, 20f, 4.7f, 190f, 80f, 2.4f)
    }

    /** A four-leaf clover: four round leaves, a stem and a gloss. */
    fun clover() {
        dots(DTheme.darken(DTheme.LIME, 0.3f), 5f, 24f, 26f, 31f, 44f)
        val leaves = listOf(15f to 15f, 33f to 15f, 15f to 31f, 33f to 31f)
        for ((x, y) in leaves) circle(x, y + 2.5f, 9.5f, DTheme.darken(DTheme.LIME, 0.3f))
        circle(24f, 23f + 2.5f, 8f, DTheme.darken(DTheme.LIME, 0.3f))
        for ((x, y) in leaves) circle(x, y, 9.5f, DTheme.LIME)
        circle(24f, 23f, 8f, DTheme.LIME)
        circle(24f, 23f, 3.5f, DTheme.darken(DTheme.LIME, 0.12f))
        arcDots(DTheme.withAlpha(DTheme.WHITE, 210f / 255f), 15f, 15f, 5.5f, 195f, 70f, 2.6f)
        sparkle(42f, 41f, 4.5f)
    }

    /** One up-pointing chevron band of the faster-start pair. */
    fun chevronUp(y: Float, c: Color) {
        // two convex quads: the peak wedge split at the inner peak
        poly(DTheme.darken(c, 0.3f), 8f, y + 2.5f, 24f, y - 14f + 2.5f, 24f, y - 5f + 2.5f, 8f, y + 9f + 2.5f)
        poly(DTheme.darken(c, 0.3f), 24f, y - 14f + 2.5f, 40f, y + 2.5f, 40f, y + 9f + 2.5f, 24f, y - 5f + 2.5f)
        poly(c, 8f, y, 24f, y - 14f, 24f, y - 5f, 8f, y + 9f)
        poly(c, 24f, y - 14f, 40f, y, 40f, y + 9f, 24f, y - 5f)
    }

    /** The streaks of a bubble in a hurry. */
    fun streaks(y: Float, from: Float) {
        dots(DTheme.withAlpha(DTheme.INK, 60f / 255f), 5f, from, y + 2.5f, 15f, y + 2.5f)
        dots(DTheme.WHITE, 5f, from, y, 15f, y)
    }

    /** A raised white wing: a rounded root and three feathers, lipped. */
    fun wing(x: Float, y: Float, side: Float) {
        for ((k, len) in listOf(19f, 16f, 12f).withIndex()) {
            val h = 4.2f
            val a = Math.toRadians((-62.0 + k * 24.0).toDouble())
            val ex = x + side * len * cos(a).toFloat()
            val ey = y + len * sin(a).toFloat()
            dots(DTheme.darken(DTheme.WHITE, 0.3f), h * 2f, x, y + 2.5f, ex, ey + 2.5f)
            dots(DTheme.WHITE, h * 2f, x, y, ex, ey)
        }
    }

    /** The game's chunky toy cube: soft top, mid and shaded faces, gloss. */
    fun toyCube(x: Float, y: Float, size: Float, c: Color) {
        val h = size / 2f
        val r = size / 4f
        // silhouette (hexagon), lip then face
        val pts = floatArrayOf(x + h, y, x + size, y + r, x + size, y + size - r, x + h, y + size, x, y + size - r, x, y + r)
        poly(DTheme.darken(c, 0.45f), *pts.mapIndexed { i, v -> if (i % 2 == 0) v else v + size * 0.09f }.toFloatArray())
        poly(c, *pts)
        // faces: left (mid), right (shaded), top (light)
        poly(c, x, y + r, x + h, y + 2 * r, x + h, y + size, x, y + size - r)
        poly(DTheme.darken(c, 0.2f), x + h, y + 2 * r, x + size, y + r, x + size, y + size - r, x + h, y + size)
        poly(DTheme.lighten(c, 0.38f), x, y + r, x + h, y, x + size, y + r, x + h, y + 2 * r)
        // bevel + gloss
        dots(DTheme.withAlpha(DTheme.WHITE, 120f / 255f), size * 0.05f, x, y + r, x + h, y + 2 * r, x + size, y + r)
        dots(DTheme.withAlpha(DTheme.WHITE, 200f / 255f), size * 0.07f,
            x + 0.18f * h + 0.62f * h, y + r + 0.18f * r - 0.62f * r,
            x + 0.18f * h + 0.86f * h, y + r + 0.18f * r - 0.86f * r,
            x + 0.42f * h + 0.86f * h, y + r + 0.42f * r - 0.86f * r)
    }

    // ------------------------------------------------- the shop pictures

    /** BUBBLE SHIELD stock: a big bubble in front of a smaller one. */
    fun bubblesStock() {
        bubble(33f, 16f, 12f)
        bubble(18f, 29f, 16f)
        sparkle(8f, 9f, 4.5f)
    }

    /** SECOND WIND: a heart flying back in on raised white wings. */
    fun secondWind() {
        wing(16f, 21f, -1f)
        wing(32f, 21f, 1f)
        heart(24f, 30.5f, 15f, DTheme.darken(DTheme.WHITE, 0.3f))
        heart(24f, 28f, 15f, DTheme.WHITE)
        heart(24f, 28f, 10f, DTheme.PINK)
        shine(24f, 28f, 10f, DTheme.withAlpha(DTheme.WHITE, 220f / 255f))
    }

    /** BUBBLE time: the cube safe inside its bubble, filling it. */
    fun bubbleTime() {
        circle(24f, 26.5f, 21.5f, DTheme.darken(DTheme.CYAN, 0.3f))
        circle(24f, 24f, 21.5f, DTheme.CYAN)
        circle(24f, 24f, 17.5f, DTheme.lighten(DTheme.CYAN, 0.72f))
        toyCube(12f, 12.5f, 24f, DTheme.ORANGE)
        arcDots(DTheme.WHITE, 24f, 24f, 14f, 195f, 60f, 3.4f)
        circle(35f, 34f, 2f, DTheme.WHITE)
    }

    /** FAST BUBBLES: a bubble in a hurry, streaks behind it. */
    fun fastBubbles() {
        streaks(15f, 5f)
        streaks(24f, 1f)
        streaks(33f, 6f)
        bubble(30f, 24f, 15f)
    }

    /** RICH COINS: a big coin and a little one. */
    fun coinValue() {
        coin(35f, 14f, 9.5f)
        coin(21f, 28f, 17f)
        sparkle(42f, 38f, 4.5f)
    }

    /** FASTER START: two chevrons pointing up the road. */
    fun fasterStart() {
        chevronUp(34f, DTheme.WHITE)
        chevronUp(19f, DTheme.YELLOW)
    }
}

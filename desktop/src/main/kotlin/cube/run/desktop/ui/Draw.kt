package cube.run.desktop.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The candy drawing kit: rounded slabs with a darker lip and a soft gloss
 * (the Android `CandyPainter` recipe) plus the handful of icons the menus
 * need, drawn as geometry in the theme's palette.
 */
object Draw {

    /** Filled rounded rectangle (corner radius [r], screen-space y-up). */
    fun roundRect(s: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float) {
        val rr = r.coerceIn(0f, w / 2f).coerceAtMost(h / 2f)
        s.rect(x + rr, y, w - 2 * rr, h)
        s.rect(x, y + rr, w, h - 2 * rr)
        val seg = 6
        s.arc(x + rr, y + rr, rr, 180f, 90f, seg)
        s.arc(x + w - rr, y + rr, rr, 270f, 90f, seg)
        s.arc(x + w - rr, y + h - rr, rr, 0f, 90f, seg)
        s.arc(x + rr, y + h - rr, rr, 90f, 90f, seg)
    }

    /**
     * Outlined rounded rectangle. In Filled mode an `arc()` is a solid pie
     * wedge, not a stroke — so the corners are drawn as short chord segments
     * and the edges as thin `rectLine`s.
     */
    fun roundRectOutline(s: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, r: Float, width: Float = 1.2f) {
        val rr = r.coerceIn(0f, w / 2f).coerceAtMost(h / 2f)
        s.rectLine(x + rr, y, x + w - rr, y, width)
        s.rectLine(x + w, y + rr, x + w, y + h - rr, width)
        s.rectLine(x + w - rr, y + h, x + rr, y + h, width)
        s.rectLine(x, y + h - rr, x, y + rr, width)
        fun corner(cx: Float, cy: Float, from: Float) {
            val steps = 4
            for (i in 0 until steps) {
                val a0 = Math.toRadians((from + 90f * i / steps).toDouble())
                val a1 = Math.toRadians((from + 90f * (i + 1) / steps).toDouble())
                s.rectLine(cx + rr * cos(a0).toFloat(), cy + rr * sin(a0).toFloat(),
                    cx + rr * cos(a1).toFloat(), cy + rr * sin(a1).toFloat(), width)
            }
        }
        corner(x + rr, y + rr, 180f)
        corner(x + w - rr, y + rr, 270f)
        corner(x + w - rr, y + h - rr, 0f)
        corner(x + rr, y + h - rr, 90f)
    }

    /**
     * The candy slab: darker lip underneath, face pushed down onto the lip
     * while pressed, a soft gloss band across the top and a light ring.
     * [press] 0..1, [radius] corner radius, all in already-scaled px.
     */
    fun candySlab(
        s: ShapeRenderer, x: Float, y: Float, w: Float, h: Float, color: Color,
        radius: Float, press: Float, ring: Boolean = true,
    ) {
        val lip = DTheme.dp(4f)
        val faceH = h - lip
        val off = -lip * press
        // lip
        s.color = DTheme.darken(color, 0.32f)
        roundRect(s, x, y, w, faceH + lip, radius)
        // face
        s.color = color
        roundRect(s, x, y + off, w, faceH, radius)
        // gloss across the top ~42% of the face
        s.color = DTheme.withAlpha(DTheme.lighten(color, 0.6f), 0.43f)
        roundRect(s, x + radius * 0.25f, y + off + faceH * 0.58f, w - radius * 0.5f, faceH * 0.42f, radius * 0.8f)
        if (ring) {
            s.color = DTheme.withAlpha(DTheme.WHITE, 0.31f)
            roundRectOutline(s, x + 0.75f, y + off + 0.75f, w - 1.5f, faceH - 1.5f, radius)
        }
    }

    // ------------------------------------------------------------- icons

    /** Two candy pause bars, ink on the given colour. */
    fun pause(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color) {
        s.color = c
        val bar = size * 0.16f
        val gap = size * 0.18f
        val h = size * 0.5f
        roundRect(s, cx - gap - bar / 2f, cy - h / 2f, bar, h, bar / 2f)
        roundRect(s, cx + gap - bar / 2f, cy - h / 2f, bar, h, bar / 2f)
    }

    /** A left chevron (back). */
    fun back(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color) {
        s.color = c
        val w = size * 0.14f
        val h = size * 0.4f
        s.triangle(cx - size * 0.12f, cy, cx + w, cy - h, cx + w, cy + h)
        s.triangle(cx - size * 0.12f, cy, cx + w * 2.4f, cy - h - w * 1.6f, cx - size * 0.12f, cy - h - w * 1.4f)
        s.triangle(cx - size * 0.12f, cy, cx - size * 0.12f, cy + h + w * 1.4f, cx + w * 2.4f, cy + h + w * 1.6f)
    }

    /** A gear (settings), solid with a punched hole in the surface colour. */
    fun gear(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color, hole: Color) {
        s.color = c
        s.circle(cx, cy, r * 0.72f, 16)
        for (i in 0 until 8) {
            val a = PI * 2f * i / 8f
            val tx = cx + (cos(a) * r * 0.78f).toFloat()
            val ty = cy + (sin(a) * r * 0.78f).toFloat()
            s.circle(tx, ty, r * 0.24f, 8)
        }
        s.color = hole
        s.circle(cx, cy, r * 0.34f, 12)
    }

    /** A trophy cup with base, gold. */
    fun trophy(s: ShapeRenderer, cx: Float, cy: Float, w: Float, c: Color, stroke: Color) {
        s.color = c
        val bodyH = w * 0.55f
        // cup body (trapezoid) + stem + base
        s.triangle(cx - w * 0.34f, cy + bodyH * 0.5f, cx + w * 0.34f, cy + bodyH * 0.5f, cx + w * 0.16f, cy - bodyH * 0.1f)
        s.triangle(cx - w * 0.34f, cy + bodyH * 0.5f, cx + w * 0.16f, cy - bodyH * 0.1f, cx - w * 0.16f, cy - bodyH * 0.1f)
        s.rect(cx - w * 0.07f, cy - bodyH * 0.18f, w * 0.14f, bodyH * 0.2f)
        roundRect(s, cx - w * 0.26f, cy - bodyH * 0.42f, w * 0.52f, w * 0.1f, w * 0.05f)
        // handles
        val hr = w * 0.16f
        s.arc(cx - w * 0.34f, cy + bodyH * 0.18f, hr, 60f, 180f, 8)
        s.arc(cx + w * 0.34f, cy + bodyH * 0.18f, hr, 240f, 180f, 8)
        s.color = stroke
    }

    /** A gold coin with a ring. */
    fun coin(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color = DTheme.COIN) {
        s.color = c
        s.circle(cx, cy, r, 14)
        s.color = DTheme.darken(c, 0.28f)
        s.color = DTheme.lighten(c, 0.45f)
        s.arc(cx, cy, r * 0.62f, 60f, 120f, 8)
    }

    /** A bubble: cyan circle with a highlight crescent. */
    fun bubble(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color = DTheme.BUBBLE) {
        s.color = DTheme.lighten(c, 0.35f)
        s.circle(cx, cy, r, 14)
        s.color = DTheme.withAlpha(DTheme.WHITE, 0.85f)
        s.arc(cx - r * 0.25f, cy + r * 0.25f, r * 0.42f, 20f, 140f, 8)
    }

    /** A mystery box: grape slab with a lighter ribbon. */
    fun box(s: ShapeRenderer, x: Float, y: Float, size: Float, c: Color = DTheme.BOX) {
        s.color = c
        roundRect(s, x, y, size, size, size * 0.24f)
        s.color = DTheme.lighten(c, 0.45f)
        s.rect(x + size * 0.42f, y, size * 0.16f, size)
        s.color = DTheme.darken(c, 0.25f)
        s.rect(x, y + size * 0.55f, size, size * 0.16f)
    }

    /** A five-point star (filled fan), optionally dimmed. */
    fun star(s: ShapeRenderer, cx: Float, cy: Float, r: Float, lit: Boolean, c: Color = DTheme.YELLOW) {
        s.color = if (lit) c else DTheme.withAlpha(DTheme.WHITE, 0.16f)
        val pts = FloatArray(20)
        for (i in 0 until 10) {
            val a = (PI * i / 5f + PI / 2f).toFloat() // a point straight up, not down
            val rad = if (i % 2 == 0) r else r * 0.44f
            pts[i * 2] = cx + cos(a) * rad
            pts[i * 2 + 1] = cy + sin(a) * rad
        }
        // fan from the CENTRE — the star's kernel: fanning from a tip filled
        // the concave notches and rendered blobby, warped stars
        for (i in 0 until 10) {
            val j = (i + 1) % 10
            s.triangle(cx, cy, pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1])
        }
    }

    /** A speaker, with waves when sound is on and a strike-through when off. */
    fun speaker(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color, on: Boolean) {
        s.color = c
        val w = size * 0.5f
        s.triangle(cx - w * 0.6f, cy - size * 0.18f, cx - w * 0.1f, cy - size * 0.18f, cx - w * 0.1f, cy + size * 0.18f)
        s.triangle(cx - w * 0.6f, cy - size * 0.18f, cx - w * 0.1f, cy + size * 0.18f, cx - w * 0.6f, cy + size * 0.18f)
        roundRect(s, cx - w * 0.85f, cy - size * 0.12f, w * 0.28f, size * 0.24f, size * 0.04f)
        if (on) {
            s.color = c
            s.arc(cx + w * 0.05f, cy, size * 0.32f, -55f, 110f, 8)
            s.arc(cx + w * 0.05f, cy, size * 0.55f, -55f, 110f, 8)
        } else {
            s.color = DTheme.withAlpha(DTheme.BERRY, 0.9f)
            val d = size * 0.34f
            s.rectLine(cx - d, cy + d, cx + d, cy - d, size * 0.09f)
            s.rectLine(cx - d, cy - d, cx + d, cy + d, size * 0.09f)
        }
    }

    /** Two stacked chevrons (the multi-swipe control). */
    fun multiSwipe(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color) {
        s.color = c
        for (i in 0 until 2) {
            val yy = cy + size * (0.16f - i * 0.3f)
            s.triangle(cx, yy + size * 0.18f, cx - size * 0.24f, yy - size * 0.1f, cx + size * 0.24f, yy - size * 0.1f)
        }
    }

    /** A side chevron (the wardrobe browse arrows). [dir] -1 left, +1 right. */
    fun chevron(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color, dir: Int) {
        s.color = c
        val w = size * 0.16f
        val h = size * 0.34f
        val x = cx + dir * size * 0.1f
        s.triangle(x - dir * w, cy - h, x - dir * w, cy + h, x + dir * w * 1.4f, cy)
        s.triangle(x - dir * w * 0.4f, cy - h, x - dir * w * 0.4f, cy + h, x + dir * w, cy)
    }

    /** A heart (the second-wind stock). */
    fun heart(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color) {
        s.color = c
        s.circle(cx - r * 0.45f, cy + r * 0.2f, r * 0.55f, 10)
        s.circle(cx + r * 0.45f, cy + r * 0.2f, r * 0.55f, 10)
        s.triangle(cx - r, cy + r * 0.28f, cx + r, cy + r * 0.28f, cx, cy - r * 0.95f)
    }

    /** A magnet (the coin magnet power-up). */
    fun magnet(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color, tip: Color) {
        val w = size * 0.16f
        val r = size * 0.3f
        s.color = c
        s.rect(cx - r - w, cy - size * 0.2f, w * 2, size * 0.5f)
        s.rect(cx + r - w, cy - size * 0.2f, w * 2, size * 0.5f)
        s.arc(cx, cy - size * 0.2f, r + w, 180f, 180f, 10)
        s.color = tip
        s.rect(cx - r - w, cy + size * 0.3f - size * 0.1f, w * 2, size * 0.1f)
        s.rect(cx + r - w, cy + size * 0.3f - size * 0.1f, w * 2, size * 0.1f)
    }

    /** A rising jet (the jetpack power-up). */
    fun jet(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color, flame: Color) {
        s.color = c
        s.triangle(cx - size * 0.3f, cy - size * 0.25f, cx + size * 0.3f, cy - size * 0.25f, cx, cy + size * 0.5f)
        s.rect(cx - size * 0.08f, cy - size * 0.45f, size * 0.16f, size * 0.28f)
        s.color = flame
        s.triangle(cx - size * 0.1f, cy - size * 0.45f, cx + size * 0.1f, cy - size * 0.45f, cx, cy - size * 0.72f)
    }

    /** A portal ring (the portals perk). */
    fun portal(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color, hole: Color) {
        s.color = c
        s.circle(cx, cy, r, 16)
        s.color = hole
        s.circle(cx, cy, r * 0.58f, 14)
    }

    /** A gift with a bow (the lucky-box perk). */
    fun gift(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color, ribbon: Color) {
        s.color = c
        roundRect(s, cx - size * 0.4f, cy - size * 0.4f, size * 0.8f, size * 0.66f, size * 0.12f)
        s.color = ribbon
        s.rect(cx - size * 0.06f, cy - size * 0.4f, size * 0.12f, size * 0.66f)
        s.circle(cx - size * 0.12f, cy + size * 0.34f, size * 0.12f, 8)
        s.circle(cx + size * 0.12f, cy + size * 0.34f, size * 0.12f, 8)
    }

    /** Rising steps (the faster-start perk: taps before the run). */
    fun stairs(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color) {
        s.color = c
        for (i in 0 until 3) {
            val w = size * 0.22f
            roundRect(s, cx - size * 0.38f + i * (w + size * 0.05f), cy - size * 0.42f + i * size * 0.28f, w, size * 0.2f + i * size * 0.28f, w * 0.4f)
        }
    }

    /** Three coins (the coin-value perk). */
    fun coins3(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color) {
        for (i in 0 until 3) coin(s, cx + (i - 1) * r * 1.5f, cy + (if (i == 1) r * 0.4f else 0f), r * (if (i == 1) 0.85f else 0.7f), c)
    }

    /** A coin with a plus (the score multiplier power-up). */
    fun multCoin(s: ShapeRenderer, cx: Float, cy: Float, r: Float, c: Color, plus: Color) {
        coin(s, cx - r * 0.5f, cy, r * 0.8f, c)
        s.color = plus
        val t = r * 0.16f
        s.rect(cx + r * 0.5f - t, cy - r * 0.5f, t * 2, r)
        s.rect(cx + r * 0.5f - r * 0.5f, cy - t, r, t * 2)
    }

    /** A mouse glyph with a drag tail — the desktop gesture setting. */
    fun mouseDrag(s: ShapeRenderer, cx: Float, cy: Float, size: Float, c: Color) {
        s.color = c
        roundRect(s, cx - size * 0.14f, cy - size * 0.28f, size * 0.28f, size * 0.44f, size * 0.14f)
        s.rect(cx - size * 0.03f, cy + size * 0.02f, size * 0.06f, size * 0.14f)
        s.rectLine(cx + size * 0.18f, cy + size * 0.02f, cx + size * 0.34f, cy - size * 0.14f, size * 0.05f)
    }

    /**
     * The light pages' backdrop, the Android `BokehDrawable` ported: a smooth
     * pastel gradient (cotton candy down to baby blue) with the five big soft
     * candy blobs at the original spot coordinates, each a radial fade at the
     * original 70/255 alpha — concentric discs approximate the radial
     * gradient (largest first, uniform 1/rings alpha each: the accumulated
     * coverage falls off linearly toward the rim).
     */
    fun pageBackdrop(s: ShapeRenderer, w: Float, h: Float) {
        val bands = 64
        val bandH = h / bands
        for (i in 0 until bands) {
            val f = i / (bands - 1).toFloat()
            s.color = DTheme.mix(DTheme.PAGE_TOP, DTheme.PAGE_BOTTOM, f)
            s.rect(0f, h - (i + 1) * bandH, w, bandH + 1f)
        }
        val blobs = arrayOf(DTheme.PINK, DTheme.SKY, DTheme.MINT, DTheme.YELLOW, DTheme.GRAPE)
        val spots = floatArrayOf(
            0.10f, 0.12f, 0.24f, 0.92f, 0.32f, 0.20f, 0.18f, 0.70f, 0.22f,
            0.86f, 0.55f, 0.26f, 0.50f, 0.98f, 0.28f,
        )
        val rings = 10
        val a = 70f / 255f / rings
        for (b in blobs.indices) {
            val cx = w * spots[3 * b]
            val cy = h - h * spots[3 * b + 1]
            val r = w * spots[3 * b + 2]
            for (k in rings downTo 1) {
                s.color = DTheme.withAlpha(blobs[b], a)
                s.circle(cx, cy, r * k / rings, 24)
            }
        }
    }
}

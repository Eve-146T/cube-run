package cube.run.desktop.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Vector2

/**
 * The immediate-mode candy widget kit: buttons, chips, toggles and the
 * volume steps, each drawn into the passed renderers and registered as a
 * hit region. Mouse hover drives focus; arrow keys move it (the desktop
 * sibling of the Android hardware focus), Enter/Space and click activate.
 * Coordinates are screen-space, y-up, already scaled by [DTheme].
 */
class DUi(private val batch: SpriteBatch, private val shapes: ShapeRenderer) {

    class Hit(val x: Float, val y: Float, val w: Float, val h: Float, val action: () -> Unit, val id: Int)

    val pointer = Vector2(-1f, -1f)
    var pointerDown = false
    var focused = -1
    private var nextId = 1
    private val hits = ArrayList<Hit>()
    /** Set when a hit activated this frame, so screens can react. */
    var clickedId = -1

    fun beginFrame() {
        hits.clear()
        clickedId = -1
        if (focused >= nextId) focused = -1
    }

    fun endFrame() {
        nextId = 1
    }

    private fun hit(x: Float, y: Float, w: Float, h: Float, action: () -> Unit): Int {
        val id = nextId++
        hits.add(Hit(x, y, w, h, action, id))
        return id
    }

    fun contains(h: Hit, px: Float, py: Float) = px >= h.x && px <= h.x + h.w && py >= h.y && py <= h.y + h.h

    /** A square icon chip whose glyph is one of the ported Android vector icons. */
    fun iconChip(color: Color, x: Float, y: Float, size: Float, icon: String, tint: Color, action: (() -> Unit)? = null) {
        val hid = if (action != null) hit(x, y, size, size, action) else -1
        val press = if (hid > 0 && pressed(hid)) 1f else 0f
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        Draw.candySlab(shapes, x, y, size, size + DTheme.dp(4f), color, DTheme.dp(13f), press)
        if (focused == hid && hid > 0) {
            shapes.color = DTheme.withAlpha(DTheme.WHITE, 0.75f)
            Draw.roundRectOutline(shapes, x - DTheme.dp(2.5f), y - DTheme.dp(2.5f), size + DTheme.dp(5f), size + DTheme.dp(9f), DTheme.dp(15f))
        }
        shapes.end()
        DIcons.draw(batch, icon, x + size / 2f, y + size / 2f, size * 0.54f, tint)
    }

    /** Draw one of the ported Android vector icons, tinted. */
    fun icon(icon: String, cx: Float, cy: Float, size: Float, tint: Color) {
        DIcons.draw(batch, icon, cx, cy, size, tint)
    }

    /** A candy tile whose picture is drawn in the Android candy language. */
    fun candyTile(x: Float, yTop: Float, size: Float, tint: Color, picture: () -> Unit) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        Draw.candySlab(shapes, x, yTop - DTheme.dp(14f) - size, size, size, tint, DTheme.dp(13f), 0f)
        DCandy.begin(shapes, x + size / 2f, yTop - DTheme.dp(14f) - size / 2f, size * 0.86f)
        picture()
        shapes.end()
    }

    /** Register a bare hit region for a custom-drawn control. */
    fun tap(x: Float, y: Float, w: Float, h: Float, action: () -> Unit): Int = hit(x, y, w, h, action)

    /** The topmost hit under a point (for the input router — never fires it). */
    fun hitAt(px: Float, py: Float): Hit? = hits.firstOrNull { contains(it, px, py) }

    // ------------------------------------------------------------- input

    /** Feed a mouse move (already converted to y-up screen coords). */
    fun moved(px: Float, py: Float) {
        pointer.set(px, py)
        val h = hits.firstOrNull { contains(it, px, py) }
        if (h != null) focused = h.id
    }

    /** Feed a press; a hit fires on release while still over it. */
    fun touchedDown(px: Float, py: Float, button: Int) {
        pointerDown = true
        pointer.set(px, py)
    }

    fun touchedUp(px: Float, py: Float, button: Int) {
        pointerDown = false
        val h = hits.firstOrNull { contains(it, px, py) }
        if (h != null) {
            focused = h.id
            clickedId = h.id
            h.action()
        }
    }

    /** Arrow-key focus movement (call from the screen's key handler). */
    fun moveFocus(backwards: Boolean) {
        if (hits.isEmpty()) return
        val order = hits.sortedBy { it.y * -100000f + it.x }
        val idx = order.indexOfFirst { it.id == focused }
        focused = when {
            idx < 0 -> order.first().id
            backwards && idx == 0 -> order.last().id
            !backwards && idx == order.size - 1 -> order.first().id
            else -> order[if (backwards) idx - 1 else idx + 1].id
        }
    }

    fun activateFocused(): Boolean {
        val h = hits.firstOrNull { it.id == focused } ?: return false
        clickedId = h.id
        h.action()
        return true
    }

    fun hasFocusAt(id: Int) = focused == id
    private fun pressed(id: Int): Boolean = pointerDown && hitAtPointer(id)
    private fun hitAtPointer(id: Int) = hits.firstOrNull { it.id == id }?.let { contains(it, pointer.x, pointer.y) } == true

    // ------------------------------------------------------------- widgets

    /**
     * The chunky candy button. [label] in the display font, [color] slab.
     * Returns the hit id (0 when it fired this frame — checked via [clickedId]).
     */
    fun button(label: String, color: Color, x: Float, y: Float, w: Float, h: Float, action: () -> Unit) {
        val hid = hit(x, y, w, h, action)
        val press = if (pressed(hid) || (focused == hid && pointerDown)) 1f else 0f
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.color = DTheme.SCRIM
        Draw.candySlab(shapes, x, y, w, h, color, DTheme.dp(16f), press)
        if (focused == hid) {
            shapes.color = DTheme.withAlpha(DTheme.WHITE, 0.75f)
            Draw.roundRectOutline(shapes, x - DTheme.dp(2.5f), y - DTheme.dp(2.5f), w + DTheme.dp(5f), h + DTheme.dp(5f), DTheme.dp(18f))
        }
        shapes.end()
        val font = DFonts.plain(DTheme.dp(17f), DTheme.onColor(color), bold = true)
        text(font, label, x + w / 2f, y + h / 2f - DTheme.dp(2f) + pressOffset(press))
    }

    /** A square icon chip (the menu corners, pause button, toggles). */
    fun chip(color: Color, x: Float, y: Float, size: Float, icon: (ShapeRenderer) -> Unit, action: (() -> Unit)? = null) {
        val hid = if (action != null) hit(x, y, size, size, action) else -1
        val press = if (hid > 0 && pressed(hid)) 1f else 0f
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        Draw.candySlab(shapes, x, y, size, size + DTheme.dp(4f), color, DTheme.dp(13f), press)
        if (focused == hid && hid > 0) {
            shapes.color = DTheme.withAlpha(DTheme.WHITE, 0.75f)
            Draw.roundRectOutline(shapes, x - DTheme.dp(2.5f), y - DTheme.dp(2.5f), size + DTheme.dp(5f), size + DTheme.dp(9f), DTheme.dp(15f))
        }
        icon(shapes)
        shapes.end()
    }

    /** A small labelled pill (coin bank, bubble stock, run stats). */
    fun pill(label: String, x: Float, y: Float, h: Float, fill: Color, textColor: Color, icon: ((ShapeRenderer) -> Unit)?) {
        val font = DFonts.plain(DTheme.dp(15f), textColor, bold = true)
        val iconRoom = if (icon != null) h * 0.66f else 0f
        val textW = DFonts.width(font, label)
        val pad = DTheme.dp(9f)
        val w = pad + iconRoom + DTheme.dp(if (icon != null) 4f else 0f) + textW + pad
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.color = DTheme.withAlpha(DTheme.INK, 0.14f)
        Draw.roundRect(shapes, x, y - DTheme.dp(2.5f), w, h, h / 2f)
        shapes.color = fill
        Draw.roundRect(shapes, x, y, w, h, h / 2f)
        if (icon != null) icon(shapes)
        shapes.end()
        val textX = x + pad + iconRoom + DTheme.dp(if (icon != null) 4f else 0f)
        text(font, label, textX + textW / 2f, y + h / 2f - DTheme.dp(1f))
    }

    fun pillWidth(label: String, h: Float, icon: Boolean): Float {
        val font = DFonts.plain(DTheme.dp(15f), DTheme.INK, bold = true)
        return DTheme.dp(9f) + (if (icon) h * 0.66f else 0f) + DTheme.dp(if (icon) 4f else 0f) + DFonts.width(font, label) + DTheme.dp(9f)
    }

    private fun pressOffset(press: Float) = -DTheme.dp(2f) * press

    /** Left-anchored text: starts at [x], vertically centred on [cy]. */
    fun textLeft(font: BitmapFont, str: String, x: Float, cy: Float) {
        batch.begin()
        font.draw(batch, str, x, cy + font.capHeight / 2f)
        batch.end()
    }

    /** Centred text (baseline math via cap height). */
    fun text(font: BitmapFont, str: String, cx: Float, cy: Float) {
        val w = DFonts.width(font, str)
        batch.begin()
        font.draw(batch, str, cx - w / 2f, cy + font.capHeight / 2f)
        batch.end()
    }

    fun stageText(font: BitmapFont, str: String, cx: Float, cy: Float) = text(font, str, cx, cy)

    /** Text drawn with a uniform scale around its centre (score pulses, breathing prompts). */
    fun scaledText(font: BitmapFont, str: String, cx: Float, cy: Float, scale: Float) {
        val w = DFonts.width(font, str)
        val m = com.badlogic.gdx.math.Matrix4()
            .translate(cx, cy, 0f)
            .scale(scale, scale, 1f)
        batch.begin()
        batch.setTransformMatrix(m)
        font.draw(batch, str, -w / 2f, font.capHeight / 2f)
        batch.setTransformMatrix(com.badlogic.gdx.math.Matrix4())
        batch.end()
    }

    /** One glyph with its own transform — the title ripple's bob and tilt. */
    fun glyph(font: BitmapFont, ch: String, cx: Float, cy: Float, rotDeg: Float, scale: Float = 1f) {
        val w = DFonts.width(font, ch)
        val m = com.badlogic.gdx.math.Matrix4()
            .translate(cx, cy, 0f)
            .rotate(0f, 0f, 1f, rotDeg)
            .scale(scale, scale, 1f)
        batch.begin()
        batch.setTransformMatrix(m)
        font.draw(batch, ch, -w / 2f, font.capHeight / 2f)
        batch.setTransformMatrix(com.badlogic.gdx.math.Matrix4())
        batch.end()
    }

    /** Raw shape drawing between the widgets (icons over other elements). */
    fun batchDraw(block: (com.badlogic.gdx.graphics.glutils.ShapeRenderer) -> Unit) {
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        block(shapes)
        shapes.end()
    }

    /** The candy switch: a pill with a sliding knob, ON tinted [on], OFF muted. */
    fun toggle(x: Float, y: Float, w: Float, h: Float, on: Boolean, tint: Color, action: () -> Unit) {
        val hid = hit(x, y, w, h, action)
        val press = if (pressed(hid)) 1f else 0f
        val knob = h * 0.76f
        val travel = w - knob - DTheme.dp(4f)
        val kx = x + DTheme.dp(2f) + travel * (if (on) 1f else 0f) * (1f - press * 0.4f)
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        shapes.color = DTheme.darken(if (on) tint else DTheme.MUTED, 0.32f)
        Draw.roundRect(shapes, x, y - DTheme.dp(2f), w, h, h / 2f)
        shapes.color = if (on) tint else DTheme.MUTED
        Draw.roundRect(shapes, x, y, w, h, h / 2f)
        shapes.color = DTheme.WHITE
        Draw.roundRect(shapes, kx, y + (h - knob) / 2f - DTheme.dp(1f), knob, knob, knob / 2f)
        if (focused == hid) {
            shapes.color = DTheme.withAlpha(DTheme.WHITE, 0.75f)
            Draw.roundRectOutline(shapes, x - DTheme.dp(2.5f), y - DTheme.dp(2.5f), w + DTheme.dp(5f), h + DTheme.dp(5f), h / 2f + DTheme.dp(2f))
        }
        shapes.end()
    }

    /** Segmented steps (volume 1..[max]); clicking a step picks it. */
    fun steps(x: Float, y: Float, w: Float, h: Float, value: Int, max: Int, tint: Color, action: (Int) -> Unit) {
        val gap = DTheme.dp(3f)
        val stepW = (w - gap * (max - 1)) / max
        for (i in 0 until max) {
            val sx = x + i * (stepW + gap)
            val filled = i < value
            val hid = hit(sx, y, stepW, h) { action(i + 1) }
            val press = if (pressed(hid)) 1f else 0f
            shapes.begin(ShapeRenderer.ShapeType.Filled)
            shapes.color = DTheme.withAlpha(DTheme.INK, 0.10f)
            Draw.roundRect(shapes, sx, y - DTheme.dp(2f), stepW, h + DTheme.dp(4f), h / 2f)
            shapes.color = if (filled) tint else DTheme.withAlpha(DTheme.WHITE, 0.55f)
            Draw.roundRect(shapes, sx, y + press * -DTheme.dp(1.5f), stepW, h, h / 2f)
            if (focused == hid) {
                shapes.color = DTheme.withAlpha(DTheme.WHITE, 0.9f)
                Draw.roundRectOutline(shapes, sx - DTheme.dp(2f), y - DTheme.dp(2f), stepW + DTheme.dp(4f), h + DTheme.dp(4f), h / 2f + DTheme.dp(2f))
            }
            shapes.end()
        }
    }

    /** The gold buy button: a coin glyph and the price in one candy slab. */
    fun priceButton(price: Int, x: Float, y: Float, w: Float, h: Float, can: Boolean, action: () -> Unit) {
        val tint = if (can) DTheme.GOLD else DTheme.MUTED
        val label = number(price)
        button(label, tint, x, y, w, h, action)
        val font = DFonts.plain(DTheme.dp(17f), DTheme.onColor(tint), bold = true)
        val tw = DFonts.width(font, label)
        batchDraw { s ->
            Draw.coin(s, x + w / 2f - tw / 2f - DTheme.dp(17f), y + h / 2f - DTheme.dp(2f), DTheme.dp(9f))
        }
    }

    /**
     * The shop's wide buy button: the level bar (or stock rack) lives inside
     * the gold slab, the price sits on the right — the one control the
     * Android cards carry along their bottom. [level]/[max] drive the bar;
     * a null [price] is the maxed state (mint, "MAX").
     */
    fun buyBar(x: Float, y: Float, w: Float, h: Float, level: Int, max: Int, price: Int?, can: Boolean, action: () -> Unit) {
        val hid = hit(x, y, w, h, action)
        val press = if (pressed(hid)) 1f else 0f
        val tint = if (price == null) DTheme.PLAY else if (can) DTheme.GOLD else DTheme.MUTED
        val on = DTheme.onColor(tint)
        val font = DFonts.plain(DTheme.dp(16f), on, bold = true)
        shapes.begin(ShapeRenderer.ShapeType.Filled)
        Draw.candySlab(shapes, x, y, w, h, tint, DTheme.dp(14f), press)
        if (focused == hid) {
            shapes.color = DTheme.withAlpha(DTheme.WHITE, 0.75f)
            Draw.roundRectOutline(shapes, x - DTheme.dp(2.5f), y - DTheme.dp(2.5f), w + DTheme.dp(5f), h + DTheme.dp(5f), DTheme.dp(16f))
        }
        val label = if (price == null) "MAX" else number(price)
        val priceW = DFonts.width(font, label) + DTheme.dp(26f)
        val barX = x + DTheme.dp(12f)
        val barW = w - DTheme.dp(24f) - priceW
        val gap = DTheme.dp(4f)
        val segW = ((barW - gap * (max - 1)) / max).coerceAtLeast(DTheme.dp(2f))
        for (i in 0 until max) {
            val sx = barX + i * (segW + gap)
            shapes.color = if (i < level) DTheme.darken(tint, 0.30f) else DTheme.withAlpha(DTheme.WHITE, 0.45f)
            Draw.roundRect(shapes, sx, y + (h - DTheme.dp(14f)) / 2f, segW, DTheme.dp(14f), DTheme.dp(7f))
        }
        shapes.end()
        if (price != null) {
            text(font, label, x + w - priceW / 2f - DTheme.dp(4f), y + h / 2f - DTheme.dp(1f) + pressOffset(press))
            batchDraw { s ->
                Draw.coin(s, x + w - priceW + DTheme.dp(1f), y + h / 2f - DTheme.dp(2f) + pressOffset(press), DTheme.dp(9f))
            }
        } else {
            text(font, "MAX", x + w - priceW / 2f - DTheme.dp(4f), y + h / 2f - DTheme.dp(1f) + pressOffset(press))
        }
    }

    /** A full-screen hit (last registered → loses against real widgets). */
    fun fullscreen(action: () -> Unit) {
        hit(-Float.MAX_VALUE / 2f, -Float.MAX_VALUE / 2f, Float.MAX_VALUE, Float.MAX_VALUE, action)
    }

    companion object {
        fun toScreenY(y: Float) = Gdx.graphics.height - y

        /** Grouped prices, the shop's number formatting. */
        fun number(n: Int): String {
            val sb = StringBuilder()
            var v = n
            var first = true
            while (true) {
                val part = v % 1000
                v /= 1000
                if (v == 0) { sb.insert(0, part); break }
                if (!first) sb.insert(0, ",")
                first = false
                sb.insert(0, if (part < 10) "00$part" else if (part < 100) "0$part" else part.toString())
            }
            return sb.toString()
        }
    }
}

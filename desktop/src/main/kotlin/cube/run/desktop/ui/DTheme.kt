package cube.run.desktop.ui

import com.badlogic.gdx.graphics.Color

/**
 * The candy-arcade tokens, ported 1:1 from the Android `ui.Theme` so the
 * desktop menus read as the same game: surfaces, ink, candy accents, and
 * the tiny colour maths the widgets share. `dp` scales from the 450×800
 * portrait design grid so the look survives any window size.
 */
object DTheme {
    // ---- surfaces
    // Android's page gradient (FFE4F3/D9F2FF) is near-white: on a desktop-sized
    // window it reads as a glaring, washed-out surface with the white cards barely
    // separating (~6% contrast). The same pink-to-blue hues, deepened for the big
    // screen: pastel still, but the cards stand out (~20%).
    val PAGE_TOP = Color(0xFFC5E5FF.toInt())
    val PAGE_BOTTOM = Color(0x9CD2FFFF.toInt())
    val CARD = Color(0xFFFFFFFF.toInt())
    val CARD_ALT = Color(0xF4F0FFFF.toInt())
    val SETTINGS_BLUE = Color(0xD9F2FFFF.toInt())
    val SCRIM = Color(0x140B3A99.toInt())

    // ---- ink
    val INK = Color(0x2B1F5EFF.toInt())
    val INK_SOFT = Color(0x5B4F8FFF.toInt())
    val MUTED = Color(0x8F87B8FF.toInt())
    val WHITE = Color(0xFFFFFFFF.toInt())

    // ---- candy
    val PINK = Color(0xFF4FA3FF.toInt())
    val BERRY = Color(0xFF3B6BFF.toInt())
    val ORANGE = Color(0xFF8A3DFF.toInt())
    val YELLOW = Color(0xFFD23FFF.toInt())
    val GOLD = Color(0xFFB800FF.toInt())
    val LIME = Color(0x7BE041FF.toInt())
    val MINT = Color(0x2EE6A6FF.toInt())
    val SKY = Color(0x3EC6FFFF.toInt())
    val CYAN = Color(0x22D3EEFF.toInt())
    val GRAPE = Color(0x9B5CFFFF.toInt())
    val DEEP = Color(0xFF4A3FA6.toInt())
    val LAVENDER = Color(0xC9B3FFFF.toInt())

    // ---- what things are
    val COIN = GOLD
    val BUBBLE = CYAN
    val BOX = GRAPE
    val MULT = PINK
    val PLAY = MINT
    val RECORD = YELLOW

    /** Design grid scale: the phone layout (450×800) fits any window. */
    var scale = 1f
    fun dp(v: Float): Float = v * scale

    /** The 450×800 design grid, centred in windows with other aspect ratios. */
    fun offsetX(): Float = (com.badlogic.gdx.Gdx.graphics.width - dp(450f)) / 2f
    fun offsetY(): Float = (com.badlogic.gdx.Gdx.graphics.height - dp(800f)) / 2f
    /** A colour from hue/sat/value (shard tints, the void's moods). */
    fun hsv(hue: Float, sat: Float, v: Float): Color {
        val h = ((hue % 360f) + 360f) % 360f / 60f
        val c = v * sat
        val x = c * (1f - kotlin.math.abs(h % 2f - 1f))
        val (r, g, b) = when (h.toInt()) {
            0 -> listOf(c, x, 0f); 1 -> listOf(x, c, 0f); 2 -> listOf(0f, c, x)
            3 -> listOf(0f, x, c); 4 -> listOf(x, 0f, c); else -> listOf(c, 0f, x)
        }
        val m = v - c
        return Color(r + m, g + m, b + m, 1f)
    }

    /** Lerp between two theme tokens (page gradients). */
    fun mix(a: Color, b: Color, f: Float): Color =
        Color(a.r + (b.r - a.r) * f, a.g + (b.g - a.g) * f, a.b + (b.b - a.b) * f, a.a + (b.a - a.a) * f)

    fun darken(c: Color, f: Float): Color = Color(c.r * (1 - f), c.g * (1 - f), c.b * (1 - f), c.a)
    fun lighten(c: Color, f: Float): Color =
        Color(c.r + (1 - c.r) * f, c.g + (1 - c.g) * f, c.b + (1 - c.b) * f, c.a)
    fun alpha(c: Color, a: Float): Color = Color(c.r, c.g, c.b, a)
    fun withAlpha(c: Color, a: Float): Color = Color(c.r, c.g, c.b, a)
    fun onColor(bg: Color): Color {
        val l = 0.299f * bg.r + 0.587f * bg.g + 0.114f * bg.b
        return if (l > 0.62f) INK else WHITE
    }
}

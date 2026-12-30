package cube.run.desktop.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter
import com.badlogic.gdx.utils.Disposable

/**
 * Fredoka (the bundled display font) through gdx-freetype. The TTF is a
 * variable font whose default weight is 300 (Light) — the Android UI loads
 * it at weight 600 (body) and 700 (stage). gdx-freetype has no variation
 * API, so the fvar table's default axis value is patched in memory to the
 * wanted weight before the generator sees the bytes: freetype then
 * instantiates that weight on its own.
 * Fonts are generated lazily and cached by pixel size + style.
 */
object DFonts : Disposable {

    private val cache = HashMap<String, BitmapFont>()
    private val layout = GlyphLayout()
    private const val EXTRA_CHARS = "×·—"
    private val generators = HashMap<Int, FreeTypeFontGenerator>()

    private fun u16(b: ByteArray, o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 0 until 4) v = (v shl 8) or (b[o + i].toLong() and 0xFF)
        return v
    }

    /** The variable font with its wght default rewritten to [weight], cached per weight. */
    private fun gen(weight: Int): FreeTypeFontGenerator = generators.getOrPut(weight) {
        val bytes = Gdx.files.classpath("fonts/Fredoka.ttf").readBytes()
        val patched = bytes.copyOf()
        val numTables = u16(patched, 4)
        for (i in 0 until numTables) {
            val rec = 12 + 16 * i
            if (String(patched, rec, 4, Charsets.US_ASCII) == "fvar") {
                val to = u32(patched, rec + 8).toInt()
                val axesOffset = u16(patched, to + 4)
                val axisCount = u16(patched, to + 8)
                for (a in 0 until axisCount) {
                    val o = to + axesOffset + a * 20
                    if (String(patched, o, 4, Charsets.US_ASCII) == "wght") {
                        val fixed = weight shl 16 // 16.16 fixed
                        patched[o + 8] = (fixed ushr 24).toByte()
                        patched[o + 9] = (fixed ushr 16).toByte()
                        patched[o + 10] = (fixed ushr 8).toByte()
                        patched[o + 11] = fixed.toByte()
                    }
                }
            }
        }
        val tmp = kotlin.io.path.createTempFile("cuberun-fredoka-$weight", ".ttf").toFile()
        tmp.deleteOnExit()
        tmp.writeBytes(patched)
        FreeTypeFontGenerator(Gdx.files.absolute(tmp.absolutePath))
    }

    /** White display text with the ink outline — the Android "stage text" (weight 700). */
    fun stage(sizePx: Float, strokePx: Float = sizePx * 0.115f, color: Color = DTheme.WHITE): BitmapFont =
        get(700, sizePx, color, strokePx, DTheme.INK)

    /** Flat display text (button labels, card text) at the body weight 600. */
    fun plain(sizePx: Float, color: Color, bold: Boolean = false): BitmapFont =
        if (bold) get(600, sizePx, color, sizePx * 0.055f, color) else get(600, sizePx, color, 0f, DTheme.WHITE)

    private fun get(weight: Int, sizePx: Float, color: Color, stroke: Float, strokeColor: Color): BitmapFont {
        val key = "$weight|${sizePx.toInt()}|${color.hashCode()}|${stroke.toInt()}|${strokeColor.hashCode()}"
        return cache[key] ?: gen(weight).let { g ->
            val param = FreeTypeFontParameter().apply {
                size = sizePx.toInt().coerceAtLeast(7)
                this.color = color
                borderWidth = stroke
                borderColor = strokeColor
                magFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.Linear
                minFilter = com.badlogic.gdx.graphics.Texture.TextureFilter.Linear
                characters = FreeTypeFontGenerator.DEFAULT_CHARS + EXTRA_CHARS
                incremental = true
            }
            val font = g.generateFont(param)
            cache[key] = font
            font
        }
    }

    fun width(font: BitmapFont, text: String): Float {
        layout.setText(font, text)
        return layout.width
    }

    override fun dispose() {
        cache.values.forEach { it.dispose() }
        cache.clear()
        generators.values.forEach { it.dispose() }
        generators.clear()
    }
}

package cube.run.desktop.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter
import com.badlogic.gdx.utils.Disposable

/**
 * Fredoka (the bundled display font) through gdx-freetype. The Android UI
 * loads the variable font at weights 300–700; freetype has no variation
 * axes, so heavier looks come from the ink stroke the stage style uses
 * anyway (and a faux-bold border in the fill colour where needed).
 * Fonts are generated lazily and cached by pixel size + style.
 */
object DFonts : Disposable {

    private var generator: FreeTypeFontGenerator? = null
    private val cache = HashMap<String, BitmapFont>()
    private val layout = GlyphLayout()
    private const val EXTRA_CHARS = "×·—"

    private fun gen(): FreeTypeFontGenerator = generator ?: run {
        val g = FreeTypeFontGenerator(Gdx.files.classpath("fonts/Fredoka.ttf"))
        generator = g
        g
    }

    /** White display text with the ink outline — the Android "stage text". */
    fun stage(sizePx: Float, strokePx: Float = sizePx * 0.115f, color: Color = DTheme.WHITE): BitmapFont =
        get(sizePx, color, strokePx, DTheme.INK)

    /** Flat display text (button labels, card text). */
    fun plain(sizePx: Float, color: Color, bold: Boolean = false): BitmapFont =
        if (bold) get(sizePx, color, sizePx * 0.055f, color) else get(sizePx, color, 0f, DTheme.WHITE)

    private fun get(sizePx: Float, color: Color, stroke: Float, strokeColor: Color): BitmapFont {
        val key = "${sizePx.toInt()}|${color.hashCode()}|${stroke.toInt()}|${strokeColor.hashCode()}"
        return cache[key] ?: gen().let { g ->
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
        generator?.dispose()
        generator = null
    }
}

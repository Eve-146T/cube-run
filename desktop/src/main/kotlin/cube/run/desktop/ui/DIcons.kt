package cube.run.desktop.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.utils.Disposable
import java.util.Base64

/**
 * The Android vector icons (the menu chips, back/pause chevrons, sound and
 * multi-swipe glyphs), decoded from the offline-rasterized originals in
 * [VectorIconAssets] into tintable textures. The sources are white on
 * transparency; the tint multiplies at draw time.
 */
object DIcons : Disposable {

    private val textures = HashMap<String, Texture>()

    private fun tex(name: String): Texture = textures.getOrPut(name) {
        val encoded = VectorIconAssets.icons[name] ?: error("unknown icon: $name")
        val bytes = Base64.getDecoder().decode(encoded)
        val decoded = Pixmap(bytes, 0, bytes.size)
        // The gdx2d PNG-decoded pixmap is unusable for GPU copies on this
        // stack: getPixel() reads it fine, but both the direct texture
        // upload and native drawPixmap() see zeros (the icons rendered as
        // solid black squares). Copy the pixels pixel-by-pixel through the
        // JNI getters/setters into a fresh raw pixmap — a plain Java-side
        // RGBA8888 buffer uploads reliably (verified with a filled test
        // pixmap through the same path).
        val raw = Pixmap(decoded.width, decoded.height, Pixmap.Format.RGBA8888)
        for (yy in 0 until decoded.height) {
            for (xx in 0 until decoded.width) {
                raw.drawPixel(xx, yy, decoded.getPixel(xx, yy))
            }
        }
        decoded.dispose()
        Texture(raw).apply {
            raw.dispose()
            setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        }
    }

    /** Draw the icon [name] centred on (cx, cy) at [size], tinted. */
    fun draw(batch: SpriteBatch, name: String, cx: Float, cy: Float, size: Float, tint: Color) {
        val t = tex(name)
        val old = batch.color
        batch.color = tint
        batch.begin()
        batch.draw(t, cx - size / 2f, cy - size / 2f, size, size)
        batch.end()
        batch.color = old
    }

    override fun dispose() {
        textures.values.forEach { it.dispose() }
        textures.clear()
    }
}

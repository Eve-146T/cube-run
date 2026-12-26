package cube.run.ui

import android.graphics.Canvas
import android.graphics.drawable.Drawable

/**
 * Icons under review. Debug builds can draw a candidate in place of a shipped picture (Settings →
 * Icon variants, see docs/icons.md); release builds never set [source], so every icon draws its own.
 */
object IconVariants {
    /** The candidate chosen for an icon key, or null to draw the shipped one. */
    @Volatile var source: ((String) -> Drawable?)? = null

    /** Draw [key]'s chosen candidate into [bounds] instead of the shipped picture; false if there is none. */
    fun drawSwap(key: String, canvas: Canvas, bounds: android.graphics.Rect): Boolean {
        val swap = source?.invoke(key) ?: return false
        swap.bounds = bounds
        swap.draw(canvas)
        return true
    }
}

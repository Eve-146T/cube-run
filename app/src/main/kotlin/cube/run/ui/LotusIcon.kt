package cube.run.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * A pink lotus, five petals opening from one point, in the wardrobe's ability style (flat
 * fills under a 3-unit ink outline, on a 48 grid). Not used yet: kept for a future ability
 * or achievement (see docs/icons.md).
 */
class LotusIcon : Icon() {
    private val path = Path().apply {
        moveTo(24f, 40f)
        cubicTo(15f, 32f, 18f, 16f, 24f, 9f)
        cubicTo(30f, 16f, 33f, 32f, 24f, 40f); close()
    }

    override fun draw(canvas: Canvas) {
        val s = minOf(bounds.width(), bounds.height()) / 48f
        canvas.save(); canvas.translate(bounds.exactCenterX() - 24f * s, bounds.exactCenterY() - 24f * s); canvas.scale(s, s)
        paint.strokeWidth = 3f; paint.strokeJoin = Paint.Join.ROUND
        // The back petals first, paler, so the front three overlap them.
        for (i in ANGLES.indices) {
            canvas.save(); canvas.rotate(ANGLES[i], 24f, 40f)
            paint.style = Paint.Style.FILL; paint.color = if (i < 2) BACK else Theme.PINK; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawPath(path, paint)
            canvas.restore()
        }
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private companion object {
        val ANGLES = floatArrayOf(-64f, 64f, -32f, 32f, 0f)
        val BACK = Theme.lighten(Theme.PINK, .45f)
    }
}

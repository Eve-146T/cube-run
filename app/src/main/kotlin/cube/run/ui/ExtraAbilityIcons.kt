package cube.run.ui

import android.graphics.Canvas
import android.graphics.Paint
import cube.run.data.Skins.Ability

/** The wardrobe icons of the later abilities, drawn like [AbilityIcon]: flat fills under a 3-unit ink outline, on a 48 grid. */
class ExtraAbilityIcon(private val ability: Ability) : Icon() {

    override fun draw(canvas: Canvas) {
        if (IconVariants.drawSwap(ability.name, canvas, bounds)) return
        val s = minOf(bounds.width(), bounds.height()) / 48f
        canvas.save(); canvas.translate(bounds.exactCenterX() - 24f * s, bounds.exactCenterY() - 24f * s); canvas.scale(s, s)
        paint.strokeWidth = 3f; paint.strokeJoin = Paint.Join.ROUND; paint.strokeCap = Paint.Cap.ROUND
        when (ability) {
            Ability.SMOL -> {
                // Just a smol cube: tiny, round-cornered and pleased with itself.
                val x = 10f; val y = 17.5f; val size = 22f
                fill(Theme.MINT); canvas.drawRoundRect(x, y, x + size, y + size, 5.7f, 5.7f, paint)
                ink(); canvas.drawRoundRect(x, y, x + size, y + size, 5.7f, 5.7f, paint)
                fill(Theme.INK); canvas.drawCircle(17.3f, 27.4f, 1.9f, paint); canvas.drawCircle(24.7f, 27.4f, 1.9f, paint)
                fill(Theme.alpha(Theme.PINK, 170)); canvas.drawCircle(14.4f, 32f, 1.8f, paint); canvas.drawCircle(27.6f, 32f, 1.8f, paint)
                paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 2f
                canvas.drawArc(18.8f, 28.5f, 23.2f, 32.9f, 20f, 140f, false, paint)
                inkTwinkle(canvas, paint, path, 35f, 12.5f, 5.5f, Theme.YELLOW)
            }
            Ability.BUBBLE_SCORE -> {
                // A bubble carrying a bold ×2.
                fill(Theme.CYAN); canvas.drawCircle(24f, 24f, 19f, paint)
                ink(); canvas.drawCircle(24f, 24f, 19f, paint)
                paint.color = Theme.WHITE; canvas.drawArc(11f, 11f, 37f, 37f, 200f, 50f, false, paint)
                fill(Theme.INK); paint.textAlign = Paint.Align.CENTER; paint.isFakeBoldText = true; paint.textSize = 19f
                canvas.drawText("×2", 24f, 31f, paint)
                paint.isFakeBoldText = false
            }
            Ability.POUND_MAGNET -> {
                // A horseshoe magnet slamming down onto the road.
                magnet()
                fill(Theme.BERRY); canvas.drawPath(path, paint)
                fill(Theme.WHITE); canvas.drawRect(10f, 24f, 19f, 30f, paint); canvas.drawRect(29f, 24f, 38f, 30f, paint)
                ink(); canvas.drawPath(path, paint)
                canvas.drawLine(10f, 24f, 19f, 24f, paint); canvas.drawLine(29f, 24f, 38f, 24f, paint)
                paint.color = Theme.GOLD; paint.strokeWidth = 4f; canvas.drawLine(5f, 38f, 43f, 38f, paint)
                ink(); canvas.drawLine(14f, 44f, 20f, 44f, paint); canvas.drawLine(28f, 44f, 34f, 44f, paint)
            }
            Ability.BUBBLE_SLOWMO -> {
                // An hourglass with its sand running slow.
                hourglass(); fill(Theme.CYAN); canvas.drawPath(path, paint)
                path.reset(); path.moveTo(16f, 40f); path.lineTo(32f, 40f); path.lineTo(24f, 32f); path.close()
                fill(Theme.GOLD); canvas.drawPath(path, paint)
                hourglass(); ink(); canvas.drawPath(path, paint)
                canvas.drawLine(8f, 5f, 40f, 5f, paint); canvas.drawLine(8f, 43f, 40f, 43f, paint)
            }
            else -> {}
        }
        paint.style = Paint.Style.FILL; canvas.restore()
    }

    private val path = android.graphics.Path()

    private fun magnet() {
        path.reset(); path.moveTo(10f, 30f); path.lineTo(10f, 18f)
        path.cubicTo(10f, 3f, 38f, 3f, 38f, 18f); path.lineTo(38f, 30f); path.lineTo(29f, 30f); path.lineTo(29f, 18f)
        path.cubicTo(29f, 12f, 19f, 12f, 19f, 18f); path.lineTo(19f, 30f); path.close()
    }

    private fun hourglass() {
        path.reset(); path.moveTo(12f, 6f); path.lineTo(36f, 6f); path.lineTo(26f, 24f)
        path.lineTo(36f, 42f); path.lineTo(12f, 42f); path.lineTo(22f, 24f); path.close()
    }

    private fun fill(color: Int) { paint.style = Paint.Style.FILL; paint.color = color }
    private fun ink() { paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 3f }

    companion object {
        /** A four-point twinkle under an ink outline (a garnish on the ability icons). */
        internal fun inkTwinkle(canvas: Canvas, paint: Paint, path: android.graphics.Path, x: Float, y: Float, r: Float, color: Int) {
            val k = .3f
            path.reset(); path.moveTo(x, y - r)
            path.quadTo(x + r * k, y - r * k, x + r, y); path.quadTo(x + r * k, y + r * k, x, y + r)
            path.quadTo(x - r * k, y + r * k, x - r, y); path.quadTo(x - r * k, y - r * k, x, y - r); path.close()
            paint.style = Paint.Style.FILL; paint.color = color; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = if (r < 8f) 2.4f else 3f
            canvas.drawPath(path, paint)
            paint.strokeWidth = 3f
        }

        val handled = setOf(Ability.SMOL, Ability.BUBBLE_SCORE, Ability.POUND_MAGNET, Ability.BUBBLE_SLOWMO)
    }
}

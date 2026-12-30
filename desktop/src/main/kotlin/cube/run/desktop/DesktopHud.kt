package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import cube.run.core.Stage
import cube.run.data.Scores

/**
 * The minimal desktop HUD drawn over the rendered frame: score, best, coins
 * and the run's status line — a text stand-in for the Android view HUD.
 */
class DesktopHud(private val session: DesktopSession) {

    private val batch = SpriteBatch()
    private val font = BitmapFont()
    private val small = BitmapFont().apply { color = Color.valueOf("C8C8D8FF") }

    fun render() {
        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        batch.projectionMatrix.setToOrtho2D(0f, 0f, w, h)
        batch.begin()
        val pad = 18f
        // In-run counters, top-left (pink while a double-score boost is active).
        font.color = if (session.scoreBoost) Color.valueOf("FF69B4FF") else Color.WHITE
        font.draw(batch, "${session.score}", pad, h - pad)
        small.draw(batch, "best ${Scores.best(DesktopSession.SCORE_ID)}", pad, h - pad - 26f)
        small.draw(batch, "coins ${session.coins}", pad, h - pad - 44f)
        if (session.boxes > 0) small.draw(batch, "boxes ${session.boxes}", pad, h - pad - 62f)
        if (session.world.isNotEmpty()) {
            val layout = com.badlogic.gdx.graphics.g2d.GlyphLayout(small, session.world)
            small.draw(batch, session.world, w - pad - layout.width, h - pad)
        }
        // Status line, centered.
        val status = when {
            session.isOver -> if (session.newBest)
                "NEW BEST — ${session.score}!   R / Enter: run again"
            else
                "GAME OVER — ${session.score}   R / Enter: run again"
            Stage.paused -> "PAUSED — P / Esc to resume"
            !session.runStarted -> "click / Space to run"
            session.boostOpen -> "B — boost (${session.boostTaps}/${session.boostMax})"
            else -> null
        }
        if (status != null) {
            val layout = com.badlogic.gdx.graphics.g2d.GlyphLayout(font, status)
            font.color = Color.WHITE
            font.draw(batch, status, (w - layout.width) / 2f, h * 0.72f)
        }
        // One line of controls, bottom-center.
        val controls = "←→/AD lanes · ↑/W jump · ↓/S roll/slam · drag = swipe · double-click bubble · P pause · B boost · R restart"
        val layout = com.badlogic.gdx.graphics.g2d.GlyphLayout(small, controls)
        small.draw(batch, controls, (w - layout.width) / 2f, pad + small.data.lineHeight - small.data.ascent + 2f)
        batch.end()
    }

    fun dispose() {
        batch.dispose()
        font.dispose()
        small.dispose()
    }
}

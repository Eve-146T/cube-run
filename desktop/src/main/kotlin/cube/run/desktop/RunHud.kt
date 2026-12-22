package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import cube.run.core.Stage
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi

/**
 * The in-run overlay, the desktop `RunHud`: the big stage score up top
 * (pulsing on every change, pink under a score boost), the run pills
 * (coins, boxes, bubbles) under it, the pause chip in the corner and the
 * BOOST button when the game offers one. The pills mirror the Android
 * HUD rows; the score is the same stage typeface.
 */
class RunHud(
    private val ui: DUi,
    private val session: DesktopSession,
    private val onPause: () -> Unit,
) {
    private var lastScore = -1
    private var pulse = 0f

    fun render(dt: Float) {
        val score = session.score
        if (score != lastScore) {
            if (lastScore >= 0) pulse = 0.22f
            lastScore = score
        }
        if (pulse > 0f) pulse -= dt
        val w = Gdx.graphics.width.toFloat()
        ui.beginFrame()

        // ---- pause chip (top-right corner)
        val ps = DTheme.dp(46f)
        val px = w - ps - DTheme.dp(14f)
        val py = Gdx.graphics.height - ps - DTheme.dp(14f)
        ui.chip(DTheme.CARD, px, py, ps, { s ->
            Draw.pause(s, px + ps / 2f, py + ps / 2f, DTheme.dp(14f), DTheme.INK)
        }) { onPause() }

        // ---- the score (pulses on change; MULT-pink while boosted)
        val color = if (session.scoreBoost) DTheme.MULT else DTheme.WHITE
        val font = DFonts.stage(DTheme.dp(60f), DTheme.dp(7f), color)
        val scale = if (pulse > 0f) 1f + 0.14f * (pulse / 0.22f) else 1f
        ui.scaledText(font, "$score", w / 2f, Gdx.graphics.height - DTheme.dp(38f), scale)

        // ---- the run pills (coins / boxes / bubbles), centred under the score
        val pillH = DTheme.dp(30f)
        val pillY = Gdx.graphics.height - DTheme.dp(96f)
        val coins = "${session.coins}"
        val boxes = "×${session.boxes}"
        val bubs = "×${session.bubbles}"
        val widths = mutableListOf<Float>()
        widths.add(ui.pillWidth(coins, pillH, icon = true))
        if (session.boxes > 0) widths.add(ui.pillWidth(boxes, pillH, icon = true))
        if (session.bubbles > 0) widths.add(ui.pillWidth(bubs, pillH, icon = true))
        val gap = DTheme.dp(10f)
        val total = widths.sum() + gap * (widths.size - 1)
        var x = w / 2f - total / 2f
        ui.pill(coins, x, pillY, pillH, DTheme.CARD, DTheme.INK) { s ->
            Draw.coin(s, x + DTheme.dp(9f) + pillH * 0.33f, pillY + pillH / 2f, pillH * 0.33f)
        }
        x += widths[0] + gap
        if (session.boxes > 0) {
            val bx = x
            ui.pill(boxes, bx, pillY, pillH, DTheme.withAlpha(DTheme.LAVENDER, 0.55f), DTheme.INK) { s ->
                Draw.box(s, bx + DTheme.dp(9f) + pillH * 0.17f, pillY + pillH * 0.17f, pillH * 0.66f)
            }
            x += widths[1] + gap
        }
        if (session.bubbles > 0) {
            val bx = x
            ui.pill(bubs, bx, pillY, pillH, DTheme.withAlpha(DTheme.CYAN, 0.32f), DTheme.INK) { s ->
                Draw.bubble(s, bx + DTheme.dp(9f) + pillH * 0.33f, pillY + pillH / 2f, pillH * 0.33f)
            }
        }

        // ---- the BOOST button (only while the game offers one)
        if (session.boostOpen) {
            val bw = DTheme.dp(140f)
            val bh = DTheme.dp(54f)
            ui.button("BOOST", DTheme.PINK, w - bw - DTheme.dp(18f), DTheme.dp(18f), bw, bh) {
                Stage.userInteraction()
                Stage.boostRequests.incrementAndGet()
            }
        }
        ui.endFrame()
    }

    /** No keys of its own: gameplay keys route through [DesktopKeys]. */
    fun keyDown(keycode: Int): Boolean = false
}

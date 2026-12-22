package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import cube.run.core.SoundFx
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import kotlin.math.min

/**
 * The results flow over the 3D result stage (the cube posed on the sunburst,
 * driven by `Stage.mode = RESULT`): NEW RECORD! when earned, the score
 * counting up big, then one glass card with the five rating stars slamming
 * in one by one, the run's coins and boxes, and the play-again / menu
 * buttons. A tap (or any key) skips the count-up.
 */
class GameOverScreen(
    private val ui: DUi,
    private val session: DesktopSession,
    private val onPlayAgain: () -> Unit,
    private val onMenu: () -> Unit,
) {
    private var t = 0f
    private var counting = true
    private var starsPlayed = 0

    fun enter() {
        t = 0f
        counting = true
        starsPlayed = 0
    }

    /** Stars out of five, by score — the Android rating. */
    fun starCount(): Int = when (session.finalScore) {
        in 300..Int.MAX_VALUE -> 5
        in 180..299 -> 4
        in 100..179 -> 3
        in 40..99 -> 2
        else -> 1
    }

    /** The sunburst hue by rating (yellow for a record). */
    fun rayHue(): Float = if (session.newBest) 48f else when (starCount()) {
        5 -> 330f; 4 -> 265f; 3 -> 200f; 2 -> 160f; else -> 28f
    }

    fun finishCount() {
        counting = false
        t = COUNT_END
    }

    fun render(dt: Float) {
        t += dt
        if (counting && t >= COUNT_END) counting = false
        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        val ox = DTheme.offsetX()
        val oy = DTheme.offsetY()
        ui.beginFrame()

        val score = session.finalScore

        // ---- NEW RECORD! (only when earned), below the posed cube
        if (session.newBest) {
            val font = DFonts.stage(DTheme.dp(30f), DTheme.dp(4.5f), DTheme.YELLOW)
            ui.text(font, "NEW RECORD!", ox + DTheme.dp(225f), oy + DTheme.dp(578f))
        }

        // ---- the score, counting up over 1.3 s
        val progress = if (counting) (t / COUNT_END).coerceIn(0f, 1f) else 1f
        val eased = 1f - (1f - progress) * (1f - progress) * (1f - progress)
        val shown = ((score * eased).toInt()).toString()
        val scoreFont = DFonts.stage(DTheme.dp(104f), DTheme.dp(11f))
        ui.text(scoreFont, shown, ox + DTheme.dp(225f), oy + DTheme.dp(476f))

        if (!counting) {
            // ---- the glass card: stars, divider, coins, boxes
            val cardW = DTheme.dp(300f)
            val cardH = DTheme.dp(180f)
            val cardX = ox + DTheme.dp(225f) - cardW / 2f
            val cardY = oy + DTheme.dp(228f)
            ui.batchDraw { s ->
                s.color = DTheme.withAlpha(DTheme.CARD, 34f / 255f)
                Draw.roundRect(s, cardX, cardY, cardW, cardH, DTheme.dp(26f))
                s.color = DTheme.withAlpha(DTheme.WHITE, 80f / 255f)
                Draw.roundRectOutline(s, cardX, cardY, cardW, cardH, DTheme.dp(26f))
            }

            // the five stars slam in, one by one, with a rising pop
            val starY = cardY + cardH - DTheme.dp(54f)
            val radii = floatArrayOf(16f, 19f, 23f, 19f, 16f)
            val lit = starCount()
            var sx = ox + DTheme.dp(225f) - DTheme.dp(118f)
            for (i in 0 until 5) {
                val start = STAR_BASE + i * 0.09f
                if (t >= start && i >= starsPlayed) {
                    starsPlayed = i + 1
                    SoundFx.play("pop", rate = 1f + i * 0.15f)
                }
                if (t >= start) {
                    val p = min(1f, (t - start) / 0.12f)
                    val scale = 2.4f - 1.4f * p
                    ui.batchDraw { s ->
                        Draw.star(s, sx, starY, DTheme.dp(radii[i]) * scale, i < lit)
                    }
                }
                sx += DTheme.dp(if (i == 2) 52f else 46f)
            }

            // divider
            ui.batchDraw { s ->
                s.color = DTheme.withAlpha(DTheme.WHITE, 70f / 255f)
                s.rect(cardX + DTheme.dp(28f), cardY + DTheme.dp(78f), cardW - DTheme.dp(56f), DTheme.dp(1.5f))
            }

            // the run's coins (+N, counting up) and boxes
            val coinProg = min(1f, (t - COUNT_END) / 0.7f).coerceAtLeast(0f)
            val coinsShown = (session.runCoins * (1f - (1f - coinProg) * (1f - coinProg))).toInt()
            val coinFont = DFonts.stage(DTheme.dp(22f), DTheme.dp(3f), DTheme.GOLD)
            val coinCx = cardX + cardW / 2f - (if (session.runBoxes > 0) DTheme.dp(60f) else 0f)
            ui.batchDraw { s -> Draw.coin(s, coinCx - DTheme.dp(34f), cardY + DTheme.dp(46f), DTheme.dp(11f)) }
            ui.text(coinFont, "+$coinsShown", coinCx + DTheme.dp(4f), cardY + DTheme.dp(46f))
            if (session.runBoxes > 0) {
                val bxc = cardX + cardW / 2f + DTheme.dp(66f)
                ui.batchDraw { s -> Draw.box(s, bxc - DTheme.dp(34f), cardY + DTheme.dp(35f), DTheme.dp(22f)) }
                ui.text(coinFont, "×${session.runBoxes}", bxc, cardY + DTheme.dp(46f))
            }

            // ---- the buttons
            val bw = DTheme.dp(240f)
            val bh = DTheme.dp(52f)
            val bxx = ox + DTheme.dp(225f) - bw / 2f
            ui.button("PLAY AGAIN", DTheme.PLAY, bxx, oy + DTheme.dp(150f), bw, bh) { onPlayAgain() }
            ui.button("MENU", DTheme.LAVENDER, bxx, oy + DTheme.dp(88f), bw, bh) { onMenu() }
        }

        // a tap anywhere skips the count (registered LAST: the buttons win)
        ui.fullscreen { if (counting) finishCount() }
        ui.endFrame()
    }

    /** Any key skips the count; after that, arrows + Enter drive the buttons. */
    fun keyDown(keycode: Int): Boolean {
        if (counting) {
            finishCount()
            return true
        }
        return when (keycode) {
            Input.Keys.ESCAPE, Input.Keys.BACKSPACE -> { onMenu(); true }
            Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.UP, Input.Keys.DOWN,
            Input.Keys.A, Input.Keys.D, Input.Keys.W, Input.Keys.S,
            -> { ui.moveFocus(false); true }

            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE ->
                if (ui.activateFocused()) true else { onPlayAgain(); true }

            else -> false
        }
    }

    companion object {
        const val COUNT_END = 1.3f
        const val STAR_BASE = COUNT_END + 0.25f
    }
}

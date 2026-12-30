package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.data.Settings

/**
 * The pause card over the frozen run — the Android `PauseCard` as a desktop
 * panel: a back chip with the title, the three big buttons (resume, restart,
 * menu) and the sound switch on its own row at the bottom. The GL scene
 * behind stays visible through the scrim; the simulation is frozen by
 * `Stage.paused` while this screen is up.
 */
class PauseScreen(
    private val ui: DUi,
    private val onResume: () -> Unit,
    private val onRestart: () -> Unit,
    private val onMenu: () -> Unit,
) {
    private var entrance = 0f

    fun render(dt: Float) {
        entrance += dt
        val appear = (entrance / 0.18f).coerceIn(0f, 1f)
        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        ui.beginFrame()

        // ---- scrim over the frozen run
        ui.batchDraw { s ->
            s.color = DTheme.withAlpha(DTheme.SCRIM, 0.92f * appear)
            s.rect(0f, 0f, w, h)
        }

        // ---- the card
        val cw = DTheme.dp(320f)
        val chh = DTheme.dp(348f)
        val cx = w / 2f - cw / 2f
        val cy = h / 2f - chh / 2f + DTheme.dp(24f) * (1f - appear)
        ui.batchDraw { s ->
            s.color = DTheme.withAlpha(DTheme.INK, 0.35f * appear)
            Draw.roundRect(s, cx + DTheme.dp(3f), cy - DTheme.dp(4f), cw, chh, DTheme.dp(26f))
            s.color = DTheme.withAlpha(DTheme.CARD, appear)
            Draw.roundRect(s, cx, cy, cw, chh, DTheme.dp(26f))
        }

        // ---- header: back chip + PAUSED
        val bs = DTheme.dp(44f)
        val bx = cx + DTheme.dp(18f)
        val by = cy + chh - bs - DTheme.dp(16f)
        ui.iconChip(DTheme.CARD_ALT, bx, by, bs, "ic_back", DTheme.INK) { onResume() }
        val titleFont = DFonts.plain(DTheme.dp(24f), DTheme.INK, bold = true)
        val pausedW = DFonts.width(titleFont, "PAUSED")
        ui.text(titleFont, "PAUSED", bx + bs + DTheme.dp(12f) + pausedW / 2f, by + bs / 2f)

        // ---- the three big buttons
        val bw = cw - DTheme.dp(48f)
        val bh = DTheme.dp(50f)
        val bxx = cx + DTheme.dp(24f)
        var yy = by - DTheme.dp(22f) - bh
        ui.button("RESUME", DTheme.PLAY, bxx, yy, bw, bh) { onResume() }
        yy -= bh + DTheme.dp(12f)
        ui.button("RESTART", DTheme.SKY, bxx, yy, bw, bh) { onRestart() }
        yy -= bh + DTheme.dp(12f)
        ui.button("MENU", DTheme.LAVENDER, bxx, yy, bw, bh) { onMenu() }

        // ---- the sound row
        val rowY = yy - DTheme.dp(56f)
        val tile = DTheme.dp(42f)
        val tx = bxx
        ui.iconChip(DTheme.SKY, tx, rowY, tile, if (Settings.soundEnabled) "ic_sound_on" else "ic_sound_off", DTheme.WHITE) { Settings.setSoundEnabled(!Settings.soundEnabled) }
        val labelFont = DFonts.plain(DTheme.dp(16f), DTheme.INK, bold = true)
        ui.textLeft(labelFont, "SOUND", tx + tile + DTheme.dp(14f), rowY + tile / 2f)
        ui.toggle(
            bxx + bw - DTheme.dp(56f), rowY + (tile - DTheme.dp(28f)) / 2f,
            DTheme.dp(56f), DTheme.dp(28f), Settings.soundEnabled, DTheme.SKY,
        ) { Settings.setSoundEnabled(!Settings.soundEnabled) }

        ui.endFrame()
    }

    /** Arrows walk the buttons, Esc/P resumes, Enter presses the focused one. */
    fun keyDown(keycode: Int): Boolean {
        return when (keycode) {
            Input.Keys.ESCAPE, Input.Keys.P -> { onResume(); true }
            Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.UP, Input.Keys.DOWN,
            Input.Keys.A, Input.Keys.D, Input.Keys.W, Input.Keys.S,
            -> { ui.moveFocus(false); true }

            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE ->
                if (ui.activateFocused()) true else { onResume(); true }

            else -> false
        }
    }
}

package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.data.Settings

/**
 * The settings page, the desktop take on the Android `SettingsActivity`:
 * the pastel page gradient, a card with one row per option — sound,
 * volume, multi-swipe and the desktop-only mouse-drag switch — and the
 * back chip up top. Every change persists immediately through the core
 * settings / desktop stores.
 */
class SettingsScreen(
    private val ui: DUi,
    private val onBack: () -> Unit,
) {
    private var entrance = 0f

    fun render(dt: Float) {
        entrance += dt
        val appear = (entrance / 0.2f).coerceIn(0f, 1f)
        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        val ox = DTheme.offsetX()
        val oy = DTheme.offsetY()
        ui.beginFrame()

        // ---- the pastel page: the Android bokeh backdrop (gradient + soft candy blobs)
        ui.batchDraw { s -> Draw.pageBackdrop(s, w, h) }

        // ---- back chip (top-left)
        val bs = DTheme.dp(46f)
        val bx = ox + DTheme.dp(14f)
        val by = h - bs - DTheme.dp(14f)
        ui.iconChip(DTheme.CARD, bx, by, bs, "ic_back", DTheme.INK) { onBack() }

        // ---- the title
        val titleFont = DFonts.plain(DTheme.dp(26f), DTheme.INK, bold = true)
        val settingsW = DFonts.width(titleFont, "SETTINGS")
        ui.text(titleFont, "SETTINGS", bx + bs + DTheme.dp(12f) + settingsW / 2f, by + bs / 2f)

        // ---- the card
        val cw = DTheme.dp(352f)
        val chh = DTheme.dp(430f)
        val cx = ox + DTheme.dp(225f) - cw / 2f
        val cyTop = h - DTheme.dp(116f)
        val cy = cyTop - chh
        ui.batchDraw { s ->
            s.color = DTheme.withAlpha(DTheme.INK, 0.10f)
            Draw.roundRect(s, cx + DTheme.dp(2f), cy - DTheme.dp(3f), cw, chh, DTheme.dp(26f))
            s.color = DTheme.withAlpha(DTheme.CARD, appear)
            Draw.roundRect(s, cx, cy, cw, chh, DTheme.dp(26f))
        }

        val rowH = DTheme.dp(86f)
        var rowTop = cyTop - DTheme.dp(26f)
        val rowX = cx + DTheme.dp(22f)
        val rowW = cw - DTheme.dp(44f)
        val labelFont = DFonts.plain(DTheme.dp(17f), DTheme.INK, bold = true)
        val hintFont = DFonts.plain(DTheme.dp(11f), DTheme.MUTED)

        fun divider() {
            ui.batchDraw { s ->
                s.color = DTheme.withAlpha(DTheme.INK, 0.07f)
                s.rect(rowX + DTheme.dp(60f), rowTop - rowH + DTheme.dp(rowH - 6f) - DTheme.dp(0f), rowW - DTheme.dp(60f), DTheme.dp(1.2f))
            }
        }

        // ---- SOUND
        run {
            val tile = DTheme.dp(46f)
            val ty = rowTop - rowH + DTheme.dp(20f)
            ui.iconChip(DTheme.SKY, rowX, ty, tile, if (Settings.soundEnabled) "ic_sound_on" else "ic_sound_off", DTheme.WHITE) { Settings.setSoundEnabled(!Settings.soundEnabled) }
            ui.textLeft(labelFont, "SOUND", rowX + tile + DTheme.dp(16f), ty + tile / 2f)
            ui.textLeft(hintFont, if (Settings.soundEnabled) "ON" else "OFF", rowX + tile + DTheme.dp(16f), ty - DTheme.dp(2f))
            ui.toggle(
                rowX + rowW - DTheme.dp(58f), ty + (tile - DTheme.dp(30f)) / 2f,
                DTheme.dp(58f), DTheme.dp(30f), Settings.soundEnabled, DTheme.SKY,
            ) { Settings.setSoundEnabled(!Settings.soundEnabled) }
            divider()
            rowTop -= rowH
        }

        // ---- VOLUME
        run {
            val labelY = rowTop - DTheme.dp(30f)
            ui.textLeft(labelFont, "VOLUME", rowX + DTheme.dp(4f), labelY)
            ui.textLeft(hintFont, "${Settings.volume} / ${Settings.VOLUME_STEPS}", rowX + DTheme.dp(4f), labelY - DTheme.dp(22f))
            ui.steps(
                rowX + DTheme.dp(4f), rowTop - rowH + DTheme.dp(26f),
                rowW - DTheme.dp(8f), DTheme.dp(26f),
                Settings.volume, Settings.VOLUME_STEPS, DTheme.GOLD,
            ) { Settings.setVolume(it) }
            divider()
            rowTop -= rowH
        }

        // ---- MULTI-SWIPE
        run {
            val tile = DTheme.dp(46f)
            val ty = rowTop - rowH + DTheme.dp(20f)
            ui.iconChip(DTheme.CYAN, rowX, ty, tile, "ic_multiswipe", DTheme.WHITE) { Settings.setMultiSwipe(!Settings.multiSwipe) }
            ui.textLeft(labelFont, "MULTI-SWIPE", rowX + tile + DTheme.dp(16f), ty + tile / 2f)
            ui.textLeft(hintFont, "TWO LANES PER SWIPE", rowX + tile + DTheme.dp(16f), ty - DTheme.dp(2f))
            ui.toggle(
                rowX + rowW - DTheme.dp(58f), ty + (tile - DTheme.dp(30f)) / 2f,
                DTheme.dp(58f), DTheme.dp(30f), Settings.multiSwipe, DTheme.CYAN,
            ) { Settings.setMultiSwipe(!Settings.multiSwipe) }
            divider()
            rowTop -= rowH
        }

        // ---- MOUSE DRAG (the desktop gesture option)
        run {
            val tile = DTheme.dp(46f)
            val ty = rowTop - rowH + DTheme.dp(20f)
            ui.chip(DTheme.GRAPE, rowX, ty, tile, { s ->
                Draw.mouseDrag(s, rowX + tile / 2f, ty + tile / 2f, DTheme.dp(24f), DTheme.WHITE)
            }) { DesktopSettings.setMouseDrag(!DesktopSettings.mouseDrag) }
            ui.textLeft(labelFont, "MOUSE DRAG", rowX + tile + DTheme.dp(16f), ty + tile / 2f)
            ui.textLeft(hintFont, "SWIPE WITH THE MOUSE", rowX + tile + DTheme.dp(16f), ty - DTheme.dp(2f))
            ui.toggle(
                rowX + rowW - DTheme.dp(58f), ty + (tile - DTheme.dp(30f)) / 2f,
                DTheme.dp(58f), DTheme.dp(30f), DesktopSettings.mouseDrag, DTheme.GRAPE,
            ) { DesktopSettings.setMouseDrag(!DesktopSettings.mouseDrag) }
        }
        ui.endFrame()
    }

    /** Arrows walk the rows, Esc goes back, Enter presses the focused control. */
    fun keyDown(keycode: Int): Boolean {
        return when (keycode) {
            Input.Keys.ESCAPE, Input.Keys.BACKSPACE, Input.Keys.P -> { onBack(); true }
            Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.UP, Input.Keys.DOWN,
            Input.Keys.A, Input.Keys.D, Input.Keys.W, Input.Keys.S,
            -> { ui.moveFocus(keycode == Input.Keys.LEFT || keycode == Input.Keys.A || keycode == Input.Keys.UP || keycode == Input.Keys.W); true }

            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE ->
                ui.activateFocused()

            else -> false
        }
    }
}

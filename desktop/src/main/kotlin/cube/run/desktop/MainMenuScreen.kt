package cube.run.desktop

import com.badlogic.gdx.Input
import com.badlogic.gdx.math.MathUtils
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.data.Progress
import cube.run.data.Scores
import kotlin.math.min
import kotlin.math.sin

/**
 * The home screen, ported from the Android `HomeLayout`: the bouncing
 * CUBE / RUN stage title (RUN in record yellow), the coin bank and bubble
 * stock pills up top, the best-score row under the logo, a breathing
 * TAP TO START prompt and the chip row: settings bottom-left, and
 * achievements, wardrobe and shop bottom-right (like the Android home).
 * The bank and bubble pills open the shop. The GL scene behind it is the
 * menu idle — the cube waiting on the road.
 */
class MainMenuScreen(
    private val ui: DUi,
    private val onStart: () -> Unit,
    private val onSettings: () -> Unit,
    private val onShop: () -> Unit,
    private val onWardrobe: () -> Unit,
    private val onAchievements: () -> Unit,
) {
    private var t = 0f
    private var entrance = 0f

    fun render(dt: Float) {
        t += dt
        entrance = min(1f, entrance + dt / 0.45f)
        val ox = DTheme.offsetX()
        val oy = DTheme.offsetY()
        ui.beginFrame()

        // ---- the wallet pills (top corners)
        val bank = "${Progress.coins}"
        val bankH = DTheme.dp(30f)
        val bankW = ui.pillWidth(bank, bankH, icon = true)
        val bankX = ox + DTheme.dp(450f) - bankW - DTheme.dp(14f)
        val bankY = oy + DTheme.dp(746f)
        ui.tap(bankX, bankY, bankW, bankH) { onShop() }
        ui.pill(bank, bankX, bankY, bankH, DTheme.CARD, DTheme.INK) { s ->
            Draw.coin(s, bankX + DTheme.dp(9f) + bankH * 0.33f, bankY + bankH / 2f, bankH * 0.33f)
        }
        if (Progress.bubbles > 0) {
            val bub = "×${Progress.bubbles}"
            val bw = ui.pillWidth(bub, bankH, icon = true)
            val bx = ox + DTheme.dp(14f)
            ui.tap(bx, bankY, bw, bankH) { onShop() }
            ui.pill(bub, bx, bankY, bankH, DTheme.withAlpha(DTheme.CYAN, 0.32f), DTheme.INK) { s ->
                Draw.bubble(s, bx + DTheme.dp(9f) + bankH * 0.33f, bankY + bankH / 2f, bankH * 0.33f)
            }
        }

        // ---- the title: every letter bobs and tilts on its own 2.4 s loop
        val pop = easeOutBack(entrance)
        val titleY = oy + DTheme.dp(496f) + DTheme.dp(12f) * (1f - entrance)
        rippleLine("CUBE", DTheme.WHITE, ox + DTheme.dp(225f), titleY, phaseBase = 0f, scale = pop)
        rippleLine("RUN", DTheme.YELLOW, ox + DTheme.dp(225f), titleY - DTheme.dp(44f), phaseBase = 4f, scale = pop)

        // ---- the best row (only once there is a best)
        val best = Scores.best(DesktopSession.SCORE_ID)
        if (best > 0 && entrance > 0.6f) {
            val numFont = DFonts.stage(DTheme.dp(30f), DTheme.dp(5f), DTheme.WHITE)
            val numW = DFonts.width(numFont, "$best")
            val tw = DTheme.dp(38f) + DTheme.dp(8f) + numW
            val tx = ox + DTheme.dp(225f) - tw / 2f
            val ty = titleY - DTheme.dp(104f)
            ui.batchDraw { s ->
                Draw.trophy(s, tx + DTheme.dp(19f), ty + DTheme.dp(19f), DTheme.dp(38f), DTheme.YELLOW, DTheme.INK)
            }
            ui.text(numFont, "$best", tx + DTheme.dp(46f) + numW / 2f, ty + DTheme.dp(19f))
        }

        // ---- the breathing prompt
        if (entrance >= 1f) {
            val font = DFonts.stage(DTheme.dp(22f), DTheme.dp(3.5f))
            val breathe = 0.775f + 0.225f * sin(t * MathUtils.PI2 / 0.75f)
            ui.scaledText(font, "TAP TO START", ox + DTheme.dp(225f), oy + DTheme.dp(256f), breathe)
        }

        // ---- the settings chip (bottom-left corner)
        val ss = DTheme.dp(56f)
        val sx = ox + DTheme.dp(14f)
        val sy = oy + DTheme.dp(14f)
        ui.chip(DTheme.SETTINGS_BLUE, sx, sy, ss, { s ->
            Draw.gear(s, sx + ss / 2f, sy + ss / 2f, DTheme.dp(14f), DTheme.INK, DTheme.SETTINGS_BLUE)
        }) { onSettings() }

        // ---- the right chips: achievements, wardrobe, shop (like the Android home)
        val cs = DTheme.dp(56f)
        val cy = oy + DTheme.dp(14f)
        val shopX = ox + DTheme.dp(450f) - cs - DTheme.dp(14f)
        ui.chip(DTheme.GOLD, shopX, cy, cs, { s ->
            Draw.coin(s, shopX + cs / 2f, cy + cs / 2f, DTheme.dp(13f))
        }) { onShop() }
        val wardrobeX = shopX - cs - DTheme.dp(10f)
        ui.chip(DTheme.GRAPE, wardrobeX, cy, cs, { s ->
            Draw.box(s, wardrobeX + cs / 2f - DTheme.dp(12f), cy + cs / 2f - DTheme.dp(12f), DTheme.dp(24f), DTheme.WHITE)
        }) { onWardrobe() }
        if (Progress.achievementsUnlocked) {
            val achX = wardrobeX - cs - DTheme.dp(10f)
            ui.chip(DTheme.ORANGE, achX, cy, cs, { s ->
                Draw.trophy(s, achX + cs / 2f, cy + cs / 2f, DTheme.dp(28f), DTheme.WHITE, DTheme.ORANGE)
            }) { onAchievements() }
        }

        // ---- anywhere else starts the run (registered last: chips win)
        ui.fullscreen { onStart() }
        ui.endFrame()
    }

    /** One line of the title with per-letter bob, tilt and the shared ripple phase. */
    private fun rippleLine(line: String, color: com.badlogic.gdx.graphics.Color, cx: Float, cy: Float, phaseBase: Float, scale: Float) {
        val font = DFonts.stage(DTheme.dp(62f), DTheme.dp(7f), color)
        val gap = -DTheme.dp(6f)
        val widths = line.map { DFonts.width(font, it.toString()) }
        val total = widths.sum() + gap * (line.length - 1)
        var x = cx - total / 2f
        val phase = (t % 2.4f) / 2.4f * MathUtils.PI2
        line.forEachIndexed { i, ch ->
            val bob = sin(phase + (phaseBase + i) * 0.75f) * DTheme.dp(4f)
            val tilt = sin(phase + (phaseBase + i) * 0.9f + 1.2f) * 3.5f - 4f
            ui.glyph(font, ch.toString(), x + widths[i] / 2f, cy + bob, tilt, scale)
            x += widths[i] + gap
        }
    }

    private fun easeOutBack(x: Float): Float {
        val c = 1.70158f
        val p = x - 1f
        return 0.55f + 0.45f * (1f + (c + 1f) * p * p * p + c * p * p)
    }

    /** Arrows walk the focus, Enter starts (or presses the focused chip). */
    fun keyDown(keycode: Int): Boolean {
        return when (keycode) {
            Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.UP, Input.Keys.DOWN,
            Input.Keys.A, Input.Keys.D, Input.Keys.W, Input.Keys.S,
            -> { ui.moveFocus(false); true }

            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE ->
                if (ui.activateFocused()) true else { onStart(); true }

            else -> false
        }
    }
}

package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.math.MathUtils
import cube.run.core.SoundFx
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.core.Stage
import cube.run.data.Progress
import cube.run.data.Shards
import cube.run.data.Wardrobe
import kotlin.math.min
import kotlin.math.sin

/**
 * The results flow over the 3D result stage (the cube posed on the sunburst,
 * driven by `Stage.mode = RESULT`): NEW RECORD! when earned, the score
 * counting up big, then one glass card with the five rating stars slamming
 * in one by one, the run's coins and boxes, and the play-again / menu
 * buttons. A tap (or any key) skips the count-up. With mystery boxes in
 * the run, OPEN GIFTS starts the Android gift sequence: the engine's 3D
 * gift stage drops the box in, taps rattle it open, the reward pops up
 * as a card, the next tap brings the next box — and after the last one
 * the flow leaves to the menu, exactly like the Android RunOverFlow.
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

    // ---- the mystery-box phase (the 3D gift stage owns the opening)
    private var phase = RESULTS
    private var boxesLeft = 0
    private var boxBusy = false
    private var rewardReady = false
    private var rewardShownSeq = 0
    private var rewardAt = 0f

    fun enter() {
        t = 0f
        counting = true
        starsPlayed = 0
        phase = RESULTS
        boxesLeft = 0
        boxBusy = false
        rewardReady = false
        rewardShownSeq = session.rewardSeq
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

    /** The dev script drives the gift flow without input. */
    fun debugOpenGifts() { if (phase == RESULTS && !counting && session.runBoxes > 0) enterBoxes() }
    fun debugTap() { if (phase == BOXES) tapBox() }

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

        if (phase == BOXES) renderBoxes(w, ox, oy)

        // ---- the results column (hidden once the gift flow takes over)
        if (phase == RESULTS) {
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

            // ---- the buttons: with gifts, OPEN GIFTS sits under the card and
            // the two others share a row below it; without gifts the original pair
            val bw = DTheme.dp(240f)
            val bh = DTheme.dp(52f)
            val bxx = ox + DTheme.dp(225f) - bw / 2f
            if (session.runBoxes > 0) {
                ui.button("OPEN GIFTS", DTheme.GOLD, bxx, oy + DTheme.dp(164f), bw, bh) { enterBoxes() }
                val halfW = (bw - DTheme.dp(10f)) / 2f
                ui.button("PLAY AGAIN", DTheme.PLAY, bxx, oy + DTheme.dp(102f), halfW, bh) { onPlayAgain() }
                ui.button("MENU", DTheme.LAVENDER, bxx + halfW + DTheme.dp(10f), oy + DTheme.dp(102f), halfW, bh) { onMenu() }
            } else {
                ui.button("PLAY AGAIN", DTheme.PLAY, bxx, oy + DTheme.dp(150f), bw, bh) { onPlayAgain() }
                ui.button("MENU", DTheme.LAVENDER, bxx, oy + DTheme.dp(88f), bw, bh) { onMenu() }
            }
        }

        }

        // a tap anywhere skips the count (registered LAST: the buttons win)
        ui.fullscreen { if (counting) finishCount() else if (phase == BOXES) tapBox() }
        ui.endFrame()
    }

    // ------------------------------------------------------- the gift phase

    /** The results card hands over to the engine's gift stage. */
    private fun enterBoxes() {
        phase = BOXES
        boxesLeft = session.runBoxes
        boxBusy = false
        rewardReady = false
        rewardShownSeq = session.rewardSeq
        rewardAt = 0f
        counting = false
        Stage.mode = Stage.BOX
        Stage.openRequests.set(0)
        Stage.skipBoxRequests.set(0)
    }

    /** A tap opens the next box; once the last one is open, a tap moves on. */
    private fun tapBox() {
        if (boxBusy) {
            Stage.skipBoxRequests.incrementAndGet()
            return
        }
        if (boxesLeft <= 0) { onMenu(); return }
        boxBusy = true
        rewardReady = false
        boxesLeft--
        Stage.openRequests.incrementAndGet()
    }

    /** The box phase overlay: heading, the rack, the reward card, the hint. */
    private fun renderBoxes(w: Float, ox: Float, oy: Float) {
        // the reward the 3D stage just delivered
        if (session.rewardSeq != rewardShownSeq) {
            rewardShownSeq = session.rewardSeq
            rewardReady = true
            boxBusy = false
            rewardAt = t
        }

        // ---- the heading and the box rack (opened ones dim), top-centred
        val headFont = DFonts.stage(DTheme.dp(28f), DTheme.dp(4f), DTheme.LAVENDER)
        val total = session.runBoxes
        val head = if (total == 1) "MYSTERY BOX" else "$total MYSTERY BOXES"
        ui.text(headFont, head, w / 2f, Gdx.graphics.height - DTheme.dp(40f))
        val rackY = Gdx.graphics.height - DTheme.dp(76f)
        val iconW = DTheme.dp(30f)
        val rackW = total * iconW + (total - 1) * DTheme.dp(6f)
        var rx = w / 2f - rackW / 2f + iconW / 2f
        for (i in 0 until total) {
            val opened = i >= boxesLeft + (if (rewardReady || boxBusy) 1 else 0)
            val alpha = if (opened) 0.3f else 1f
            ui.batchDraw { s ->
                Draw.box(s, rx - iconW / 2f, rackY - iconW / 2f, iconW * 0.8f, DTheme.withAlpha(DTheme.BOX, alpha))
            }
            rx += iconW + DTheme.dp(6f)
        }

        // ---- the reward card, popped in once the stage delivered
        if (rewardReady) {
            val cardW = minOf(DTheme.dp(320f), w - DTheme.dp(40f))
            val cardH = DTheme.dp(112f)
            val cardX = w / 2f - cardW / 2f
            val cardY = oy + DTheme.dp(120f)
            val pop = min(1f, (t - rewardAt) / 0.18f)
            val scale = 0.7f + 0.3f * pop
            ui.batchDraw { s ->
                s.color = DTheme.withAlpha(DTheme.INK, 26f / 255f * pop)
                Draw.roundRect(s, cardX, cardY - DTheme.dp(4f), cardW, cardH + DTheme.dp(4f), DTheme.dp(26f))
                s.color = DTheme.withAlpha(DTheme.CARD, pop)
                Draw.roundRect(s, cardX, cardY, cardW, cardH, DTheme.dp(26f))
            }
            val kind = session.rewardKind
            val amount = session.rewardAmount
            val subFont = DFonts.plain(DTheme.dp(12f), DTheme.MUTED, bold = true)
            val bigFont = DFonts.plain(DTheme.dp(if (kind == Progress.BoxReward.COINS && amount >= 100) 44f else 34f), DTheme.INK, bold = true)
            var subY = cardY + cardH - DTheme.dp(26f)
            when (kind) {
                Progress.BoxReward.SKIN -> {
                    ui.text(DFonts.plain(DTheme.dp(12f), DTheme.darken(DTheme.PINK, 0.35f), bold = true),
                        "NEW ${Wardrobe.label(session.rewardCat).uppercase()}!", w / 2f, subY)
                    ui.text(bigFont, Wardrobe.name(session.rewardCat, session.rewardId).uppercase(), w / 2f, cardY + DTheme.dp(48f))
                }
                Progress.BoxReward.SHARDS -> {
                    val k = Shards.get(session.rewardId)
                    val col = DTheme.darken(DTheme.hsv(k.hue, 0.7f, 0.9f), 0.45f)
                    ui.text(DFonts.plain(DTheme.dp(12f), col, bold = true), k.name.uppercase(), w / 2f, subY)
                    // a shard diamond before the amount
                    val shardCol = DTheme.hsv(k.hue, 0.75f, 1f)
                    val amt = "+$amount"
                    val aw = DFonts.width(bigFont, amt)
                    ui.batchDraw { s ->
                        s.color = shardCol
                        val dcy = cardY + DTheme.dp(46f)
                        val dr = DTheme.dp(10f)
                        s.triangle(w / 2f - aw / 2f - DTheme.dp(26f) + dr, dcy, w / 2f - aw / 2f - DTheme.dp(26f) - dr, dcy, w / 2f - aw / 2f - DTheme.dp(26f), dcy + dr)
                        s.triangle(w / 2f - aw / 2f - DTheme.dp(26f) + dr, dcy, w / 2f - aw / 2f - DTheme.dp(26f), dcy - dr, w / 2f - aw / 2f - DTheme.dp(26f) - dr, dcy)
                        s.triangle(w / 2f - aw / 2f - DTheme.dp(26f), dcy + dr, w / 2f - aw / 2f - DTheme.dp(26f) - dr, dcy, w / 2f - aw / 2f - DTheme.dp(26f), dcy - dr)
                    }
                    ui.text(bigFont, amt, w / 2f, cardY + DTheme.dp(48f))
                }
                Progress.BoxReward.BUBBLE -> {
                    ui.text(DFonts.plain(DTheme.dp(12f), DTheme.darken(DTheme.CYAN, 0.5f), bold = true), "BUBBLE SHIELD", w / 2f, subY)
                    ui.text(bigFont, "+$amount", w / 2f, cardY + DTheme.dp(46f))
                }
                else -> { // coins
                    val amt = "+$amount"
                    val aw = DFonts.width(bigFont, amt)
                    ui.batchDraw { s -> Draw.coin(s, w / 2f - aw / 2f - DTheme.dp(26f), cardY + DTheme.dp(40f), DTheme.dp(12f)) }
                    ui.text(bigFont, amt, w / 2f + DTheme.dp(8f), cardY + DTheme.dp(46f))
                }
            }
            subY = 0f // (the sub font is used per-kind above)
        }

        // ---- the footer hint, like the Android wording at each step
        val hintFont = DFonts.plain(DTheme.dp(14f), DTheme.withAlpha(DTheme.WHITE, 0.86f), bold = true)
        val breathe = 0.5f + 0.5f * sin(t * MathUtils.PI2 / 0.9f)
        val hint = when {
            boxBusy -> "TAP TO SKIP"
            rewardReady && boxesLeft > 0 -> "TAP FOR THE NEXT BOX"
            rewardReady -> "TAP FOR THE MENU"
            else -> "TAP TO OPEN"
        }
        val scale = if (boxBusy || rewardReady) 1f else 0.84f + 0.16f * breathe
        ui.scaledText(hintFont, hint, w / 2f, oy + DTheme.dp(48f), scale)
    }

    /** Any key skips the count; after that, arrows + Enter drive the buttons. */
    fun keyDown(keycode: Int): Boolean {
        if (phase == BOXES) {
            if (keycode == Input.Keys.ESCAPE || keycode == Input.Keys.BACKSPACE) { onMenu(); return true }
            tapBox()
            return true
        }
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
        const val RESULTS = 0
        const val BOXES = 1
        const val COUNT_END = 1.3f
        const val STAR_BASE = COUNT_END + 0.25f
    }
}

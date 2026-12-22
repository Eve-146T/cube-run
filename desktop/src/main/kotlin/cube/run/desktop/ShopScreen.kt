package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.DCandy
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.data.Progress

/**
 * The shop — the Android `ShopView`/`ShopCards` as a desktop page: the
 * engine's showroom strip up top (your cube on the grape sky, purchase
 * demos, the mystery box dropping in beside it), and the butter sheet
 * below with the cards — mystery box, consumables, power-up levels,
 * perks, the trophy room and, late in the game, the void. Every purchase
 * goes through [Progress] and plays where it belongs: on the cube
 * ([Stage.demoRequests]), into the box reveal, or down the void.
 */
class ShopScreen(
    private val ui: DUi,
    private val onBack: () -> Unit,
    private val onOpenAchievements: () -> Unit,
) {
    private var entrance = 0f
    private var scroll = 0f
    private var pendingBox: Progress.BoxReward? = null
    private var revealed: Progress.BoxReward? = null
    private var openedCount = 0
    /** Void double-click arm: the first tap asks "SURE?" for two seconds. */
    private var voidArmed = 0f
    /** Where the bank pill sits, for the void's coin origin (0..1 from top-left). */
    private var bankCx = 0.9f
    private var bankCy = 0.06f

    /** The butter backdrop and the shop card lip, from the Android palette. */
    private val butter = Color(0xFFFFD98A.toInt())
    private val lip = DTheme.darken(DTheme.mix(DTheme.WHITE, butter, 0.32f), 0.06f)

    fun enter() {
        entrance = 0f
        scroll = 0f
        voidArmed = 0f
        pendingBox = null
        revealed = null
        openedCount = Stage.shopGiftOpened.get()
        Stage.shopProgress = 0f
        Stage.mode = Stage.SHOP
    }

    fun leave() {
        Stage.mode = Stage.NONE
        Stage.shopProgress = 0f
        Stage.shopGift = null
    }

    // ------------------------------------------------------------- rows

    /** One list row: its height in dp and how to draw it at a screen y. */
    private class Row(val h: Float, val draw: (yTop: Float) -> Unit)

    private fun fmt(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else "%.1f".format(v)

    private fun upgradeValue(u: Progress.Upgrade, lvl: Int): String = when (u) {
        Progress.FASTERSTART -> "${5 + lvl} taps"
        Progress.FASTBUBBLES -> "${fmt(u.duration(lvl))}s"
        Progress.COINVALUE -> "×${fmt(u.duration(lvl))}"
        Progress.PORTALS -> "every ${110 - 14 * lvl} rows"
        else -> "${fmt(u.duration(lvl))}s"
    }

    private fun demoOf(u: Progress.Upgrade): Int = when (u) {
        Progress.BUBBLE -> Stage.DEMO_BUBBLE
        Progress.MAGNET -> Stage.DEMO_MAGNET
        Progress.MULT -> Stage.DEMO_MULT
        Progress.JET -> Stage.DEMO_JET
        Progress.FASTBUBBLES -> Stage.DEMO_FASTBUBBLES
        Progress.COINVALUE -> Stage.DEMO_COINS
        Progress.PORTALS -> Stage.DEMO_PORTAL
        else -> Stage.DEMO_LUCKY
    }

    private fun rows(): List<Row> {
        val list = ArrayList<Row>()
        val nameF = DFonts.plain(DTheme.dp(17f), DTheme.INK, bold = true)
        val subF = DFonts.plain(DTheme.dp(13f), DTheme.INK_SOFT)

        // ---- the mystery box: a deep grape card
        list += Row(96f) { y ->
            mysteryCard(y)
        }
        list += Row(30f) { y -> heading("CONSUMABLES", y) }

        // ---- stock cards: bubbles and second winds
        list += Row(140f) { y ->
            stockCard(y, "BUBBLE SHIELD", Progress.bubbles, 5, DTheme.GRAPE) { DCandy.bubblesStock() }
            buyRow(y, Progress.bubbles, 5, Progress.BUBBLE_PRICE, Stage.DEMO_BUBBLE) { Progress.buyBubble() }
        }
        list += Row(140f) { y ->
            stockCard(y, "SECOND WIND", Progress.revives, 3, DTheme.PINK) { DCandy.secondWind() }
            val price = if (Progress.revives >= Progress.MAX_REVIVES) null else Progress.REVIVE_PRICE
            buyRow(y, Progress.revives, 3, price, Stage.DEMO_REVIVE) { Progress.buyRevive() }
        }
        list += Row(30f) { y -> heading("POWER-UPS", y) }
        for (u in Progress.upgrades) list += Row(140f) { y -> upgradeCard(y, u, nameF, subF) }
        list += Row(30f) { y -> heading("PERKS", y) }
        for (u in Progress.perks) list += Row(140f) { y -> perkCard(y, u, nameF, subF) }

        // ---- the trophy room
        list += Row(96f) { y -> achievementsCard(y) }

        // ---- the void, once a lifetime of coins shows it
        if (Progress.voidAvailable) list += Row(140f) { y -> voidCard(y) }
        return list
    }

    // ------------------------------------------------------------- render

    fun render(dt: Float) {
        entrance += dt
        Stage.shopProgress = (entrance / 0.35f).coerceIn(0f, 1f)
        if (voidArmed > 0f) voidArmed -= dt

        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        val ox = DTheme.offsetX()

        // the showroom strip frames where the engine aims the camera
        val cubeCenter = 171f * Gdx.graphics.density
        val stripTop = (cubeCenter - DTheme.dp(60f)).coerceAtLeast(DTheme.dp(56f))
        val stripBottom = (cubeCenter + DTheme.dp(78f)).coerceAtMost(h - DTheme.dp(240f)).coerceAtLeast(stripTop + DTheme.dp(40f))
        val sheetTopY = h - stripBottom
        val voidShow = Stage.voidClock >= 0f

        ui.beginFrame()

        // ---- top row: back chip, title, coin bank
        val bs = DTheme.dp(44f)
        val bx = ox + DTheme.dp(14f)
        val by = h - bs - DTheme.dp(14f)
        ui.iconChip(DTheme.CARD, bx, by, bs, "ic_back", DTheme.INK) { onBack() }
        val titleFont = DFonts.stage(DTheme.dp(22f), DTheme.dp(3.5f))
        val shopTitleW = DFonts.width(titleFont, "SHOP")
        ui.text(titleFont, "SHOP", bx + bs + DTheme.dp(12f) + shopTitleW / 2f, by + bs / 2f)
        val bank = DUi.number(Progress.coins)
        val bankH = DTheme.dp(30f)
        val bankW = ui.pillWidth(bank, bankH, icon = true)
        val bankX = w - bankW - DTheme.dp(14f)
        val bankY = h - bankH - DTheme.dp(21f)
        ui.pill(bank, bankX, bankY, bankH, DTheme.CARD, DTheme.INK) { s ->
            Draw.coin(s, bankX + DTheme.dp(9f) + bankH * 0.33f, bankY + bankH / 2f, bankH * 0.33f)
        }
        bankCx = (bankX + bankW / 2f) / w
        bankCy = (h - bankY - bankH / 2f) / h

        if (voidShow) {
            // the void has the stage: a tap sends it home
            ui.tap(0f, 0f, w, sheetTopY) { Stage.voidSkips.incrementAndGet() }
            ui.endFrame()
            return
        }

        // ---- the sheet: butter backdrop with rounded top corners
        ui.batchDraw { s ->
            s.color = butter
            Draw.roundRect(s, -DTheme.dp(30f), -DTheme.dp(40f), w + DTheme.dp(60f), sheetTopY + DTheme.dp(40f), DTheme.dp(30f))
        }

        // ---- the scrolled cards, clipped to the sheet
        val cardX = (w - cardW()).coerceAtLeast(DTheme.dp(8f)) / 2f
        val theRows = rows()
        val contentH = theRows.sumOf { it.h.toDouble() }.toFloat() * DTheme.scale + DTheme.dp(24f)
        val viewH = sheetTopY
        scroll = scroll.coerceIn(0f, (contentH - viewH).coerceAtLeast(0f))

        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST)
        Gdx.gl.glScissor(0, 0, w.toInt(), sheetTopY.toInt())
        var p = -scroll
        for (row in theRows) {
            val rh = DTheme.dp(row.h)
            val yTop = sheetTopY - p
            if (yTop >= -DTheme.dp(2f) && yTop - rh <= sheetTopY + DTheme.dp(4f)) row.draw(yTop)
            p += rh
        }
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST)

        // ---- the gift reveal pill, once the showroom box has burst
        if (Stage.shopGiftOpened.get() != openedCount) {
            openedCount = Stage.shopGiftOpened.get()
            revealed = pendingBox
            pendingBox = null
        }
        val gift = revealed
        if (gift != null) {
            giftPill(gift, w / 2f, h - (stripTop + stripBottom) / 2f)
            // a tap in the strip sends the prize into the cube
            ui.tap(0f, h - stripBottom, w, stripBottom - stripTop) {
                Stage.shopGiftSkips.incrementAndGet()
                revealed = null
            }
        }
        ui.endFrame()
    }

    // ------------------------------------------------------------- cards

    private fun cardW(): Float = (Gdx.graphics.width - DTheme.dp(28f)).coerceAtMost(DTheme.dp(420f))

    /** The white card slab with its solid lip. */
    private fun slab(yTop: Float, hDp: Float, face: Color = DTheme.CARD, radius: Float = 22f, lipColor: Color = lip): Float {
        val w = cardW()
        val x = (Gdx.graphics.width - w) / 2f
        val hh = DTheme.dp(hDp)
        ui.batchDraw { s ->
            s.color = lipColor
            Draw.roundRect(s, x, yTop - hh - DTheme.dp(4f), w, hh + DTheme.dp(4f), DTheme.dp(radius))
            s.color = face
            Draw.roundRect(s, x, yTop - hh, w, hh, DTheme.dp(radius))
        }
        return x
    }

    private fun heading(label: String, yTop: Float) {
        val f = DFonts.plain(DTheme.dp(16f), DTheme.INK, bold = true)
        ui.text(f, label, Gdx.graphics.width / 2f, yTop - DTheme.dp(15f))
    }

    /** The candy tile: the Android item picture on its original tile colour. Returns the picture centre. */
    private fun candy(x: Float, yTop: Float, tint: Color, picture: () -> Unit): Pair<Float, Float> {
        val size = DTheme.dp(54f)
        val tx = x + DTheme.dp(14f)
        ui.candyTile(tx, yTop, size, tint, picture)
        return tx + size / 2f to yTop - DTheme.dp(14f) - size / 2f
    }

    /** The 2× tile: its picture is the fat white 2 and the yellow × themselves. */
    private fun multTile(x: Float, yTop: Float) {
        val (cx0, cy0) = candy(x, yTop, DTheme.PINK) { DCandy.sparkle(42f, 7f, 4.5f) }
        val sc = DTheme.dp(54f) * 0.86f / 48f
        fun gx(v: Float) = cx0 + (v - 24f) * sc
        fun gy(v: Float) = cy0 + (24f - v) * sc
        val f2 = DFonts.plain(40f * sc, DTheme.WHITE, bold = true)
        val fx = DFonts.plain(30f * sc, DTheme.YELLOW, bold = true)
        ui.text(f2, "2", gx(18.5f), gy(26f))
        ui.text(fx, "\u00d7", gx(37.5f), gy(26f))
    }

    private fun mysteryCard(yTop: Float) {
        val w = cardW()
        val x = slab(yTop, 96f, DTheme.darken(DTheme.GRAPE, 0.28f), radius = 22f, lipColor = DTheme.darken(DTheme.GRAPE, 0.45f))
        val qFont = DFonts.stage(DTheme.dp(34f), DTheme.dp(4f))
        ui.text(qFont, "?", x + DTheme.dp(41f), yTop - DTheme.dp(45f))
        val nameF = DFonts.plain(DTheme.dp(17f), DTheme.WHITE, bold = true)
        val subF = DFonts.plain(DTheme.dp(13f), DTheme.withAlpha(DTheme.WHITE, 0.8f))
        ui.text(nameF, "MYSTERY BOX", x + DTheme.dp(86f) + DFonts.width(nameF, "MYSTERY BOX") / 2f, yTop - DTheme.dp(58f))
        ui.text(subF, "A surprise for your cube", x + DTheme.dp(86f) + DFonts.width(subF, "A surprise for your cube") / 2f, yTop - DTheme.dp(36f))
        val price = Progress.mysteryBoxPrice
        ui.priceButton(price, x + w - DTheme.dp(14f) - DTheme.dp(112f), yTop - DTheme.dp(69f), DTheme.dp(112f), DTheme.dp(42f), price <= Progress.coins) {
            val box = Progress.buyMysteryBox()
            if (box != null) {
                SoundFx.play("tap")
                pendingBox = box
                Stage.shopGift = box
                Stage.shopGiftRequests.incrementAndGet()
            } else SoundFx.play("tap", rate = 0.6f)
        }
    }

    /** A stock card: name, ×count, the rack tile; the buy row is drawn by the caller. */
    private fun stockCard(yTop: Float, name: String, count: Int, slots: Int, tint: Color, picture: () -> Unit) {
        val x = slab(yTop, 140f)
        candy(x, yTop, tint, picture)
        val nameF = DFonts.plain(DTheme.dp(17f), DTheme.INK, bold = true)
        val subF = DFonts.plain(DTheme.dp(13f), DTheme.INK_SOFT)
        ui.text(nameF, name, x + DTheme.dp(86f) + DFonts.width(nameF, name) / 2f, yTop - DTheme.dp(50f))
        ui.text(subF, "×$count in stock", x + DTheme.dp(86f) + DFonts.width(subF, "×$count in stock") / 2f, yTop - DTheme.dp(28f))
    }

    /** The wide buy button along a card's bottom, under the tile. */
    private fun buyRow(yTop: Float, level: Int, max: Int, price: Int?, demo: Int, buy: () -> Boolean) {
        val w = cardW()
        val x = (Gdx.graphics.width - w) / 2f
        val can = price != null && price <= Progress.coins
        ui.buyBar(x + DTheme.dp(14f), yTop - DTheme.dp(122f), w - DTheme.dp(28f), DTheme.dp(42f), level, max, price, can) {
            if (buy()) {
                SoundFx.play("tap")
                if (demo != 0) Stage.demoRequests.set(demo)
            } else SoundFx.play("tap", rate = 0.6f)
        }
    }

    private fun upgradeCard(yTop: Float, u: Progress.Upgrade, nameF: com.badlogic.gdx.graphics.g2d.BitmapFont, subF: com.badlogic.gdx.graphics.g2d.BitmapFont) {
        val x = slab(yTop, 140f)
        val lvl = Progress.level(u)
        when (u) {
            Progress.BUBBLE -> candy(x, yTop, DTheme.ORANGE) { DCandy.bubbleTime() }
            Progress.MAGNET -> candy(x, yTop, DTheme.MINT) { DCandy.magnet(); DCandy.sparkle(41f, 10f, 4.5f) }
            Progress.MULT -> multTile(x, yTop)
            Progress.JET -> candy(x, yTop, DTheme.SKY) { DCandy.rocket() }
            else -> candy(x, yTop, DTheme.SKY) { DCandy.sparkle(24f, 24f, 6f) }
        }
        val name = u.name.uppercase()
        ui.text(nameF, name, x + DTheme.dp(86f) + DFonts.width(nameF, name) / 2f, yTop - DTheme.dp(50f))
        val now = upgradeValue(u, lvl)
        val next = Progress.nextPrice(u)?.let { upgradeValue(u, lvl + 1) }
        val line = if (next == null) now else "$now → $next"
        ui.text(subF, line, x + DTheme.dp(86f) + DFonts.width(subF, line) / 2f, yTop - DTheme.dp(28f))
        buyRow(yTop, lvl, u.max, Progress.nextPrice(u), demoOf(u)) { Progress.buyUpgrade(u) }
    }

    private fun perkCard(yTop: Float, u: Progress.Upgrade, nameF: com.badlogic.gdx.graphics.g2d.BitmapFont, subF: com.badlogic.gdx.graphics.g2d.BitmapFont) {
        val x = slab(yTop, 140f)
        val lvl = Progress.level(u)
        when (u) {
            Progress.FASTBUBBLES -> candy(x, yTop, DTheme.GRAPE) { DCandy.fastBubbles() }
            Progress.COINVALUE -> candy(x, yTop, DTheme.BERRY) { DCandy.coinValue() }
            Progress.PORTALS -> candy(x, yTop, DTheme.DEEP) { DCandy.portal() }
            Progress.LUCKYBOX -> candy(x, yTop, DTheme.SKY) { DCandy.clover() }
            else -> candy(x, yTop, DTheme.ORANGE) { DCandy.fasterStart() }
        }
        val name = u.name.uppercase()
        ui.text(nameF, name, x + DTheme.dp(86f) + DFonts.width(nameF, name) / 2f, yTop - DTheme.dp(50f))
        val now = upgradeValue(u, lvl)
        val next = Progress.nextPrice(u)?.let { upgradeValue(u, lvl + 1) }
        val line = if (next == null) now else "$now → $next"
        ui.text(subF, line, x + DTheme.dp(86f) + DFonts.width(subF, line) / 2f, yTop - DTheme.dp(28f))
        buyRow(yTop, lvl, u.max, Progress.nextPrice(u), demoOf(u)) { Progress.buyUpgrade(u) }
    }

    private fun achievementsCard(yTop: Float) {
        val w = cardW()
        val x = slab(yTop, 96f)
        val tSize = DTheme.dp(54f)
        ui.candyTile(x + DTheme.dp(14f), yTop, tSize, DTheme.GRAPE) { }
        ui.icon("ic_achievements", x + DTheme.dp(14f) + tSize / 2f, yTop - DTheme.dp(14f) - tSize / 2f, tSize * 0.54f, DTheme.WHITE)
        val nameF = DFonts.plain(DTheme.dp(17f), DTheme.INK, bold = true)
        val subF = DFonts.plain(DTheme.dp(13f), DTheme.INK_SOFT)
        ui.text(nameF, "TROPHY ROOM", x + DTheme.dp(86f) + DFonts.width(nameF, "TROPHY ROOM") / 2f, yTop - DTheme.dp(58f))
        ui.text(subF, "Medals, challenges, coin rewards", x + DTheme.dp(86f) + DFonts.width(subF, "Medals, challenges, coin rewards") / 2f, yTop - DTheme.dp(36f))
        if (Progress.achievementsUnlocked) {
            ui.button("OPEN", DTheme.PLAY, x + w - DTheme.dp(14f) - DTheme.dp(112f), yTop - DTheme.dp(69f), DTheme.dp(112f), DTheme.dp(42f)) { onOpenAchievements() }
        } else {
            ui.priceButton(Progress.ACHIEVEMENTS_PRICE, x + w - DTheme.dp(14f) - DTheme.dp(112f), yTop - DTheme.dp(69f), DTheme.dp(112f), DTheme.dp(42f), Progress.ACHIEVEMENTS_PRICE <= Progress.coins) {
                if (Progress.buyAchievements()) {
                    SoundFx.play("success")
                    onOpenAchievements()
                } else SoundFx.play("tap", rate = 0.6f)
            }
        }
    }

    private fun voidCard(yTop: Float) {
        val w = cardW()
        val x = slab(yTop, 140f, DTheme.INK, radius = 22f, lipColor = DTheme.darken(DTheme.INK, 0.4f))
        val (vcx, vcy) = candy(x, yTop, DTheme.darken(DTheme.INK, 0.35f)) { }
        ui.batchDraw { s -> Draw.portal(s, vcx, vcy, DTheme.dp(16f), DTheme.LAVENDER, DTheme.INK) }
        val nameF = DFonts.plain(DTheme.dp(17f), DTheme.WHITE, bold = true)
        val subF = DFonts.plain(DTheme.dp(13f), DTheme.LAVENDER)
        ui.text(nameF, "THE VOID", x + DTheme.dp(86f) + DFonts.width(nameF, "THE VOID") / 2f, yTop - DTheme.dp(50f))
        val line = Progress.voidLine.ifEmpty { "It wants your coins" }
        ui.text(subF, line.take(40), x + DTheme.dp(86f) + DFonts.width(subF, line.take(40)) / 2f, yTop - DTheme.dp(28f))
        val price = Progress.voidPrice
        val armed = voidArmed > 0f
        ui.button(if (armed) "SURE?" else DUi.number(price), if (armed) DTheme.BERRY else DTheme.LAVENDER,
            x + w - DTheme.dp(14f) - DTheme.dp(130f), yTop - DTheme.dp(122f), DTheme.dp(130f), DTheme.dp(42f)) {
            if (armed) {
                if (Progress.buyVoid()) {
                    // the coins leave the bank pill on their way down
                    Stage.voidCoinX = bankCx
                    Stage.voidCoinY = bankCy
                    Stage.voidRequests.incrementAndGet()
                    voidArmed = 0f
                }
            } else {
                voidArmed = 2f // the desktop confirm: one more tap within 2 s
            }
        }
    }

    /** What came out of the box, on a white candy pill under the prize. */
    private fun giftPill(gift: Progress.BoxReward, cx: Float, cy: Float) {
        val bigFont = DFonts.plain(DTheme.dp(20f), DTheme.INK, bold = true)
        val subFont = DFonts.plain(DTheme.dp(11f), DTheme.INK_SOFT, bold = true)
        val (big, sub, tint) = when (gift.kind) {
            Progress.BoxReward.SKIN -> Triple(cube.run.data.Wardrobe.name(gift.cat, gift.id).uppercase(), "NEW ${cube.run.data.Wardrobe.label(gift.cat)}", DTheme.PINK)
            Progress.BoxReward.BUBBLE -> Triple("+${gift.amount}", "BUBBLES", DTheme.CYAN)
            Progress.BoxReward.SHARDS -> {
                val k = cube.run.data.Shards.get(gift.id)
                Triple("+${gift.amount}", k.name.uppercase(), DTheme.hsv(k.hue, 0.7f, 0.9f))
            }
            else -> Triple("+${gift.amount}", "COINS", DTheme.GOLD)
        }
        val w = (maxOf(DFonts.width(bigFont, big), DFonts.width(subFont, sub)) + DTheme.dp(52f)).coerceAtMost(DTheme.dp(320f))
        val h = DTheme.dp(58f)
        ui.batchDraw { s ->
            s.color = DTheme.darken(tint, 0.15f)
            Draw.roundRect(s, cx - w / 2f, cy - h / 2f - DTheme.dp(4f), w, h + DTheme.dp(4f), DTheme.dp(18f))
            s.color = DTheme.CARD
            Draw.roundRect(s, cx - w / 2f, cy - h / 2f, w, h, DTheme.dp(18f))
        }
        ui.text(subFont, sub, cx, cy + h / 2f - DTheme.dp(14f))
        ui.text(bigFont, big, cx, cy - DTheme.dp(4f))
        ui.batchDraw { s ->
            when (gift.kind) {
                Progress.BoxReward.BUBBLE -> Draw.bubble(s, cx - w / 2f + DTheme.dp(19f), cy - DTheme.dp(4f), DTheme.dp(10f), tint)
                Progress.BoxReward.SHARDS -> Draw.star(s, cx - w / 2f + DTheme.dp(19f), cy - DTheme.dp(4f), DTheme.dp(10f), true, tint)
                else -> Draw.coin(s, cx - w / 2f + DTheme.dp(19f), cy - DTheme.dp(4f), DTheme.dp(10f), tint)
            }
        }
    }

    // ------------------------------------------------------------- input

    /** Up/Down (and the wheel) scroll the sheet, Enter presses the focused control, Esc leaves. */
    fun keyDown(keycode: Int): Boolean {
        return when (keycode) {
            Input.Keys.ESCAPE, Input.Keys.BACKSPACE, Input.Keys.P -> { onBack(); true }
            Input.Keys.UP, Input.Keys.W -> { scroll -= DTheme.dp(170f); true }
            Input.Keys.DOWN, Input.Keys.S -> { scroll += DTheme.dp(170f); true }
            Input.Keys.PAGE_UP -> { scroll -= DTheme.dp(400f); true }
            Input.Keys.PAGE_DOWN -> { scroll += DTheme.dp(400f); true }
            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE -> ui.activateFocused()
            else -> false
        }
    }

    fun scrolled(amount: Float): Boolean {
        scroll += amount * DTheme.dp(60f)
        return true
    }
}

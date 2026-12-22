package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import cube.run.core.SoundFx
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.data.Achievements
import cube.run.data.Progress

/**
 * The trophy room — the Android `AchievementsView` as a desktop page: the
 * medal case up top (one slot per badge colour, only claimed rewards
 * count), then the sections — rewards waiting, medal families, challenges,
 * the secrets still hidden, and the finished shelf. Claiming collects:
 * the CLAIM button pays the coins straight into the bank.
 */
class AchievementsScreen(
    private val ui: DUi,
    private val onBack: () -> Unit,
) {
    private var entrance = 0f
    private var scroll = 0f

    /** The flat candy grape of the trophy room. */
    private val backdrop = DTheme.LAVENDER
    private val lip = DTheme.darken(DTheme.mix(DTheme.WHITE, backdrop, 0.32f), 0.06f)

    private val tierColors = arrayOf(
        DTheme.hsv(28f, 0.62f, 0.80f),   // bronze
        DTheme.hsv(220f, 0.10f, 0.82f),  // silver
        DTheme.hsv(48f, 0.80f, 1f),      // gold
        DTheme.hsv(202f, 0.42f, 1f),     // diamond
    )

    fun enter() {
        entrance = 0f
        scroll = 0f
    }

    private class Row(val h: Float, val draw: (yTop: Float) -> Unit)

    private fun rows(): List<Row> {
        val everything = Achievements.snapshot()
        val secrets = everything.filter { it.definition.secret }
        val hidden = secrets.filter { it.earnedTiers == 0 }
        val states = everything.filterNot { it in hidden }
        val ready = states.filter { it.claimableTier != null }
            .sortedWith(compareBy<Achievements.Snapshot> { if (it.definition.tiered) 0 else 1 }.thenByDescending { it.claimableTier })
        val open = states.filter { !it.allClaimed && it.claimableTier == null }.sortedByDescending { it.fraction }
        val medals = open.filter { it.definition.tiered }
        val challenges = open.filterNot { it.definition.tiered }
        val done = states.filter { it.allClaimed }
        val allMedals = states.filter { it.definition.tiered }

        val list = ArrayList<Row>()
        list += Row(150f) { y -> heroCase(y, everything) }
        if (ready.isNotEmpty()) {
            list += Row(30f) { y -> heading("REWARDS WAITING", "${ready.size}", y) }
            for (s in ready) list += Row(112f) { y -> card(y, s) }
        }
        if (medals.isNotEmpty()) {
            val medalTotal = allMedals.sumOf { it.definition.thresholds.size }
            val medalWon = allMedals.sumOf { it.earnedTiers }
            list += Row(30f) { y -> heading("MEDALS", "$medalWon / $medalTotal", y) }
            for (s in medals) list += Row(112f) { y -> card(y, s) }
        }
        if (challenges.isNotEmpty()) {
            val won = challenges.count { it.earnedTiers > 0 }
            list += Row(30f) { y -> heading("CHALLENGES", "$won / ${challenges.size}", y) }
            for (s in challenges) list += Row(112f) { y -> card(y, s) }
        }
        if (hidden.isNotEmpty()) {
            list += Row(30f) { y -> heading("SECRETS", "${secrets.size - hidden.size} / ${secrets.size}", y) }
            for (i in hidden.indices) list += Row(88f) { y -> secretCard(y) }
        }
        if (done.isNotEmpty()) {
            list += Row(30f) { y -> heading("DONE", "${done.size}", y) }
            for (s in done) list += Row(64f) { y -> doneChip(y, s) }
        }
        return list
    }

    fun render(dt: Float) {
        entrance += dt
        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        val ox = DTheme.offsetX()
        ui.beginFrame()

        // ---- the flat grape backdrop
        ui.batchDraw { s ->
            s.color = backdrop
            s.rect(0f, 0f, w, h)
        }

        // ---- top row: back chip, title, coin bank
        val bs = DTheme.dp(44f)
        val bx = ox + DTheme.dp(14f)
        val by = h - bs - DTheme.dp(14f)
        ui.chip(DTheme.CARD, bx, by, bs, { s ->
            Draw.back(s, bx + bs / 2f, by + bs / 2f, DTheme.dp(16f), DTheme.INK)
        }) { onBack() }
        val titleFont = DFonts.plain(DTheme.dp(26f), DTheme.INK, bold = true)
        ui.text(titleFont, "ACHIEVEMENTS", w / 2f, by + bs / 2f)
        val bank = DUi.number(Progress.coins)
        val bankH = DTheme.dp(30f)
        val bankW = ui.pillWidth(bank, bankH, icon = true)
        val bankX = w - bankW - DTheme.dp(14f)
        val bankY = h - bankH - DTheme.dp(21f)
        ui.pill(bank, bankX, bankY, bankH, DTheme.CARD, DTheme.INK) { s ->
            Draw.coin(s, bankX + DTheme.dp(9f) + bankH * 0.33f, bankY + bankH / 2f, bankH * 0.33f)
        }

        // ---- the scrolled list, clipped below the header band
        val clipTop = h - DTheme.dp(76f)
        ui.batchDraw { s ->
            s.color = backdrop
            s.rect(0f, 0f, w, clipTop + DTheme.dp(2f))
        }
        val theRows = rows()
        val contentH = theRows.sumOf { it.h.toDouble() }.toFloat() * DTheme.scale + DTheme.dp(24f)
        scroll = scroll.coerceIn(0f, (contentH - clipTop).coerceAtLeast(0f))

        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST)
        Gdx.gl.glScissor(0, 0, w.toInt(), clipTop.toInt())
        var p = -scroll
        for (row in theRows) {
            val rh = DTheme.dp(row.h)
            val yTop = clipTop - p
            if (yTop >= -DTheme.dp(2f) && yTop - rh <= clipTop + DTheme.dp(4f)) row.draw(yTop)
            p += rh
        }
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST)
        ui.endFrame()
    }

    // ------------------------------------------------------------- rows

    private fun cardW(): Float = (Gdx.graphics.width - DTheme.dp(28f)).coerceAtMost(DTheme.dp(420f))

    private fun slab(yTop: Float, hDp: Float): Float {
        val w = cardW()
        val x = (Gdx.graphics.width - w) / 2f
        val hh = DTheme.dp(hDp)
        ui.batchDraw { s ->
            s.color = lip
            Draw.roundRect(s, x, yTop - hh - DTheme.dp(4f), w, hh + DTheme.dp(4f), DTheme.dp(20f))
            s.color = DTheme.CARD
            Draw.roundRect(s, x, yTop - hh, w, hh, DTheme.dp(20f))
        }
        return x
    }

    private fun heading(label: String, count: String, yTop: Float) {
        val f = DFonts.plain(DTheme.dp(16f), DTheme.INK, bold = true)
        val w = cardW()
        val x = (Gdx.graphics.width - w) / 2f
        ui.text(f, label, x + DTheme.dp(12f) + DFonts.width(f, label) / 2f, yTop - DTheme.dp(15f))
        ui.text(f, count, x + w - DTheme.dp(12f) - DFonts.width(f, count) / 2f, yTop - DTheme.dp(15f))
    }

    /** The medal case: one slot per badge colour, counting claimed tiers. */
    private fun heroCase(yTop: Float, everything: List<Achievements.Snapshot>) {
        val x = slab(yTop, 150f)
        val w = cardW()
        val nameF = DFonts.plain(DTheme.dp(17f), DTheme.INK, bold = true)
        val subF = DFonts.plain(DTheme.dp(12f), DTheme.INK_SOFT)
        ui.text(nameF, "MEDAL CASE", x + w / 2f, yTop - DTheme.dp(28f))
        val waiting = everything.count { it.claimableTier != null }
        ui.text(subF, if (waiting > 0) "$waiting REWARD${if (waiting > 1) "S" else ""} WAITING" else "EVERYTHING COLLECTED", x + w / 2f, yTop - DTheme.dp(50f))
        val tiered = everything.filter { it.definition.tiered }
        val slotW = w / 4f
        for (t in 0 until 4) {
            val cx = x + slotW * t + slotW / 2f
            val cy = yTop - DTheme.dp(105f)
            val count = tiered.sumOf { (0 until it.definition.thresholds.size).count { k -> k < it.claimedTiers && k == t } }
            ui.batchDraw { s ->
                s.color = DTheme.withAlpha(tierColors[t], if (count > 0) 1f else 0.25f)
                Draw.star(s, cx, cy + DTheme.dp(8f), DTheme.dp(17f), count > 0, tierColors[t])
            }
            val f = DFonts.plain(DTheme.dp(14f), if (count > 0) DTheme.INK else DTheme.MUTED, bold = true)
            ui.text(f, "$count", cx, cy - DTheme.dp(24f))
            val n = DFonts.plain(DTheme.dp(9f), DTheme.MUTED, bold = true)
            ui.text(n, Achievements.tierNames[t].uppercase(), cx, cy - DTheme.dp(40f))
        }
    }

    /** One achievement: tile, title, description, progress, claim button. */
    private fun card(yTop: Float, state: Achievements.Snapshot) {
        val w = cardW()
        val x = slab(yTop, 112f)
        val d = state.definition
        val tier = (state.claimableTier ?: state.earnedTiers - 1).coerceIn(0, 3)
        val tint = if (d.tiered) tierColors[tier] else DTheme.ORANGE
        // the tile: a star for medals, a trophy for challenges
        val tile = DTheme.dp(50f)
        val tx = x + DTheme.dp(14f)
        ui.batchDraw { s ->
            Draw.candySlab(s, tx, yTop - DTheme.dp(14f) - tile, tile, tile, tint, DTheme.dp(12f), 0f)
            if (d.tiered) Draw.star(s, tx + tile / 2f, yTop - DTheme.dp(14f) - tile / 2f, DTheme.dp(13f), true, DTheme.WHITE)
            else Draw.trophy(s, tx + tile / 2f, yTop - DTheme.dp(14f) - tile / 2f, DTheme.dp(28f), DTheme.WHITE, tint)
        }
        val nameF = DFonts.plain(DTheme.dp(16f), DTheme.INK, bold = true)
        val subF = DFonts.plain(DTheme.dp(12f), DTheme.INK_SOFT)
        val progF = DFonts.plain(DTheme.dp(12f), DTheme.INK_SOFT, bold = true)
        val name = if (d.secret && state.earnedTiers == 0) "???" else d.title
        ui.text(nameF, name, tx + tile + DTheme.dp(14f) + DFonts.width(nameF, name) / 2f, yTop - DTheme.dp(30f))
        val desc = d.description
        ui.text(subF, desc, tx + tile + DTheme.dp(14f) + DFonts.width(subF, desc) / 2f, yTop - DTheme.dp(50f))

        // the progress bar toward the next target
        val barX = tx + tile + DTheme.dp(14f)
        val barW = (x + w - DTheme.dp(14f) - barX - DTheme.dp(120f)).coerceAtLeast(DTheme.dp(60f))
        val frac = state.fraction.coerceIn(0f, 1f)
        ui.batchDraw { s ->
            s.color = DTheme.withAlpha(DTheme.INK, 0.10f)
            Draw.roundRect(s, barX, yTop - DTheme.dp(74f), barW, DTheme.dp(12f), DTheme.dp(6f))
            s.color = tint
            Draw.roundRect(s, barX, yTop - DTheme.dp(74f), barW * frac, DTheme.dp(12f), DTheme.dp(6f))
        }
        val target = state.nextTarget
        val prog = if (target != null) "${DUi.number(state.value)} / ${DUi.number(target)}" else "COMPLETE"
        ui.text(progF, prog, barX + barW / 2f, yTop - DTheme.dp(94f))

        // claim, or the mint of finished
        if (state.claimableTier != null) {
            ui.button("CLAIM", DTheme.GOLD, x + w - DTheme.dp(14f) - DTheme.dp(104f), yTop - DTheme.dp(14f) - DTheme.dp(42f), DTheme.dp(104f), DTheme.dp(42f)) {
                val reward = Achievements.claim(d.id)
                if (reward > 0) SoundFx.play("success") else SoundFx.play("tap", rate = 0.6f)
            }
        } else if (state.allClaimed) {
            ui.button("DONE", DTheme.PLAY, x + w - DTheme.dp(14f) - DTheme.dp(104f), yTop - DTheme.dp(14f) - DTheme.dp(42f), DTheme.dp(104f), DTheme.dp(42f)) {}
        }
    }

    /** A secret still hidden: no name, no description, just the silhouette. */
    private fun secretCard(yTop: Float) {
        val x = slab(yTop, 88f)
        val nameF = DFonts.plain(DTheme.dp(16f), DTheme.MUTED, bold = true)
        val subF = DFonts.plain(DTheme.dp(12f), DTheme.MUTED)
        ui.text(nameF, "SECRET", x + DTheme.dp(84f) + DFonts.width(nameF, "SECRET") / 2f, yTop - DTheme.dp(34f))
        ui.text(subF, "Keep playing to find it", x + DTheme.dp(84f) + DFonts.width(subF, "Keep playing to find it") / 2f, yTop - DTheme.dp(56f))
        val tile = DTheme.dp(50f)
        ui.batchDraw { s ->
            Draw.candySlab(s, x + DTheme.dp(14f), yTop - DTheme.dp(14f) - tile, tile, tile, DTheme.MUTED, DTheme.dp(12f), 0f)
            Draw.star(s, x + DTheme.dp(14f) + tile / 2f, yTop - DTheme.dp(14f) - tile / 2f, DTheme.dp(13f), false)
        }
    }

    /** The shelf: a compact chip per finished achievement. */
    private fun doneChip(yTop: Float, state: Achievements.Snapshot) {
        val w = cardW()
        val x = slab(yTop, 64f)
        val f = DFonts.plain(DTheme.dp(14f), DTheme.INK, bold = true)
        val label = state.definition.title
        ui.text(f, label, x + DTheme.dp(16f) + DFonts.width(f, label) / 2f, yTop - DTheme.dp(32f))
        val tint = if (state.definition.tiered) tierColors[3] else DTheme.ORANGE
        ui.batchDraw { s ->
            Draw.star(s, x + w - DTheme.dp(26f), yTop - DTheme.dp(32f), DTheme.dp(11f), true, tint)
        }
    }

    // ------------------------------------------------------------- input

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

package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.Draw
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.data.Progress
import cube.run.data.Shards
import cube.run.data.Skins
import cube.run.data.Wardrobe

/**
 * The wardrobe on the engine's dark stage — the Android `WardrobeView` as a
 * desktop screen: three candy tabs (CUBE / BUBBLE / TRAIL) under the title,
 * the game itself showing the browsed item ([Stage.SKINS] + the preview
 * fields: the cube turning, inside its bubble, or looping through the air
 * shedding its trail), browse arrows and dots, name + abilities, and the
 * one big action button — EQUIP, BUY (coin), or shard UNLOCK.
 */
class WardrobeScreen(
    private val ui: DUi,
    private val onBack: () -> Unit,
) {
    private var cat = Wardrobe.CUBE
    private var index = 0
    private var entrance = 0f

    /** Entering: hand the stage to the engine and pose the equipped item. */
    fun enter() {
        entrance = 0f
        index = Progress.equipped(cat)
        Stage.clearPreview()
        Stage.mode = Stage.SKINS
        applyPreview()
    }

    /** Leaving: clear every try-on and hand the stage back. */
    fun leave() {
        Stage.clearPreview()
        Stage.focusFraction = Float.NaN
        Stage.focusSpan = 0f
        Stage.mode = Stage.NONE
    }

    private fun applyPreview() {
        Stage.previewCat = cat
        when (cat) {
            Wardrobe.CUBE -> Stage.previewSkin = index
            Wardrobe.BUBBLE -> Stage.previewBubble = index
            else -> Stage.previewTrail = index
        }
    }

    private fun visibleItems(): List<Int> = Wardrobe.shopItems(cat).filter { Progress.secretAvailable(cat, it) }

    /** Browse by one; the stage spin-flips the cube with a pop. */
    fun step(d: Int) {
        val visible = visibleItems()
        val n = visible.size
        if (n < 2) return
        val pos = visible.indexOf(index).coerceAtLeast(0)
        index = visible[((pos + d) % n + n) % n]
        applyPreview()
        Stage.previewKicks.incrementAndGet()
        SoundFx.play("tap")
    }

    private fun switchTo(c: Int) {
        if (c == cat) return
        SoundFx.play("tap")
        Stage.clearPreview()
        cat = c
        index = Progress.equipped(cat)
        applyPreview() // the stage morphs: the bubble inflates / the cube glides out
    }

    /** The action button: equip what's owned, buy with coins, unlock with shards. */
    private fun act() {
        val shardSkin = if (cat == Wardrobe.CUBE) Skins.get(index).takeIf { it.shardOnly } else null
        when {
            Progress.equipped(cat) == index -> {}
            Progress.owns(cat, index) -> {
                Progress.equip(cat, index)
                SoundFx.play("tap")
                Stage.previewKicks.incrementAndGet()
            }
            shardSkin != null -> {
                if (Progress.unlockWithShards(index)) {
                    Progress.equip(cat, index)
                    Stage.previewBuys.incrementAndGet()
                } else SoundFx.play("tap", rate = 0.6f)
            }
            Progress.buy(cat, index) -> { // paid: the cube celebrates and it's yours, worn
                Progress.equip(cat, index)
                Stage.previewBuys.incrementAndGet()
            }
            else -> SoundFx.play("tap", rate = 0.6f) // can't afford: the nudge
        }
    }

    fun render(dt: Float) {
        entrance += dt
        val w = Gdx.graphics.width.toFloat()
        val h = Gdx.graphics.height.toFloat()
        val ox = DTheme.offsetX()
        ui.beginFrame()

        // ---- top row: back chip, title, coin bank
        val bs = DTheme.dp(44f)
        val bx = ox + DTheme.dp(14f)
        val by = h - bs - DTheme.dp(14f)
        ui.chip(DTheme.CARD, bx, by, bs, { s ->
            Draw.back(s, bx + bs / 2f, by + bs / 2f, DTheme.dp(16f), DTheme.INK)
        }) { onBack() }
        val titleFont = DFonts.stage(DTheme.dp(22f), DTheme.dp(3.5f))
        ui.text(titleFont, "WARDROBE", w / 2f, by + bs / 2f)
        val bank = DUi.number(Progress.coins)
        val bankH = DTheme.dp(30f)
        val bankW = ui.pillWidth(bank, bankH, icon = true)
        val bankX = w - bankW - DTheme.dp(14f)
        val bankY = h - bankH - DTheme.dp(21f)
        ui.pill(bank, bankX, bankY, bankH, DTheme.CARD, DTheme.INK) { s ->
            Draw.coin(s, bankX + DTheme.dp(9f) + bankH * 0.33f, bankY + bankH / 2f, bankH * 0.33f)
        }

        // ---- the tabs
        val tabFont = DFonts.plain(DTheme.dp(13f), DTheme.WHITE, bold = true)
        val tabWs = Wardrobe.cats.map { DFonts.width(tabFont, Wardrobe.label(it)) + DTheme.dp(32f) }
        val tabsTotal = tabWs.sum() + DTheme.dp(8f) * 2
        var tx = w / 2f - tabsTotal / 2f
        val tabY = h - DTheme.dp(104f)
        val tabH = DTheme.dp(30f)
        for (i in Wardrobe.cats.indices) {
            val c = Wardrobe.cats[i]
            val on = c == cat
            val cx = tx
            ui.tap(cx, tabY, tabWs[i], tabH + DTheme.dp(4f)) { switchTo(c) }
            ui.batchDraw { s ->
                s.color = if (on) DTheme.CARD else DTheme.withAlpha(DTheme.WHITE, 0.16f)
                Draw.roundRect(s, cx, tabY - DTheme.dp(2f), tabWs[i], tabH + DTheme.dp(4f), DTheme.dp(16f))
            }
            ui.text(DFonts.plain(DTheme.dp(13f), if (on) DTheme.INK else DTheme.WHITE, bold = true), Wardrobe.label(c), cx + tabWs[i] / 2f, tabY + tabH / 2f)
            tx += tabWs[i] + DTheme.dp(8f)
        }

        // ---- the browse arrows, flanking the stage
        val arrow = DTheme.dp(52f)
        val ay = h * 0.52f - arrow / 2f
        ui.chip(DTheme.CARD, ox + DTheme.dp(12f), ay, arrow, { s ->
            Draw.chevron(s, ox + DTheme.dp(12f) + arrow / 2f, ay + arrow / 2f, DTheme.dp(16f), DTheme.INK, -1)
        }) { step(-1) }
        val rx = w - arrow - DTheme.dp(12f)
        ui.chip(DTheme.CARD, rx, ay, arrow, { s ->
            Draw.chevron(s, rx + arrow / 2f, ay + arrow / 2f, DTheme.dp(16f), DTheme.INK, 1)
        }) { step(1) }

        // ---- the bottom block: name, abilities, shard progress, dots, action
        val name = Wardrobe.name(cat, index).uppercase()
        val nameFont = DFonts.stage(DTheme.dp(32f), DTheme.dp(4f))
        ui.text(nameFont, name, w / 2f, DTheme.dp(268f))

        val abilities = if (Wardrobe.isSecret(cat, index)) listOf(Skins.Ability.SECRET)
            else Wardrobe.abilities(cat, index)
        val abFont = DFonts.plain(DTheme.dp(12f), DTheme.INK, bold = true)
        val abWs = abilities.map { DFonts.width(abFont, it.title) + DTheme.dp(18f) }
        var ax = w / 2f - (abWs.sum() + DTheme.dp(6f) * (abilities.size - 1)) / 2f
        val abY = DTheme.dp(216f)
        abilities.forEachIndexed { i, ab ->
            val tint = DTheme.hsv(48f + i * 47f, 0.65f, 1f)
            ui.batchDraw { s ->
                s.color = DTheme.withAlpha(tint, 0.9f)
                Draw.roundRect(s, ax, abY, abWs[i], DTheme.dp(22f), DTheme.dp(11f))
            }
            ui.text(abFont, ab.title, ax + abWs[i] / 2f, abY + DTheme.dp(11f))
            ax += abWs[i] + DTheme.dp(6f)
        }

        // shard-only skins: the count toward the unlock
        val shardSkin = if (cat == Wardrobe.CUBE) Skins.get(index).takeIf { it.shardOnly } else null
        if (shardSkin != null && !Progress.owns(cat, index)) {
            val k = Shards.get(shardSkin.shardType)
            val have = Progress.shards(shardSkin.shardType)
            val shardFont = DFonts.plain(DTheme.dp(14f), DTheme.hsv(k.hue, 0.7f, 1f), bold = true)
            ui.text(shardFont, "$have / ${shardSkin.shardsNeeded}", w / 2f, DTheme.dp(186f))
        }

        // the dots: where you are, what's owned
        val visible = visibleItems()
        val dotFont = DFonts.plain(DTheme.dp(10f), DTheme.WHITE, bold = true)
        var dx = w / 2f - (visible.size * DTheme.dp(9f)) / 2f
        for (id in visible) {
            val cur = id == index
            val owned = Progress.owns(cat, id)
            ui.batchDraw { s ->
                s.color = when {
                    cur -> DTheme.WHITE
                    owned -> DTheme.withAlpha(DTheme.WHITE, 0.51f)
                    else -> DTheme.withAlpha(DTheme.WHITE, 0.22f)
                }
                val r = DTheme.dp(if (cur) 4.5f else 3f)
                s.circle(dx + DTheme.dp(4.5f), DTheme.dp(152f), r, 10)
            }
            dx += DTheme.dp(9f)
        }

        // ---- the action button
        val equipped = Progress.equipped(cat) == index
        val owned = Progress.owns(cat, index)
        val price = Wardrobe.price(cat, index)
        val canUnlock = shardSkin != null && Progress.shards(shardSkin.shardType) >= shardSkin.shardsNeeded
        val label = when {
            equipped -> "EQUIPPED"
            owned -> "EQUIP"
            shardSkin != null -> "UNLOCK"
            else -> DUi.number(price)
        }
        val tint = when {
            equipped -> DTheme.withAlpha(DTheme.WHITE, 0.78f)
            owned -> DTheme.PLAY
            shardSkin != null -> if (canUnlock) DTheme.hsv(Shards.get(shardSkin.shardType).hue, 0.7f, 1f) else DTheme.MUTED
            price <= Progress.coins -> DTheme.GOLD
            else -> DTheme.MUTED
        }
        val bw = DTheme.dp(230f)
        val bh = DTheme.dp(50f)
        val bxx = w / 2f - bw / 2f
        val byy = DTheme.dp(96f)
        ui.button(label, tint, bxx, byy, bw, bh) { act() }
        if (!equipped && !owned && shardSkin == null) {
            ui.batchDraw { s ->
                Draw.coin(s, bxx + bw / 2f - DFonts.width(DFonts.plain(DTheme.dp(17f), DTheme.WHITE, true), label) / 2f - DTheme.dp(17f), byy + bh / 2f - DTheme.dp(2f), DTheme.dp(9f))
            }
        }
        ui.endFrame()
    }

    /** Arrows browse, Up/Down (or Tab) switch tabs, Enter acts, Esc leaves. */
    fun keyDown(keycode: Int): Boolean {
        return when (keycode) {
            Input.Keys.ESCAPE, Input.Keys.BACKSPACE, Input.Keys.P -> { onBack(); true }
            Input.Keys.LEFT, Input.Keys.A -> { step(-1); true }
            Input.Keys.RIGHT, Input.Keys.D -> { step(1); true }
            Input.Keys.UP, Input.Keys.W, Input.Keys.TAB -> { switchTo(Wardrobe.cats[(Wardrobe.cats.indexOf(cat) + 1) % 3]); true }
            Input.Keys.DOWN, Input.Keys.S -> { switchTo(Wardrobe.cats[(Wardrobe.cats.indexOf(cat) + 2) % 3]); true }
            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE -> {
                if (!ui.activateFocused()) act()
                true
            }
            else -> false
        }
    }

    /** The wheel browses like the arrows. */
    fun scrolled(amount: Float): Boolean {
        step(if (amount > 0) 1 else -1)
        return true
    }
}

package cube.run.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import cube.run.ui.Anim.move
import cube.run.R
import cube.run.core.Haptics
import cube.run.core.SoundFx
import cube.run.data.CubeUpgrades
import cube.run.data.Progress
import cube.run.data.Skins.Ability

/** Native wardrobe alternatives for review. The default is the expandable corner icon. */
@SuppressLint("SetTextI18n")
class AbilityDisplay(private val activity: Activity, private val kit: UiKit, val style: Int = 0) {
    val inline = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false; clipToPadding = false
    }
    val floating = FrameLayout(activity).apply { clipChildren = false; clipToPadding = false }
    private var abilities = emptyList<Ability>()
    private var item = ""
    private var selected = -1
    private var revision = 0
    private var changing = false
    private var cornerHost: LinearLayout? = null
    private val cornerChips = ArrayList<CandyChip>()
    private var cornerCard: View? = null
    private var mysteryDisplay: MysteryAbilityDisplay? = null
    /** The cube on show (-1 for bubbles and trails): its levelled abilities carry their level and an upgrade button. */
    private var cube = -1
    /** Pays for an upgrade: the wardrobe flies coins from its bank into [button] if [buy] succeeds, then calls [refresh]. */
    var onBuy: ((button: View, buy: () -> Boolean) -> Unit)? = null

    init {
        floating.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (style == 0 && abilities.isNotEmpty()) Anim.riseIn(floating, 120, kit.dpf(12f), 260)
            }
            override fun onViewDetachedFromWindow(v: View) {
                revision++; changing = false
                Anim.cancelTree(floating)
                // Leaving the wardrobe closes an opened explanation: coming back shows the icons only.
                if (selected >= 0) { selected = -1; render() }
            }
        })
    }
    private fun dp(v: Float) = kit.dp(v)
    private fun column() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false; clipToPadding = false
    }
    private fun row() = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        clipChildren = false; clipToPadding = false
    }

    fun bind(values: List<Ability>, itemKey: String, cube: Int = -1) {
        if (abilities == values && item == itemKey) return
        abilities = values; item = itemKey; selected = -1; this.cube = cube
        val token = ++revision
        if (style != 0 || !floating.isAttachedToWindow) {
            changing = false
            render()
            return
        }
        changing = true
        val show = {
            if (revision == token && floating.isAttachedToWindow) {
                render()
                changing = false
                if (abilities.isNotEmpty()) Anim.riseIn(floating, distancePx = kit.dpf(12f), duration = 260)
            }
        }
        if (floating.visibility == View.VISIBLE && floating.childCount > 0) {
            floating.move().alpha(0f).translationY(-kit.dpf(8f)).setDuration(110)
                .withEndAction { show() }.start()
        } else show()
    }

    private fun toggle(index: Int) {
        if (changing || index !in abilities.indices) return
        if (abilities[index] == Ability.SECRET) {
            mysteryDisplay?.toggle()
            return
        }
        selected = if (selected == index) -1 else index
        if (style == 0) revealCorner() else render()
    }

    /** An upgrade was bought: redraw the icons (an extra loses its lock) and the open card, in place. */
    fun refresh() {
        if (style != 0) { render(); return }
        cornerChips.forEachIndexed { i, chip -> if (i < abilities.size) chip.setImageDrawable(icon(abilities[i])) }
        val slot = cornerHost?.getChildAt(1) as? FrameLayout ?: return
        if (selected !in abilities.indices) return
        val panel = card(listOf(abilities[selected]))
        for (i in 0 until slot.childCount) slot.getChildAt(i).animate().cancel()
        slot.removeAllViews()
        slot.addView(panel, FrameLayout.LayoutParams(-1, -2))
        cornerCard = panel
        Anim.pulse(panel, 1.04f)
    }

    /** Keep the pressed icon alive so its shared 220 ms release can finish. */
    private fun revealCorner() {
        val host = cornerHost ?: return
        val rtl = host.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val direction = if (rtl) -1 else 1
        cornerChips.forEachIndexed { i, chip ->
            chip.color = if (selected == i) Theme.LAVENDER else Theme.WHITE
            chip.isSelected = selected == i
            chip.contentDescription = kit.ctx.getString(if (selected == i) R.string.text_hide_ability else R.string.text_show_ability, kit.ctx.gameText(abilities[i].title))
        }
        val old = cornerCard
        cornerCard = null
        if (old != null) {
            old.move().alpha(0f).scaleX(.94f).scaleY(.97f).translationX(-kit.dpf(8f) * direction)
                .setDuration(120).withEndAction { (old.parent as? android.view.ViewGroup)?.removeView(old) }.start()
        }
        if (selected < 0) return
        // Each selected explanation expands beside the persistent ability icons.
        val panel = card(listOf(abilities[selected]))
        cornerCard = panel
        val slot = host.getChildAt(1) as FrameLayout
        if (old != null) {
            old.animate().cancel()
            slot.removeView(old)
        }
        for (i in 0 until slot.childCount) slot.getChildAt(i).animate().cancel()
        slot.removeAllViews()
        slot.addView(panel, FrameLayout.LayoutParams(-1, -2))
        panel.pivotX = if (rtl) slot.width.toFloat() else 0f; panel.pivotY = kit.dpf(24f)
        panel.alpha = 0f; panel.scaleX = .92f; panel.scaleY = .96f; panel.translationX = -kit.dpf(10f) * direction
        panel.move().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f)
            .setDuration(260).setInterpolator(Anim.springSoft).start()
    }

    /** An extra ability of the cube on show that is not bought yet. */
    private fun locked(ability: Ability): Boolean =
        cube >= 0 && CubeUpgrades.extra(cube, ability)?.let { !Progress.ownsExtra(it) } == true

    private fun icon(ability: Ability): Drawable = if (locked(ability)) LockedIcon(plainIcon(ability)) else plainIcon(ability)

    private fun plainIcon(ability: Ability): Drawable = when {
        ability == Ability.BUBBLE_SAVER -> BubbleIcon(Theme.INK)
        ability in ExtraAbilityIcon.handled -> ExtraAbilityIcon(ability)
        else -> AbilityIcon(ability)
    }

    private fun chip(ability: Ability, index: Int): CandyChip = CandyChip(activity, if (selected == index) Theme.LAVENDER else Theme.WHITE, kit.dpf(4f), kit.dpf(16f)).apply {
        setImageDrawable(icon(ability)); setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        contentDescription = kit.ctx.getString(if (selected == index) R.string.text_hide_ability else R.string.text_show_ability, kit.ctx.gameText(ability.title))
        isSelected = selected == index
        setOnClickListener { toggle(index) }
    }

    /** The ability's text; a levelled one says what it is worth at the cube's current level. */
    private fun detail(ability: Ability): String {
        val ladder = (if (cube >= 0) CubeUpgrades.ladder(cube, ability) else null) ?: return kit.ctx.gameText(ability.detail)
        val text = when (ability) {
            Ability.TOXIC_FORTUNE -> R.string.ability_toxic_fortune_level
            Ability.GOLD_COINS -> R.string.ability_midas_level
            Ability.POWER_STRETCH -> R.string.ability_power_stretch_level
            else -> R.string.ability_bubble_saver_level
        }
        return kit.ctx.getString(text, ladder.percent(Progress.abilityLevel(ladder)))
    }

    private fun description(ability: Ability, dark: Boolean = false) =
        if (dark) kit.stageText(detail(ability), 15f, stroke = 1.8f, weight = 500, gravity = Gravity.CENTER)
        else kit.text(detail(ability), 15f, Theme.INK, 500, Gravity.START)

    /**
     * Under a levelled ability: its level bar on a gold candy button with the next level's price
     * (the shop's buy button), or lying flat on the card when maxed or the cube is not yours.
     * Under an extra not bought yet: what unlocks it, or its own buy button.
     */
    private fun upgradeRow(ability: Ability): View? {
        if (cube < 0) return null
        CubeUpgrades.ladder(cube, ability)?.let { return ladderRow(it) }
        CubeUpgrades.extra(cube, ability)?.takeIf { !Progress.ownsExtra(it) }?.let { return extraRow(it) }
        return null
    }

    private fun ladderRow(l: CubeUpgrades.Ladder): View {
        val level = Progress.abilityLevel(l)
        val bar = kit.segments(l.max).apply { this.level = level }
        val title = kit.ctx.gameText(l.ability.title)
        val price = Progress.nextAbilityPrice(l)
        if (price == null) return row().apply {
            minimumHeight = dp(34f)
            contentDescription = kit.ctx.getString(R.string.text_ability_level, level, l.max)
            bar.color = Theme.LAVENDER; bar.offColor = TROUGH
            addView(bar, LinearLayout.LayoutParams(0, dp(10f), 1f))
            if (level >= l.max) addView(ImageView(activity).apply { setImageDrawable(rewardArt(false, 0, true)) },
                LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginStart = dp(10f) })
        }
        return buyRow(bar, price, kit.ctx.getString(R.string.cd_upgrade_ability, title, number(price))) { Progress.buyAbilityLevel(l) }
    }

    private fun extraRow(e: CubeUpgrades.Extra): View {
        if (Progress.extraAvailable(e)) {
            val unlock = kit.text(kit.ctx.getString(R.string.text_unlock), 15f, Theme.INK, 700, Gravity.START).apply { setSingleLine() }
            return buyRow(unlock, e.price, kit.ctx.getString(R.string.cd_unlock_ability, kit.ctx.gameText(e.ability.title), number(e.price))) { Progress.buyExtra(e) }
        }
        // Not yet: the ladder's icon, how far along it is, and the lock.
        val done = Progress.abilityLevel(e.ladder).coerceAtMost(e.after)
        val needs = kit.ctx.resources.getQuantityString(R.plurals.ability_extra_after, e.after, e.after, kit.ctx.gameText(e.ladder.ability.title))
        return column().apply {
            addView(kit.text(needs, 13f, Theme.INK_SOFT, 600, Gravity.START))
            addView(row().apply {
                contentDescription = needs
                addView(ImageView(activity).apply { setImageDrawable(plainIcon(e.ladder.ability)) }, LinearLayout.LayoutParams(dp(26f), dp(26f)))
                addView(kit.segments(e.after).apply { level = done; color = Theme.LIME; offColor = TROUGH },
                    LinearLayout.LayoutParams(0, dp(10f), 1f).apply { marginStart = dp(8f); marginEnd = dp(8f) })
                addView(ImageView(activity).apply { setImageDrawable(ChallengeIcon("secret")) }, LinearLayout.LayoutParams(dp(26f), dp(26f)))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4f) })
        }
    }

    /** The gold candy buy button: [main] on its face, the price at its end; pale while you cannot afford it. */
    private fun buyRow(main: View, price: Int, description: String, buy: () -> Boolean): View {
        val can = price <= Progress.coins
        (main as? SegmentBar)?.apply { color = if (can) Theme.WHITE else Theme.GOLD; offColor = if (can) Theme.darken(Theme.GOLD, .14f) else TROUGH }
        val words = if (can) Theme.INK else Theme.alpha(Theme.INK, 150)
        val label = kit.text(kit.coins(number(price), 16f), 16f, words, 700).apply { setSingleLine() }
        return CandyRow(activity, if (can) Theme.GOLD else PALE_GOLD, kit.dpf(4f), kit.dpf(14f)).apply {
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            minimumHeight = dp(42f)
            contentDescription = description
            addView(main, LinearLayout.LayoutParams(0, if (main is SegmentBar) dp(10f) else -2, 1f))
            addView(label, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10f) })
            setOnClickListener { SoundFx.play("tap"); Haptics.click(); onBuy?.invoke(this, buy) }
        }
    }

    private fun card(values: List<Ability>, color: Int = Theme.WHITE, icons: Boolean = false): LinearLayout = column().apply {
        background = kit.cardDrawable(color, null, 20f)
        setPadding(dp(14f), dp(12f), dp(14f), dp(14f))
        for ((i, ability) in values.withIndex()) {
            val section = column()
            section.addView(row().apply {
                if (icons) addView(ImageView(activity).apply { setImageDrawable(icon(ability)) },
                    LinearLayout.LayoutParams(dp(26f), dp(26f)).apply { marginEnd = dp(8f) })
                addView(kit.text(kit.ctx.gameText(ability.title), 17f, Theme.INK, 700, Gravity.START),
                    LinearLayout.LayoutParams(0, -2, 1f))
            })
            if (ability == Ability.LOTTERY) {
                val marker = "__COIN__"
                val parts = activity.getString(R.string.lottery_explanation, marker).split(marker, limit = 2)
                val label = android.text.SpannableStringBuilder(parts[0]).append(kit.coins("", 14f)).append(parts.getOrElse(1) { "" })
                section.addView(kit.text("", 14f, Theme.INK, 500, Gravity.START).apply { text = label },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2f) })
                fun odds(drawable: Drawable, chance: String, basis: String) {
                    section.addView(row().apply {
                        gravity = Gravity.TOP
                        addView(ImageView(activity).apply { setImageDrawable(drawable) },
                            LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { rightMargin = dp(8f); topMargin = dp(2f) })
                        addView(column().apply {
                            addView(kit.text(chance, 15f, Theme.INK, 700, Gravity.START))
                            addView(kit.text(basis, 12f, Theme.INK, 500, Gravity.START))
                        }, LinearLayout.LayoutParams(0, -2, 1f))
                    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f) })
                }
                odds(CoinIcon(), if (cube.run.data.Settings.devMode) "2%" else activity.getString(R.string.lottery_one_in), activity.getString(R.string.lottery_per_coin))
                odds(BoxIcon(), "1.3%", activity.getString(R.string.lottery_per_box))
            } else section.addView(description(ability), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2f) }) // the subtitle sits right under its name
            upgradeRow(ability)?.let { section.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f) }) }
            addView(section, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = dp(14f) })
        }
    }

    private fun addInline(view: View, margin: Int = 0) {
        inline.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = margin })
    }

    private fun render() {
        Anim.cancelTree(floating)
        Anim.reset(floating)
        cornerHost = null; cornerCard = null; cornerChips.clear(); mysteryDisplay = null
        inline.removeAllViews(); floating.removeAllViews()
        inline.visibility = if (abilities.isEmpty() || style in listOf(0, 1, 5)) View.GONE else View.VISIBLE
        floating.visibility = if (abilities.isEmpty()) View.GONE else View.VISIBLE
        if (abilities.isEmpty()) return
        if (Ability.SECRET in abilities) {
            inline.visibility = View.GONE
            val mystery = MysteryAbilityDisplay(activity, kit, canToggle = { !changing }, onExpandedChanged = {
                selected = if (it) abilities.indexOf(Ability.SECRET) else -1
            })
            mysteryDisplay = mystery
            cornerChips.add(mystery.button)
            floating.addView(row().apply {
                gravity = Gravity.TOP
                addView(mystery.button, LinearLayout.LayoutParams(dp(48f), dp(52f)))
                addView(mystery.panel, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10f) })
            }, FrameLayout.LayoutParams(-1, -2))
            return
        }
        when (style) {
            0 -> { // One icon per ability, at the top-left of the cube; tap one to expand beside it.
                val host = row().apply { gravity = Gravity.TOP }
                cornerHost = host
                host.addView(column().apply {
                    abilities.forEachIndexed { i, ability ->
                        val button = chip(ability, i)
                        cornerChips.add(button)
                        addView(button, LinearLayout.LayoutParams(dp(48f), dp(52f)).apply { if (i > 0) topMargin = dp(8f) })
                    }
                })
                host.addView(FrameLayout(activity).apply { clipChildren = false; clipToPadding = false },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10f) })
                floating.addView(host)
            }
            1 -> { // Labeled ability tabs above the cube.
                val host = column()
                host.addView(row().apply {
                    abilities.forEachIndexed { i, ability ->
                        addView(kit.button(kit.ctx.gameText(ability.title), if (selected == i) Theme.LAVENDER else Theme.WHITE, UiKit.Size.SMALL) { toggle(i) },
                            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8f) })
                    }
                })
                if (selected >= 0) host.addView(card(listOf(abilities[selected])), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10f) })
                floating.addView(host)
            }
            2 -> abilities.forEach { addInline(description(it, dark = true), dp(4f)) }
            3 -> addInline(card(abilities, icons = true))
            4 -> { // Compact pills under the cosmetic name, expanded on demand.
                inline.addView(row().apply {
                    abilities.forEachIndexed { i, ability ->
                        addView(kit.iconPill(icon(ability), kit.ctx.gameText(ability.title), size = 13f, fill = if (selected == i) Theme.LAVENDER else Theme.WHITE).apply {
                            minimumHeight = dp(48f)
                            contentDescription = kit.ctx.getString(R.string.text_show_ability, kit.ctx.gameText(ability.title))
                            setOnClickListener { toggle(i) }
                        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4f); marginEnd = dp(4f) })
                    }
                })
                if (selected >= 0) addInline(description(abilities[selected], dark = true), dp(8f))
            }
            5 -> { // A permanently visible speech bubble, tucked above the cube.
                floating.addView(column().apply {
                    addView(card(abilities, color = Theme.LAVENDER, icons = true))
                    addView(SpeechTail(activity), LinearLayout.LayoutParams(dp(22f), dp(16f)).apply { marginStart = dp(32f); topMargin = -dp(4f) })
                })
            }
            6 -> { // One large button opens a short sheet over the lower part of the stage.
                inline.addView(kit.button(if (abilities.size == 1) kit.ctx.getString(R.string.text_ability) else kit.ctx.getString(R.string.text_abilities), Theme.LAVENDER, UiKit.Size.SMALL) { toggle(0) })
                if (selected >= 0) floating.addView(column().apply {
                    background = kit.cardDrawable(Theme.WHITE, null, 24f)
                    setPadding(dp(18f), dp(14f), dp(18f), dp(20f))
                    addView(row().apply {
                        addView(kit.text(kit.ctx.getString(R.string.text_abilities), 20f, Theme.INK, 700, Gravity.START), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(kit.chip(R.drawable.ic_chevron_left, Theme.CARD_ALT, Theme.INK, kit.ctx.getString(R.string.text_close_abilities)) { toggle(0) }, LinearLayout.LayoutParams(dp(44f), dp(48f)))
                    })
                    addView(card(abilities, icons = true))
                })
            }
            else -> abilities.forEach { ability -> // Small icon badges beside plain stage text.
                addInline(row().apply {
                    addView(ImageView(activity).apply {
                        setImageDrawable(icon(ability)); setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
                        background = kit.cardDrawable(Theme.LAVENDER, null, 14f)
                    }, LinearLayout.LayoutParams(dp(44f), dp(48f)))
                    addView(description(ability, dark = true).apply { gravity = Gravity.START },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12f) })
                }, dp(8f))
            }
        }
    }
}

private val TROUGH = Theme.alpha(Theme.INK, 22)
private val PALE_GOLD = Theme.lerp(Theme.WHITE, Theme.GOLD, .45f)

/** An ability not bought yet: its own picture, faded, with the padlock in the corner. */
private class LockedIcon(private val art: Drawable) : Icon() {
    private val lock = ChallengeIcon("secret")
    override fun draw(canvas: Canvas) {
        val b = bounds
        art.bounds = b
        // The pictures set their own paint colours, so fade them as one layer.
        val faded = canvas.saveLayerAlpha(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), 105)
        art.draw(canvas)
        canvas.restoreToCount(faded)
        val s = b.width() * .58f
        lock.setBounds((b.right - s * .8f).toInt(), (b.bottom - s * .85f).toInt(), (b.right + s * .2f).toInt(), (b.bottom + s * .15f).toInt())
        lock.draw(canvas)
    }
}

private class SpeechTail(context: android.content.Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.LAVENDER }
    private val path = Path()
    override fun onDraw(canvas: Canvas) {
        path.reset(); path.moveTo(0f, 0f); path.lineTo(width.toFloat(), 0f); path.lineTo(width * .22f, height.toFloat()); path.close()
        canvas.drawPath(path, paint)
    }
}

/** Two overlapping cubes for phase, a lightning bolt for speed. */
class AbilityIcon(private val ability: Ability) : Icon() {
    private val path = Path()
    private val path2 = Path()

    private fun twinkle(canvas: Canvas, x: Float, y: Float, r: Float) = ExtraAbilityIcon.inkTwinkle(canvas, paint, path, x, y, r, Theme.YELLOW)

    private companion object {
        /** The Eclipse cube's violet. */
        val ECLIPSE = Theme.hsv(300f, .55f, 1f)
    }
    override fun draw(canvas: Canvas) {
        val s = minOf(bounds.width(), bounds.height()) / 48f
        canvas.save(); canvas.translate(bounds.exactCenterX() - 24f * s, bounds.exactCenterY() - 24f * s); canvas.scale(s, s)
        paint.strokeWidth = 3f; paint.strokeJoin = Paint.Join.ROUND
        if (ability == Ability.BUBBLE_HAUL || ability == Ability.BUBBLE_DIVIDEND) {
            paint.style = Paint.Style.FILL; paint.color = Theme.CYAN
            canvas.drawCircle(17f, 27f, 12f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawCircle(17f, 27f, 12f, paint)
            paint.style = Paint.Style.FILL; paint.color = Theme.WHITE
            canvas.drawCircle(13f, 22f, 3f, paint)
            paint.color = if (ability == Ability.BUBBLE_HAUL) Theme.CYAN else Theme.GOLD
            canvas.drawCircle(33f, 17f, 10f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawCircle(33f, 17f, 10f, paint)
            if (ability == Ability.BUBBLE_DIVIDEND) canvas.drawCircle(33f, 17f, 5f, paint)
        } else if (ability == Ability.GOLD_BUBBLE || ability == Ability.GOLD_COINS) { // Midas shares the Golden Bubble's coin
            paint.style = Paint.Style.FILL; paint.color = Theme.GOLD; canvas.drawCircle(24f, 24f, 17f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawCircle(24f, 24f, 17f, paint); canvas.drawCircle(24f, 24f, 10f, paint)
            paint.color = Theme.WHITE; canvas.drawArc(10f, 10f, 38f, 38f, 210f, 55f, false, paint)
        } else if (ability == Ability.COAL_ALCHEMY) {
            path.reset(); path.moveTo(24f, 4f); path.lineTo(43f, 21f); path.lineTo(24f, 44f); path.lineTo(5f, 21f); path.close()
            paint.style = Paint.Style.FILL; paint.color = Theme.CYAN; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawPath(path, paint)
            canvas.drawLine(5f, 21f, 43f, 21f, paint); canvas.drawLine(24f, 4f, 24f, 44f, paint)
        } else if (ability == Ability.TOXIC_FORTUNE) {
            paint.style = Paint.Style.FILL; paint.color = Theme.LIME
            canvas.drawCircle(24f, 24f, 17f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawCircle(24f, 24f, 17f, paint); canvas.drawCircle(24f, 24f, 11f, paint)
            canvas.drawLine(17f, 17f, 31f, 31f, paint)
            canvas.drawLine(31f, 17f, 17f, 31f, paint)
        } else if (ability == Ability.ANTIDOTE) {
            // A capsule, half toxic green, half white: the cure, with a twinkle.
            canvas.save(); canvas.rotate(-40f, 24f, 24f)
            rect.set(5f, 15f, 43f, 33f)
            paint.style = Paint.Style.FILL; paint.color = Theme.WHITE; canvas.drawRoundRect(rect, 9f, 9f, paint)
            canvas.save(); canvas.clipRect(0f, 0f, 24f, 48f); paint.color = Theme.LIME; canvas.drawRoundRect(rect, 9f, 9f, paint); canvas.restore()
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawRoundRect(rect, 9f, 9f, paint); canvas.drawLine(24f, 15f, 24f, 33f, paint)
            paint.strokeCap = Paint.Cap.ROUND; paint.color = Theme.alpha(Theme.WHITE, 220); canvas.drawLine(10f, 20f, 18f, 20f, paint)
            canvas.restore()
            twinkle(canvas, 39f, 37f, 6f)
        } else if (ability == Ability.CLOSE_SHAVE) {
            // Three sparks: near misses, three times over.
            twinkle(canvas, 19f, 27f, 15f); twinkle(canvas, 37f, 12f, 8f); twinkle(canvas, 38f, 37f, 6f)
        } else if (ability == Ability.SECRET) {
            path.reset(); path.moveTo(14f, 15f)
            path.cubicTo(14f, 5f, 34f, 5f, 34f, 16f)
            path.cubicTo(34f, 23f, 24f, 24f, 24f, 30f)
            paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
            paint.color = Theme.INK; paint.strokeWidth = 8f
            canvas.drawPath(path, paint)
            paint.color = Theme.LAVENDER; paint.strokeWidth = 5f
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL; paint.color = Theme.INK
            canvas.drawCircle(24f, 39f, 4f, paint)
            paint.color = Theme.LAVENDER
            canvas.drawCircle(24f, 39f, 2.5f, paint)
        } else if (ability == Ability.PHASE) {
            paint.style = Paint.Style.FILL; paint.color = Theme.LAVENDER
            canvas.drawRoundRect(17f, 7f, 40f, 30f, 5f, 5f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawRoundRect(17f, 7f, 40f, 30f, 5f, 5f, paint)
            paint.style = Paint.Style.FILL; paint.color = Theme.WHITE
            canvas.drawRoundRect(7f, 17f, 30f, 40f, 5f, 5f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawRoundRect(7f, 17f, 30f, 40f, 5f, 5f, paint)
        } else if (ability == Ability.LOTTERY) {
            canvas.save(); canvas.rotate(-12f, 24f, 24f)
            // A notched raffle ticket: bold silhouette and one clear prize star.
            path.reset(); path.moveTo(9f, 10f); path.lineTo(39f, 10f)
            path.quadTo(43f, 10f, 43f, 14f); path.lineTo(43f, 19f)
            path.cubicTo(36f, 19f, 36f, 29f, 43f, 29f); path.lineTo(43f, 34f)
            path.quadTo(43f, 38f, 39f, 38f); path.lineTo(9f, 38f)
            path.quadTo(5f, 38f, 5f, 34f); path.lineTo(5f, 29f)
            path.cubicTo(12f, 29f, 12f, 19f, 5f, 19f); path.lineTo(5f, 14f)
            path.quadTo(5f, 10f, 9f, 10f); path.close()
            paint.style = Paint.Style.FILL; paint.color = Theme.GOLD; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 2.8f
            canvas.drawPath(path, paint)
            paint.strokeWidth = 2f; paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(33f, 14f, 33f, 17f, paint)
            canvas.drawLine(33f, 22f, 33f, 26f, paint)
            canvas.drawLine(33f, 31f, 33f, 34f, paint)
            path.reset(); path.moveTo(21f, 15f); path.lineTo(24f, 21f)
            path.lineTo(30f, 22f); path.lineTo(25.5f, 26f); path.lineTo(26.5f, 32f)
            path.lineTo(21f, 29f); path.lineTo(15.5f, 32f); path.lineTo(16.5f, 26f)
            path.lineTo(12f, 22f); path.lineTo(18f, 21f); path.close()
            paint.style = Paint.Style.FILL; paint.color = 0xFFF04C63.toInt(); canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeWidth = 1.8f
            canvas.drawPath(path, paint)
            canvas.restore()
        } else if (ability == Ability.COAL) {
            path.reset(); path.moveTo(10f, 15f); path.lineTo(24f, 7f); path.lineTo(36f, 14f)
            path.lineTo(42f, 29f); path.lineTo(30f, 41f); path.lineTo(12f, 37f); path.lineTo(6f, 26f); path.close()
            paint.style = Paint.Style.FILL; paint.color = Theme.INK; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.LAVENDER; paint.strokeWidth = 2f
            canvas.drawLine(15f, 18f, 25f, 13f, paint); canvas.drawLine(25f, 13f, 32f, 20f, paint)
        } else if (ability == Ability.ZEN) {
            // Yin and yang, like the Zen cube's own body.
            paint.style = Paint.Style.FILL; paint.color = Theme.WHITE; canvas.drawCircle(24f, 24f, 18f, paint)
            path.reset(); path.addArc(6f, 6f, 42f, 42f, -90f, 180f); path.close()
            path2.reset(); path2.addCircle(24f, 33f, 9f, Path.Direction.CW); path.op(path2, Path.Op.UNION)
            path2.reset(); path2.addCircle(24f, 15f, 9f, Path.Direction.CW); path.op(path2, Path.Op.DIFFERENCE)
            paint.color = Theme.INK; canvas.drawPath(path, paint); canvas.drawCircle(24f, 15f, 3.2f, paint)
            paint.color = Theme.WHITE; canvas.drawCircle(24f, 33f, 3.2f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawCircle(24f, 24f, 18f, paint)
        } else if (ability == Ability.CALM) {
            // Three still lines of haze, softening as they rise.
            paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND; paint.strokeWidth = 4f
            for ((i, y) in listOf(35f, 24f, 13f).withIndex()) {
                paint.color = Theme.lighten(Theme.INK, i * .3f)
                path.reset(); path.moveTo(8f, y); path.cubicTo(18f, y - 5f, 30f, y + 5f, 40f, y)
                canvas.drawPath(path, paint)
            }
        } else if (ability == Ability.FLOATY) {
            // A lavender cloud, and nothing under it.
            path.reset(); path.moveTo(13f, 38f)
            path.cubicTo(0f, 38f, 3f, 21f, 15f, 23f)
            path.cubicTo(13f, 8f, 35f, 8f, 35f, 24f)
            path.cubicTo(48f, 22f, 47f, 39f, 35f, 39f); path.close()
            paint.style = Paint.Style.FILL; paint.color = Theme.LAVENDER; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawPath(path, paint)
        } else if (ability == Ability.GIGAJUMP) {
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            paint.strokeCap = Paint.Cap.ROUND; paint.strokeWidth = 4f
            canvas.drawLine(24f, 39f, 24f, 7f, paint)
            canvas.drawLine(24f, 7f, 12f, 19f, paint)
            canvas.drawLine(24f, 7f, 36f, 19f, paint)
            paint.color = Theme.MINT; canvas.drawLine(12f, 44f, 36f, 44f, paint)
        } else if (ability == Ability.DOUBLE_JUMP || ability == Ability.MIND_SYNERGY) {
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeCap = Paint.Cap.ROUND; paint.strokeWidth = 4f
            for (y in if (ability == Ability.MIND_SYNERGY) listOf(3f, 16f, 29f) else listOf(8f, 25f)) {
                path.reset(); path.moveTo(12f, y + 11f); path.lineTo(24f, y); path.lineTo(36f, y + 11f)
                canvas.drawPath(path, paint)
            }
            paint.color = Theme.MINT; canvas.drawLine(15f, 43f, 33f, 43f, paint)
        } else if (ability == Ability.ZAPPY) {
            // One fat bolt in the Eclipse cube's violet, full width from the top.
            path.reset(); path.moveTo(23f, 3f); path.lineTo(10f, 27f); path.lineTo(22f, 27f)
            path.lineTo(18f, 45f); path.lineTo(38f, 19f); path.lineTo(27f, 19f); path.lineTo(35f, 3f); path.close()
            paint.style = Paint.Style.FILL; paint.color = ECLIPSE; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawPath(path, paint)
        } else if (ability == Ability.POWER_STRETCH || ability == Ability.QUICK_BUBBLE || ability == Ability.LONG_BUBBLE) {
            paint.style = Paint.Style.FILL; paint.color = if (ability == Ability.POWER_STRETCH) Theme.LAVENDER else Theme.CYAN
            canvas.drawCircle(22f, 25f, 15f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; paint.strokeCap = Paint.Cap.ROUND
            canvas.drawCircle(22f, 25f, 15f, paint)
            canvas.drawLine(22f, 15f, 22f, 25f, paint); canvas.drawLine(22f, 25f, 28f, 28f, paint)
            canvas.drawLine(17f, 5f, 27f, 5f, paint)
            paint.style = Paint.Style.FILL; paint.color = Theme.WHITE
            canvas.drawCircle(37f, 36f, 9f, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK
            canvas.drawLine(32f, 36f, 42f, 36f, paint)
            if (ability != Ability.QUICK_BUBBLE) canvas.drawLine(37f, 31f, 37f, 41f, paint)
        } else {
            path.reset(); path.moveTo(28f, 4f); path.lineTo(10f, 27f); path.lineTo(23f, 27f)
            path.lineTo(20f, 44f); path.lineTo(39f, 19f); path.lineTo(26f, 19f); path.close()
            paint.style = Paint.Style.FILL; paint.color = Theme.YELLOW; canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE; paint.color = Theme.INK; canvas.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL; canvas.restore()
    }
}

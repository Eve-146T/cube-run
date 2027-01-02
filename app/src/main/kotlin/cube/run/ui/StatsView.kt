package cube.run.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cube.run.R
import cube.run.data.Progress
import cube.run.data.Stats

/**
 * Lifetime stats as a bento grid of candy tiles. The total score runs across the top, the
 * headline numbers (play time, runs, coins, distance) sit on wide and narrow tiles in their
 * picture's own colour, and the small counts share pastel tiles in rows of three. What the
 * menu and the results already show (the best score) is not repeated here.
 *
 * Rows share the page's height in proportion to their tier, so the grid fills the reference
 * 360 × 720 dp window without scrolling; a shorter pane keeps each row at its minimum and
 * scrolls instead of squashing the numbers. Tapping a tile only pokes it.
 */
@SuppressLint("ViewConstructor")
class StatsView(activity: Activity, kit: UiKit, onClosed: () -> Unit) :
    Page(activity, kit, activity.getString(R.string.stats_title), dark = false, onClosed = onClosed) {

    private enum class Tier(val rowDp: Float, val iconDp: Float, val numberSp: Int, val labelSp: Int) {
        HERO(100f, 60f, 44, 15), HEADLINE(82f, 40f, 30, 13), SMALL(62f, 24f, 22, 11)
    }

    /** [tint] picks a small tile's pastel when its picture's own colour would repeat a neighbour's or melt into the backdrop. */
    private class Entry(val icon: String, val label: Int, val value: String, val span: Int = 1, val tint: Int? = null, val art: Drawable? = null)

    init {
        setBackgroundColor(BACKDROP)
        val grid = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false; clipToPadding = false
            setPadding(dp(14f), dp(4f), dp(14f), dp(14f))
        }
        for ((tier, row) in rows()) {
            val line = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; clipChildren = false; clipToPadding = false
                minimumHeight = dp(tier.rowDp)
            }
            for ((i, entry) in row.withIndex()) line.addView(tile(entry, tier),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, entry.span.toFloat()).apply { if (i > 0) marginStart = dp(GAP) })
            // Weights follow the minimum heights, so sharing out a taller page never drops a row below its minimum.
            grid.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, tier.rowDp).apply {
                if (grid.childCount > 0) topMargin = dp(GAP)
            })
        }
        content.addView(object : ScrollView(activity) {
            override fun dispatchDraw(canvas: Canvas) {
                // The page leaves its children unclipped: tiles must stop below the title row.
                val saved = canvas.save()
                canvas.clipRect(0, scrollY, width, scrollY + height)
                super.dispatchDraw(canvas)
                canvas.restoreToCount(saved)
            }
        }.apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            // Tiles slip away under the title row softly instead of being cut off on a hard line.
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(18f))
            addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun rows(): List<Pair<Tier, List<Entry>>> = listOf(
        Tier.HERO to listOf(Entry("exactly_67", R.string.stats_score, whole(Stats[Stats.SCORE]), span = 3, art = StarIcon())),
        Tier.HEADLINE to listOf(
            Entry("insomniac", R.string.stats_time, time(Stats[Stats.PLAY_SECONDS]), span = 2),
            Entry("runner", R.string.stats_runs, big(Progress.runs.toLong())),
        ),
        Tier.HEADLINE to listOf(
            Entry("coins", R.string.stats_coins, big(Progress.totalCoins.toLong())),
            Entry("long_hauler", R.string.stats_distance, distance(Progress.metric("long_hauler").toLong()), span = 2),
        ),
        Tier.SMALL to listOf(
            Entry("bounces", R.string.stats_jumps, big(Stats[Stats.JUMPS]), tint = Theme.YELLOW),
            Entry("pile_driver", R.string.stats_slams, big(Stats[Stats.SLAMS]), tint = Theme.PINK),
            Entry("stage_fright", R.string.stats_rolls, big(Stats[Stats.ROLLS]), tint = Theme.MINT),
        ),
        Tier.SMALL to listOf(
            Entry("near_miss", R.string.stats_near_misses, big(Progress.metric("near_miss").toLong()), tint = Theme.ORANGE),
            Entry("bubble_popper", R.string.stats_bubble_saves, big(Stats[Stats.BUBBLE_SAVES]), tint = Theme.GRAPE),
            Entry("icarus", R.string.stats_second_winds, big(Stats[Stats.SECOND_WINDS]), tint = Theme.LIME),
        ),
        Tier.SMALL to listOf(
            Entry("powerups", R.string.stats_powerups, big(Progress.totalPowerups.toLong()), tint = Theme.PINK),
            Entry("boxes", R.string.stats_boxes, big(Progress.boxesOpened.toLong()), tint = Theme.MINT),
            Entry("just_browsing", R.string.stats_spent, big(Stats[Stats.COINS_SPENT]), tint = Theme.YELLOW),
        ),
        Tier.SMALL to listOf(
            Entry("house_loses", R.string.stats_jackpots, big(Stats[Stats.JACKPOTS]), tint = Theme.GRAPE),
            Entry("globetrotter", R.string.stats_portals, big(Stats[Stats.PORTALS]), tint = Theme.ORANGE),
            Entry("juggernaut", R.string.stats_crashes, big(Stats[Stats.CRASHES]), tint = Theme.PINK),
        ),
    )

    /**
     * One tile. Hero and headline tiles are their picture's own colour with the picture
     * straight on the face; small ones are a pastel of it with the picture on its candy tile.
     * Wide tiles put the words beside the picture, one-wide tiles put the label underneath.
     */
    private fun tile(entry: Entry, tier: Tier): LinearLayout = LinearLayout(context).apply {
        val accent = AchievementCards.accent(entry.icon)
        val bold = tier != Tier.SMALL
        val tint = entry.tint ?: accent
        val face = if (bold) accent else Theme.lighten(tint, .8f)
        val ink = if (bold) Theme.onColor(face) else Theme.INK
        val soft = if (bold) Theme.alpha(ink, 215) else Theme.darken(tint, .45f)
        background = slab(face, if (bold) Theme.darken(accent, .24f) else Theme.lerp(tint, face, .45f), if (tier == Tier.HERO) 26f else 20f)
        val pad = dp(if (tier == Tier.SMALL) 8f else 12f)
        setPaddingRelative(pad, dp(4f), pad, dp(4f) + kit.CARD_LIP)
        clipChildren = false; clipToPadding = false
        val label = context.getString(entry.label)
        contentDescription = "$label: ${entry.value}"
        isClickable = true; isFocusable = true
        setOnClickListener { Pokes.press(this) }

        val picture = ImageView(context).apply {
            setImageDrawable(entry.art ?: if (bold) achievementIcon(entry.icon) else AchievementTile(entry.icon, accent))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val number = fit(kit.text(entry.value, tier.numberSp.toFloat(), ink, 700, Gravity.START or Gravity.CENTER_VERTICAL), tier.numberSp / 2, tier.numberSp)
        val word = fit(kit.text(label, tier.labelSp.toFloat(), soft, 700, Gravity.START or Gravity.CENTER_VERTICAL), 8, tier.labelSp)
        val numberHeight = dp(tier.numberSp * 1.2f)
        val wordHeight = dp(tier.labelSp * 1.35f)
        val icon = dp(tier.iconDp)
        gravity = Gravity.CENTER_VERTICAL
        if (entry.span >= 2) {
            orientation = LinearLayout.HORIZONTAL
            addView(picture, LinearLayout.LayoutParams(icon, icon))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(number, LinearLayout.LayoutParams(-1, numberHeight))
                addView(word, LinearLayout.LayoutParams(-1, wordHeight))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(if (tier == Tier.HERO) 14f else 10f) })
        } else if (bold) {
            // Too narrow for the picture beside a big number: the word and the picture share the top line.
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(word, LinearLayout.LayoutParams(0, wordHeight, 1f))
                addView(picture, LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginStart = dp(4f) })
            }, LinearLayout.LayoutParams(-1, -2))
            addView(number, LinearLayout.LayoutParams(-1, numberHeight).apply { topMargin = dp(2f) })
        } else {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(picture, LinearLayout.LayoutParams(icon, icon))
                addView(number, LinearLayout.LayoutParams(0, numberHeight, 1f).apply { marginStart = dp(6f) })
            }, LinearLayout.LayoutParams(-1, -2))
            addView(word, LinearLayout.LayoutParams(-1, wordHeight).apply { topMargin = dp(3f) })
        }
    }

    /** A tile's face on its solid lip, the build every card page shares. */
    private fun slab(face: Int, lip: Int, radius: Float): Drawable = LayerDrawable(arrayOf(
        GradientDrawable().apply { cornerRadius = dpf(radius); setColor(lip) },
        GradientDrawable().apply { cornerRadius = dpf(radius); setColor(face) },
    )).apply { setLayerInset(1, 0, 0, 0, kit.CARD_LIP) }

    private fun fit(view: TextView, min: Int, max: Int) = view.apply {
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    private companion object {
        const val GAP = 8f
        /** The page's own flat backdrop: Settings' blue, as Stats opens from there. */
        const val BACKDROP = Theme.SETTINGS_BLUE

        /**
         * The hero has room for every digit, grouped by narrow spaces (48 213 977): a comma or a
         * dot would read as the decimal point next to the small tiles' 1.52M in some languages.
         */
        fun whole(n: Long): String = String.format(java.util.Locale.ROOT, "%,d", n).replace(',', '\u202F')

        /** 987, 12.3K, 4.56M: big enough to read at a glance. */
        fun big(n: Long): String = when {
            n >= 1_000_000_000L -> short(n / 1e9, "B")
            n >= 1_000_000L -> short(n / 1e6, "M")
            n >= 10_000L -> short(n / 1e3, "K")
            else -> n.toString()
        }

        fun short(v: Double, unit: String): String {
            val digits = if (v >= 100) 0 else if (v >= 10) 1 else 2
            val text = String.format(java.util.Locale.ROOT, "%.${digits}f", Math.floor(v * Math.pow(10.0, digits.toDouble())) / Math.pow(10.0, digits.toDouble()))
            return (if (text.contains('.')) text.trimEnd('0').trimEnd('.') else text) + unit
        }
    }

    /** Hours and minutes, "12:05 h". */
    private fun time(seconds: Long): String = context.getString(R.string.stats_hours, seconds / 3600, (seconds / 60) % 60)

    /** Metres up to 10 km, then kilometres. */
    private fun distance(metres: Long): String =
        if (metres < 10_000L) context.getString(R.string.stats_metres, metres.toString())
        else context.getString(R.string.stats_km, big(metres / 1000L).let { if (metres / 1000L < 10_000L) short(metres / 1000.0, "") else it })
}

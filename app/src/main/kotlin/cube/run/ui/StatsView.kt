package cube.run.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import cube.run.R
import cube.run.data.Progress
import cube.run.data.Scores
import cube.run.data.Stats

/**
 * Lifetime stats: a grid of candy tiles, an achievement icon, a big number and a word
 * each. The rows share the page's height, so the grid always fits without scrolling.
 * Tapping a tile only pokes it.
 */
@SuppressLint("ViewConstructor")
class StatsView(activity: Activity, kit: UiKit, onClosed: () -> Unit) :
    Page(activity, kit, activity.getString(R.string.stats_title), dark = false, onClosed = onClosed) {

    private class Entry(val icon: String, val label: Int, val value: String)

    init {
        val entries = entries()
        val grid = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false; clipToPadding = false
            setPadding(dp(14f), dp(4f), dp(14f), dp(14f))
        }
        for (row in entries.chunked(COLUMNS)) {
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false; clipToPadding = false }
            for ((i, entry) in row.withIndex()) line.addView(tile(entry), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i > 0) marginStart = dp(GAP)
            })
            grid.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { if (grid.childCount > 0) topMargin = dp(GAP) })
        }
        content.addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun entries(): List<Entry> = listOf(
        Entry("runner", R.string.stats_runs, big(Progress.runs.toLong())),
        Entry("two_ez", R.string.stats_best, big(Scores.best("cuberun").toLong())),
        Entry("exactly_67", R.string.stats_score, big(Stats[Stats.SCORE])),
        Entry("insomniac", R.string.stats_time, time(Stats[Stats.PLAY_SECONDS])),
        Entry("long_hauler", R.string.stats_distance, distance(Progress.metric("long_hauler").toLong())),
        Entry("coins", R.string.stats_coins, big(Progress.totalCoins.toLong())),
        Entry("just_browsing", R.string.stats_spent, big(Stats[Stats.COINS_SPENT])),
        Entry("bounces", R.string.stats_jumps, big(Stats[Stats.JUMPS])),
        Entry("pile_driver", R.string.stats_slams, big(Stats[Stats.SLAMS])),
        Entry("stage_fright", R.string.stats_rolls, big(Stats[Stats.ROLLS])),
        Entry("near_miss", R.string.stats_near_misses, big(Progress.metric("near_miss").toLong())),
        Entry("bubble_popper", R.string.stats_bubble_saves, big(Stats[Stats.BUBBLE_SAVES])),
        Entry("powerups", R.string.stats_powerups, big(Progress.totalPowerups.toLong())),
        Entry("boxes", R.string.stats_boxes, big(Progress.boxesOpened.toLong())),
        Entry("house_loses", R.string.stats_jackpots, big(Stats[Stats.JACKPOTS])),
        Entry("globetrotter", R.string.stats_portals, big(Stats[Stats.PORTALS])),
        Entry("icarus", R.string.stats_second_winds, big(Stats[Stats.SECOND_WINDS])),
        Entry("juggernaut", R.string.stats_crashes, big(Stats[Stats.CRASHES])),
    )

    private fun tile(entry: Entry): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = kit.cardDrawable(Theme.CARD, null, 20f)
        setPadding(dp(4f), dp(4f), dp(4f), dp(4f) + kit.CARD_LIP)
        val label = context.getString(entry.label)
        contentDescription = "$label: ${entry.value}"
        isClickable = true; isFocusable = true
        setOnClickListener { Pokes.press(this) }
        addView(ImageView(context).apply {
            setImageDrawable(AchievementTile(entry.icon, AchievementCards.accent(entry.icon)))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { bottomMargin = dp(2f) })
        addView(fit(kit.text(entry.value, 22f, Theme.INK, 800), 12, 22), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(26f)))
        addView(fit(kit.text(label, 12f, Theme.MUTED, 700), 8, 12), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16f)))
    }

    private fun fit(view: TextView, min: Int, max: Int) = view.apply {
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    private companion object {
        const val COLUMNS = 3
        const val GAP = 8f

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

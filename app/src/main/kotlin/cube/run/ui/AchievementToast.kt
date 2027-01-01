package cube.run.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.os.SystemClock
import android.text.Layout
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import cube.run.data.Achievements
import cube.run.ui.Anim.move

/**
 * A quiet companion: one award at a time, no sounds. In a run it keeps generous breathing room;
 * in the menus (a purchase, a toggle) it answers straight away and the next follows soon after.
 */
@SuppressLint("ViewConstructor")
class AchievementToast(activity: Activity, private val kit: UiKit) : FrameLayout(activity) {
    private val pending = LinkedHashMap<String, Achievements.Unlock>()
    private var active = false
    private var showing = false
    private var currentUnlock: Achievements.Unlock? = null
    private var nextAt = 0L
    private var gap = RUN_GAP
    private val badge = ImageView(activity)
    private val title = kit.text("", 15f, Theme.INK, 700, Gravity.START).apply {
        setSingleLine()
        setHorizontallyScrolling(false)
    }
    private val detail = kit.text("", 12f, Theme.INK, 700, Gravity.START)
    private val words = object : LinearLayout(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight - kit.dp(2f)
            val measurePaint = TextPaint(title.paint).apply {
                textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, title.resources.displayMetrics)
            }
            val needed = Layout.getDesiredWidth(title.text, measurePaint)
            if (needed > 0 && available > 0) {
                val fitted = measurePaint.textSize * (available / needed).coerceIn(.5f, 1f)
                if (kotlin.math.abs(title.textSize - fitted) > .1f) title.setTextSize(TypedValue.COMPLEX_UNIT_PX, fitted)
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }.apply {
        orientation = LinearLayout.VERTICAL
        addView(title, LinearLayout.LayoutParams(-1, -2))
        addView(detail, LinearLayout.LayoutParams(-1, -2).apply { topMargin = kit.dp(3f) })
    }
    private val card = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = kit.cardDrawable(Theme.WHITE, null, 20f)
        setPadding(kit.dp(14f), kit.dp(10f), kit.dp(16f), kit.dp(14f))
        addView(badge, LinearLayout.LayoutParams(kit.dp(46f), kit.dp(46f)))
        addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = kit.dp(12f) })
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        badge.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        title.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        detail.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val advance = Runnable { showNext() }
    private val retreat = Runnable {
        card.move().alpha(0f).translationY(-kit.dpf(8f)).setDuration(220).withEndAction {
            card.visibility = INVISIBLE
            showing = false
            currentUnlock = null
            schedule()
        }.start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        card.layoutParams.width = (MeasureSpec.getSize(widthMeasureSpec) - kit.dp(32f)).coerceIn(kit.dp(180f), kit.dp(340f))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    init {
        isClickable = false; isFocusable = false
        clipChildren = false; clipToPadding = false
        addView(card, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
    }

    /** Multiple thresholds crossed together become a single toast for the highest badge. */
    fun enqueue(unlocks: List<Achievements.Unlock>) {
        for (unlock in unlocks) {
            val old = pending[unlock.definition.id]
            if (old == null || unlock.tier > old.tier) pending[unlock.definition.id] = unlock
        }
        schedule()
    }

    /** Pause/page transitions hide immediately; waiting awards resume after gameplay resumes. */
    fun setRunActive(value: Boolean) = setActive(value, RUN_GRACE, RUN_GAP)

    /** Menus and their pages: an award earned there shows at once, over whatever page is open. */
    fun setMenuActive(value: Boolean) = setActive(value, 0L, MENU_GAP)

    private fun setActive(value: Boolean, grace: Long, gap: Long) {
        if (active == value) return
        active = value
        this.gap = gap
        removeCallbacks(advance); removeCallbacks(retreat)
        if (!value) {
            requeueInterrupted()
            Anim.cancelTree(card)
            card.visibility = INVISIBLE
            showing = false
        } else {
            nextAt = maxOf(nextAt, SystemClock.uptimeMillis() + grace)
            schedule()
        }
    }

    /** Call for a new run, so old awards never spill into the opening seconds. */
    fun reset() {
        setRunActive(false)
        pending.clear()
        currentUnlock = null
        nextAt = 0L
    }

    /** Pausing in the middle of the reveal must not consume an award the player missed. */
    private fun requeueInterrupted() {
        val interrupted = currentUnlock ?: return
        val laterTier = pending.remove(interrupted.definition.id)
        val resume = laterTier?.takeIf { it.tier > interrupted.tier } ?: interrupted
        val waiting = pending.toMap()
        pending.clear()
        pending[resume.definition.id] = resume
        pending.putAll(waiting)
        currentUnlock = null
    }

    private fun schedule() {
        if (!active || showing || pending.isEmpty() || !isAttachedToWindow) return
        removeCallbacks(advance)
        postDelayed(advance, (nextAt - SystemClock.uptimeMillis()).coerceAtLeast(0L))
    }

    private fun showNext() {
        if (!active || showing || pending.isEmpty()) return
        val first = pending.entries.first()
        val unlock = first.value
        pending.remove(first.key)
        // The badge this unlock earns: the one the trophy room hands over when it is claimed.
        badge.setImageDrawable(rewardArt(unlock.definition.tiered, unlock.tier, true))
        title.text = context.achievementTitle(unlock.definition.id)
        val reward = Achievements.reward(unlock.definition, unlock.tier)
        detail.text = kit.coins(number(reward), 12f)
        val tier = if (unlock.definition.tiered) context.achievementTierName(unlock.tier)
            else context.getString(cube.run.R.string.achievement_challenge_complete)
        card.contentDescription = context.getString(
            cube.run.R.string.achievement_toast_description,
            title.text,
            tier,
            context.getString(cube.run.R.string.achievement_reward_description, number(reward)),
        )
        showing = true
        currentUnlock = unlock
        card.visibility = VISIBLE
        Anim.reset(card)
        Anim.riseIn(card, 0L, -kit.dpf(10f), 280L)
        nextAt = SystemClock.uptimeMillis() + gap
        postDelayed(retreat, 2800L)
    }

    private companion object {
        const val RUN_GRACE = 2200L
        const val RUN_GAP = 10000L
        /** Shown for 2.8 s and faded out: the next waits only a breath after that. */
        const val MENU_GAP = 3400L
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); schedule() }
    override fun onDetachedFromWindow() {
        removeCallbacks(advance); removeCallbacks(retreat)
        requeueInterrupted()
        Anim.cancelTree(card)
        showing = false
        card.visibility = INVISIBLE
        super.onDetachedFromWindow()
    }
}

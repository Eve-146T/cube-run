package cube.run.ui

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView

/**
 * The motion vocabulary. Every screen uses the same handful of moves so the
 * app feels like one thing: things *pop* in with a little overshoot, *rise*
 * into place, *pulse* when their value changes, *breathe* while waiting, and
 * *shake* when they refuse.
 */
object Anim {
    /** One-shot effects must not update detached pages or call their completion work. */
    fun cancelOnDetach(v: View, animator: ValueAnimator) {
        val attachment = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { animator.cancel() }
        }
        v.addOnAttachStateChangeListener(attachment)
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                v.removeOnAttachStateChangeListener(attachment)
            }
        })
    }
    /**
     * Over the GL surface, a moving or fading view was seen painted only
     * partly (cut off mid-slide, stale mid-fade) until something else forced
     * a full paint. Custom drawing changes invalidate the view and the window;
     * property-only motion uses [repaintWindow] to preserve cached artwork.
     */
    fun repaint(v: View) {
        v.invalidate()
        v.rootView?.invalidate()
    }

    /** Property changes already dirty their RenderNode; keep cached contents intact over GL. */
    fun repaintWindow(v: View) { v.rootView?.invalidate() }

    /** Replace a motion, including its pending end action and remembered timing. */
    fun View.move(): android.view.ViewPropertyAnimator {
        animate().cancel()
        return animate().withEndAction(null).setStartDelay(0).setInterpolator(ease).setUpdateListener { repaintWindow(this) }
    }

    val spring = OvershootInterpolator(1.8f)
    val springSoft = OvershootInterpolator(1.1f)
    val ease = DecelerateInterpolator(1.6f)

    /** Immediate tap response; completion never holds up the control's action. */
    fun tap(v: View) {
        v.scaleX = .97f; v.scaleY = .97f
        v.move().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(springSoft).start()
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun pressFeedback(v: View) {
        v.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN ->
                    v.move().scaleX(.97f).scaleY(.97f).setDuration(45).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    v.move().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(springSoft).start()
            }
            false
        }
    }

    /** Refresh layout after an entrance without resetting newer animation state. */
    private fun settle(v: View) {
        // The animator already reached its targets. Do not overwrite properties
        // owned by newer feedback (a pulse may have started during this entrance).
        v.requestLayout()
        (v.parent as? View)?.requestLayout()
        repaint(v)
    }

    /** Restore reused views before a new entrance, including interrupted slides. */
    fun reset(v: View) {
        v.animate().cancel()
        v.animate().withEndAction(null).setStartDelay(0)
        v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f
        v.translationX = 0f; v.translationY = 0f
        repaint(v)
    }

    /** Record [v]'s drawing (and its text and pictures) ahead of its first frame, without keeping a layer. */
    fun prepaint(v: View) {
        if (v.width == 0 || v.height == 0 || v.layerType != View.LAYER_TYPE_NONE) return
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        v.buildLayer()
        v.setLayerType(View.LAYER_TYPE_NONE, null)
    }

    fun cancelTree(v: View) {
        v.animate().cancel()
        if (v is ViewGroup) for (i in 0 until v.childCount) cancelTree(v.getChildAt(i))
    }

    /** Scale + fade in with overshoot. */
    fun popIn(v: View, delay: Long = 0, from: Float = 0.5f, duration: Long = 320, onEnd: () -> Unit = {}) {
        reset(v)
        v.alpha = 0f; v.scaleX = from; v.scaleY = from
        v.move().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(duration).setInterpolator(spring).withEndAction { settle(v); onEnd() }.start()
    }

    /** Slide up into place + fade in (no overshoot: translations never leave their parent's clip). */
    fun riseIn(v: View, delay: Long = 0, distancePx: Float, duration: Long = 300, layoutOnEnd: Boolean = true) {
        reset(v)
        v.alpha = 0f; v.translationY = distancePx
        v.move().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(duration).setInterpolator(ease).withEndAction { if (layoutOnEnd) settle(v) else repaint(v) }.start()
    }

    /** Slide in from the side + fade in. */
    fun slideIn(v: View, delay: Long = 0, fromX: Float, duration: Long = 360) {
        reset(v)
        v.alpha = 0f; v.translationX = fromX
        v.move().alpha(1f).translationX(0f).setStartDelay(delay).setDuration(duration).setInterpolator(ease).withEndAction { settle(v) }.start()
    }

    /** Every child of [group] rises in, one after the other. */
    fun stagger(group: ViewGroup, distancePx: Float, first: Long = 40, step: Long = 35) {
        for (i in 0 until group.childCount) riseIn(group.getChildAt(i), first + i * step, distancePx)
    }

    /** A quick swell on a value change. */
    fun pulse(v: View, amount: Float = 1.25f, duration: Long = 200) {
        // Replace only scale: cancelling the whole animator would strand an
        // in-flight entrance's alpha/translation at an intermediate value.
        v.scaleX = amount; v.scaleY = amount
        // Cache the outlined digits/pill for the pulse. Invalidating the view itself every
        // frame re-rasterizes the text as scores and coins arrive faster late in a run.
        val animator = v.animate()
        // Repeating withLayer while a pulse is running captures HARDWARE as the restore
        // type, leaking that layer after the last pulse. Let its original cleanup own it.
        if (v.layerType == View.LAYER_TYPE_NONE) animator.withLayer()
        animator.scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(duration).setInterpolator(ease)
            .setUpdateListener { v.rootView?.invalidate() }.start()
    }

    /** A sideways "no". */
    fun shake(v: View, px: Float) {
        v.animate().cancel(); v.translationX = 0f
        v.move().translationX(px).setDuration(45).withEndAction {
            v.move().translationX(-px * 0.7f).setDuration(45).withEndAction {
                v.move().translationX(0f).setDuration(90).setInterpolator(spring).start()
            }.start()
        }.start()
    }

    /** A soft repeating alpha breath; cancel the returned animator when done. */
    fun breathe(v: View, min: Float = 0.5f, max: Float = 1f, period: Long = 800, gain: (() -> Float)? = null): ValueAnimator =
        ValueAnimator.ofFloat(min, max).apply {
            duration = period; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            cacheTransform(v, this)
            // [gain] scales the breath, so a hint can fade in underneath it.
            addUpdateListener { a -> v.alpha = (a.animatedValue as Float) * (gain?.invoke() ?: 1f); repaintWindow(v) }
            start()
        }

    /** A slow up/down bob (idle showpieces). Drawn from a cached layer, so outlined text glides instead of shimmering. */
    fun bob(v: View, px: Float, period: Long = 1400): ValueAnimator =
        ValueAnimator.ofFloat(-px, px).apply {
            duration = period; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            cacheTransform(v, this)
            addUpdateListener { a -> v.translationY = a.animatedValue as Float; repaintWindow(v) }
            start()
        }

    /** A slow heartbeat scale (idle attention). */
    fun heartbeat(v: View, amount: Float = 1.05f, period: Long = 900): ValueAnimator =
        ValueAnimator.ofFloat(1f, amount, 1f).apply {
            duration = period; repeatCount = ValueAnimator.INFINITE
            cacheTransform(v, this)
            addUpdateListener { a -> val s = a.animatedValue as Float; v.scaleX = s; v.scaleY = s; repaintWindow(v) }
            start()
        }

    private fun cacheTransform(v: View, animator: ValueAnimator) {
        val previous = v.layerType
        if (previous == View.LAYER_TYPE_NONE) {
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            animator.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { v.setLayerType(previous, null) }
            })
        }
        cancelOnDetach(v, animator)
    }

    /** Roll [t] from [from] to [to] (a balance draining, a stock growing), no ticks. */
    fun countTo(t: TextView, from: Int, to: Int, ms: Long, format: (Int) -> String = { it.toString() }): ValueAnimator =
        ValueAnimator.ofInt(from, to).apply {
            duration = ms
            interpolator = ease
            var last = from
            t.text = format(from)
            addUpdateListener { a ->
                val value = a.animatedValue as Int
                if (value != last) { last = value; t.text = format(value) }
            }
            cancelOnDetach(t, this)
            start()
        }

    /**
     * Count [t] from 0 to [to]. [format] renders a value.
     * Returns the animator (null when there is nothing to count).
     */
    fun countUp(t: TextView, to: Int, ms: Long, format: (Int) -> String = { it.toString() }): ValueAnimator? {
        if (to <= 0) { t.text = format(0); return null }
        return ValueAnimator.ofInt(0, to).apply {
            duration = ms
            interpolator = DecelerateInterpolator(1.4f)
            var last = 0
            t.text = format(0)
            addUpdateListener { a ->
                val v = a.animatedValue as Int
                if (v != last) { last = v; t.text = format(v) }
            }
            cancelOnDetach(t, this)
            start()
        }
    }
}

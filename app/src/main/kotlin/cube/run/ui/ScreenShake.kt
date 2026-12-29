package cube.run.ui

import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.LinearInterpolator
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shakes the whole screen, the game and every page over it, from any thread.
 * The root grows a touch while it shakes so its edges never show the window behind.
 */
object ScreenShake {
    private val main = Handler(Looper.getMainLooper())
    private var root = WeakReference<View>(null)
    private var running: ValueAnimator? = null

    fun attach(v: View) { root = WeakReference(v) }

    /** Up to [px] pixels of jolt, dying away over [ms]. */
    fun kick(px: Float, ms: Long = 420) {
        main.post {
            val v = root.get() ?: return@post
            running?.cancel()
            running = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = ms; interpolator = LinearInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    val left = (1f - t) * (1f - t)
                    v.translationX = px * left * sin(t * 2f * PI.toFloat() * 7f)
                    v.translationY = px * left * 0.8f * sin(t * 2f * PI.toFloat() * 5.5f + 1.3f)
                    val grow = 1f + 2.2f * px * left / v.width.coerceAtLeast(1)
                    v.scaleX = grow; v.scaleY = grow
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a: android.animation.Animator) {
                        v.translationX = 0f; v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f
                    }
                })
                start()
            }
        }
    }
}

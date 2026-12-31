package cube.run.intro

import android.annotation.TargetApi
import android.app.Activity
import android.graphics.drawable.Drawable
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.window.SplashScreenView

/**
 * Back into a kept run, Android's splash is held over the game until the frozen run is drawn.
 * Its copied icon surface is empty for the frame Android hands the splash over in (see
 * [OpeningSplashHandoff]), which flashed a cubeless frame, and a surface does not fade with its
 * view. So a view stands in for it: the splash's own still cube ([still]) once the icon has stopped,
 * or, while it still turns (back into a live process), the native cube on Android's own clock
 * ([turning]), as the launch hand-off draws it.
 */
@TargetApi(31)
class ThawSplashStandIn(private val activity: Activity, private val still: () -> Drawable,
                        private val turning: (startEpochMillis: Long, durationMillis: Long) -> View) {
    private val decor = activity.window.decorView as ViewGroup
    private var seen: SplashScreenView? = null
    private val beforeDraw = ViewTreeObserver.OnPreDrawListener {
        // Android adds the splash to the decor a frame before it calls the exit listener.
        for (i in 0 until decor.childCount) (decor.getChildAt(i) as? SplashScreenView)?.let(::standIn)
        true
    }

    fun install() = decor.viewTreeObserver.addOnPreDrawListener(beforeDraw)

    fun standIn(splash: SplashScreenView) {
        if (seen === splash) return
        seen = splash
        dispose()
        val start = splash.iconAnimationStart ?: return
        val length = splash.iconAnimationDuration ?: return
        val stillTurning = start.toEpochMilli() + length.toMillis() > System.currentTimeMillis()
        (splash.iconView as? SurfaceView)?.visibility = View.GONE
        val cube = (if (stillTurning) turning(start.toEpochMilli(), length.toMillis()) else View(activity).apply { background = still() })
            .apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        splash.addView(cube, FrameLayout.LayoutParams(-1, -1))
        // Before this very frame's draw: size it now rather than wait for the next layout.
        cube.measure(View.MeasureSpec.makeMeasureSpec(splash.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(splash.height, View.MeasureSpec.EXACTLY))
        cube.layout(0, 0, splash.width, splash.height)
    }

    fun dispose() { if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(beforeDraw) }
}

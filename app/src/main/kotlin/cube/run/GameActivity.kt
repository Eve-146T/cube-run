package cube.run

import android.os.Bundle
import android.view.WindowManager
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.MotionEvent
import android.view.KeyEvent
import android.widget.FrameLayout
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import cube.run.core.GameHostSession
import cube.run.core.Stage
import cube.run.core.PhysicalInput
import cube.run.data.Progress
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.game.CubeRun
import cube.run.ui.Hud
import android.view.View

/** Single-game launcher host: builds the HUD over the libGDX surface and runs Cube Run. */
open class GameActivity : AndroidApplication() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(cube.run.data.Languages.wrap(newBase))
    }

    private var languageResources: android.content.res.Resources? = null
    override fun getResources(): android.content.res.Resources = languageResources ?: super.getResources()
    private lateinit var hostSession: GameHostSession
    private var changingLanguage = false

    /** Rebuild only the localized overlay; the GL surface and world keep running uninterrupted. */
    fun changeLanguage(code: String) {
        if (changingLanguage || code == cube.run.data.Languages.current(this)) return
        val parent = hud.parent as? FrameLayout ?: return
        require(cube.run.data.Languages.options.any { it.code == code })
        changingLanguage = true
        cube.run.data.Languages.select(this, code)
        val previous = hud
        previous.settleLanguageTransition()
        languageResources = cube.run.data.Languages.wrap(baseContext).resources
        hud = Hud(this).apply {
            layoutDirection = resources.configuration.layoutDirection
            setBest(Scores.best(SCORE_ID))
            showLanguagesAfterChange()
            alpha = 0f
        }
        hostSession.attach(hud)
        parent.addView(hud, FrameLayout.LayoutParams(-1, -1))
        parent.requestApplyInsets()
        // Block taps during the crossfade, including outside-menu taps, until both trees settle.
        val blocker = View(this).apply { isClickable = true; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        parent.addView(blocker, FrameLayout.LayoutParams(-1, -1))
        previous.animate().alpha(0f).setDuration(180).start()
        hud.animate().alpha(1f).setDuration(180).withEndAction {
            parent.removeView(previous)
            parent.removeView(blocker)
            changingLanguage = false
            hud.resumeLanguageIdle()
        }.start()
    }

    private lateinit var hud: Hud
    private lateinit var game: CubeRun
    private var returningToMenu = false
    private var foreground = false
    private var pauseAfterReset = false

    /** Keep the pause card over the live surface until the new run has been submitted.
     * The dev idle bot restarts the same way after a crash, and keeps playing. */
    fun restartFromPause(idleBot: Boolean = false) {
        if (returningToMenu || isFinishing || isDestroyed) return
        returningToMenu = true
        pauseAfterReset = false
        hud.beginPauseRestart()
        com.badlogic.gdx.Gdx.app.postRunnable {
            game.abandonRun()
            hostSession.resetToMenu()
            game.restartRun(idleBot)
            game.afterNextSceneFrame {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        hud.finishPauseRestart()
                        if (!foreground || pauseAfterReset) hud.autoPause()
                    }
                    returningToMenu = false
                }
            }
        }
    }

    /**
     * RESUME LATER: keep the run exactly as it is and close the app. Opening it again goes
     * straight back into the frozen run (see `resume.md`). The task leaves recents too:
     * nothing half-closed is left behind.
     */
    fun resumeLater() {
        if (returningToMenu || isFinishing || isDestroyed) return
        returningToMenu = true
        com.badlogic.gdx.Gdx.app.postRunnable {
            val kept = game.suspendRun()
            runOnUiThread {
                returningToMenu = false
                if (kept) finishAndRemoveTask() // onPause waits for the write (RunVault.flush)
            }
        }
    }

    /** Results and pause return to the live menu instead of rebuilding Android and GL. From the pause card this quits the run. */
    fun returnToMenu() {
        if (returningToMenu || isFinishing || isDestroyed) return
        returningToMenu = true
        com.badlogic.gdx.Gdx.app.postRunnable {
            game.abandonRun()
            hostSession.resetToMenu()
            game.resetToMenu()
            // Like RESTART: the pause card or the results stay until the menu's scene is drawn,
            // so the menu never shows over the frozen run before the cut to its world.
            game.afterNextSceneFrame {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) hud.finishMenuReturn()
                    returningToMenu = false
                }
            }
        }
    }
    private val physicalInput = PhysicalInput { action ->
        Stage.userInteraction()
        if (::hud.isInitialized && hud.handlePhysicalAction(action)) return@PhysicalInput
        if (::game.isInitialized) {
            val host = this
            com.badlogic.gdx.Gdx.app.postRunnable {
                if (!host.isFinishing && !host.isDestroyed) game.onPhysicalAction(action)
            }
        }
    }
    private var openingClock: cube.run.intro.OpeningClock? = null
    private var gameSurface: SurfaceView? = null
    private var openingSplash: cube.run.intro.OpeningSplashHandoff? = null
    private var backCallback: android.window.OnBackInvokedCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        cube.run.core.LaunchTrace.mark("activity start")
        super.onCreate(savedInstanceState)
        // A crash report nobody has seen yet takes over the launch.
        if (savedInstanceState == null && cube.run.crash.CrashCatcher.showPending(this)) { handedToCrashScreen = true; return }
        cube.run.core.LaunchTrace.mark("crash check")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Debug builds only: adb shortcuts for testing individual sections and worlds.
        if (BuildConfig.DEBUG) {
            if (intent.hasExtra("section") || intent.hasExtra("pillworld") || intent.hasExtra("spaceworld") || intent.hasExtra("loopworld") || intent.hasExtra("bonusnow"))
                Settings.leavePerformanceCourse()
            // Opt-in APK preset: survives launcher starts and RESTART without adb extras.
            if (BuildConfig.JACKPOT_TEST_WORLD && !Settings.performanceCourse) {
                Settings.setDevMode(true)
                Progress.enterDev()
                Settings.testSection = 56 // MOTHERLODE: an obstacle-free field of coins.
                Settings.testPillWorld = false; Settings.testLoopWorld = -1
                Settings.testBonus = -1
                Settings.testBonusNow = -1
                Progress.buy(cube.run.data.Wardrobe.CUBE, 1)
                Progress.equip(cube.run.data.Wardrobe.CUBE, 1)
            }
            if (intent.getBooleanExtra("dev", false) && !Settings.devMode) { Settings.setDevMode(true); Progress.enterDev(); Progress.stockDev() }
            intent.getIntExtra("section", -2).let { if (it >= -1) { Settings.testSection = it; Settings.testPillWorld = false; Settings.testLoopWorld = -1 } }
            if (intent.hasExtra("pillworld")) Settings.testPillWorld = intent.getBooleanExtra("pillworld", false)
            if (intent.hasExtra("spaceworld")) Settings.testLoopWorld = if (intent.getBooleanExtra("spaceworld", false)) cube.run.data.Bonus.SPACE else -1
            intent.getIntExtra("loopworld", -2).let { if (it >= -1) Settings.testLoopWorld = it }
            intent.getIntExtra("bonus", -2).let { if (it >= -1) Settings.testBonus = it }
            intent.getIntExtra("world", -2).let { if (it >= -1) Settings.testWorld = it }
            intent.getIntExtra("boxes", -1).let { if (it >= 0) Settings.testBoxes = it }
            intent.getIntExtra("bonusnow", -2).let { if (it >= -1) Settings.testBonusNow = it }
            intent.getFloatExtra("jetevery", -2f).let { if (it >= -1f) Settings.testJetEvery = it }
            if (intent.hasExtra("keeprun")) Settings.testKeepsRuns = intent.getBooleanExtra("keeprun", false)
            // A drill goes on over a locked phone's lock screen, as instrumentation tests do.
            if (Settings.testKeepsRuns) { setShowWhenLocked(true); setTurnScreenOn(true) }
            intent.getStringExtra("crash")?.let { cube.run.crash.CrashDrill.start(this, it) }
            intent.getIntExtra("horizon", -1).let { if (it >= 0) cube.run.game.world.biome.BiomeScene.horizon = it }
        }
        val session = GameHostSession(this, SCORE_ID)
        hostSession = session
        // RESTART relaunches with this extra: the run begins on the first frame, no "tap to start".
        // Android recreating that activity later (its process died in the background) hands the same
        // intent back with a saved state: no RESTART then, and the run kept meanwhile must not be lost to it.
        val restarting = intent.hasExtra(Hud.EXTRA_AUTOSTART) && savedInstanceState == null
        // A run kept for later takes the launch: no opening, no menu, straight back into it.
        val thawing = cube.run.data.RunVault.pending.takeUnless { restarting }
        val launchOpening = !intent.hasExtra(Hud.EXTRA_AUTOSTART) && savedInstanceState == null && thawing == null
        val clock = if (launchOpening) cube.run.intro.OpeningClock(cube.run.intro.LaunchAppearance.saved(this), holdForScene = true).also { openingClock = it } else null
        val firstWorld = when {
            Settings.testPillWorld -> 1
            Settings.testWorld >= 0 -> Settings.testWorld
            else -> cube.run.data.RunVault.pending?.world ?: cube.run.intro.LaunchAppearance.plannedWorld(this) ?: cube.run.data.Worlds.all.random().id
        }
        val splashStyle = cube.run.intro.LaunchAppearance.savedStyle(this) // what Android is showing now
        // The next launch's world is drawn now, so its splash is already painted in that world's colours.
        cube.run.intro.LaunchAppearance.remember(this, cube.run.data.Worlds.all.random().id)
        game = CubeRun(session, autoStart = intent.getBooleanExtra(Hud.EXTRA_AUTOSTART, false) && thawing == null,
            idleBotStart = intent.getBooleanExtra(Hud.EXTRA_IDLE_BOT, false), launchOpening = launchOpening,
            openingClock = clock, firstWorld = firstWorld, thawing = thawing)
        val openingTouch = if (clock != null) cube.run.intro.NativeCubeView(this, clock,
            cube.run.data.Skins.get(Progress.skin), cube.run.data.Worlds.get(firstWorld).hue).apply {
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { com.badlogic.gdx.Gdx.app.postRunnable { game.finishOpening() } }
        } else null
        var openingAmount = if (launchOpening) 0f else 1f
        var finishReported = false
        if (launchOpening) {
            game.onOpeningProgress = { amount -> runOnUiThread {
                openingAmount = amount
                if (::hud.isInitialized) {
                    hud.setOpeningProgress(amount)
                    if (amount >= 1f) {
                        (openingTouch?.parent as? FrameLayout)?.removeView(openingTouch)
                        if (!finishReported) {
                            finishReported = true
                            openingSplash?.dispose()
                            cube.run.core.LaunchTrace.mark("opening finished")
                        }
                    }
                }
            } }
        } else {
            hud = Hud(this, returningToMenu = intent.hasExtra(Hud.EXTRA_AUTOSTART) && !intent.getBooleanExtra(Hud.EXTRA_AUTOSTART, false),
                thawing = thawing != null)
            hud.setBest(Scores.best(SCORE_ID)); session.attach(hud)
            if (thawing != null) hud.alpha = 0f // TAP TO RESUME waits for the frozen run to be drawn under it
        }

        val config = AndroidApplicationConfiguration().apply {
            useImmersiveMode = true
            useAccelerometer = false
            useCompass = false
            useRotationVectorSensor = false
            // All game audio uses SoundFx. Avoid opening a second, unused SoundPool.
            disableAudio = true
            useGL30 = true // libGDX falls back to GLES 2 where GLES 3 is unavailable
            numSamples = 2
            r = 8; g = 8; b = 8; a = 8
            depth = 24 // 16-bit z-fights at the far end of the long draw distance
        }
        cube.run.core.LaunchTrace.mark("gdx host begin")
        val gameView = initializeForView(game, config)
        cube.run.core.LaunchTrace.mark("gdx host ready")
        gameSurface = gameView as? SurfaceView
        // Explicitly request the game's render cadence; Android can still lower
        // it for battery/thermal policy. Never change the user's display settings.
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        val mode = display.supportedModes.filter {
            it.physicalWidth == display.mode.physicalWidth && it.physicalHeight == display.mode.physicalHeight && it.refreshRate <= 90.5f
        }.maxByOrNull { it.refreshRate } ?: display.mode
        window.attributes = window.attributes.apply { preferredRefreshRate = mode.refreshRate }
        (gameView as? SurfaceView)?.holder?.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = requestRate(holder)
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = requestRate(holder)
            override fun surfaceDestroyed(holder: SurfaceHolder) {}
            private fun requestRate(holder: SurfaceHolder) {
                if (android.os.Build.VERSION.SDK_INT >= 30 && holder.surface.isValid)
                    holder.surface.setFrameRate(mode.refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
        })

        val root = FrameLayout(this).apply {
            setBackgroundColor(cube.run.intro.OpeningPose.INK)
            clipToPadding = false
            // Some devices (including keypad phones) cannot hide their navigation
            // bar. Keep both the GL viewport and controls inside the usable window.
            setOnApplyWindowInsetsListener { view, insets ->
                // Split screen can keep a status bar visible. Reserve it for the
                // HUD, but let the scene fill that area behind the status icons.
                fun extendScene(top: Int) {
                    for (scene in listOfNotNull(gameView, openingTouch)) {
                        val params = scene.layoutParams as? FrameLayout.LayoutParams ?: continue
                        if (params.topMargin != -top) {
                            params.topMargin = -top
                            scene.layoutParams = params
                        }
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                    val gestureOverlay = insets.getInsets(android.view.WindowInsets.Type.systemGestures()).bottom > 0 &&
                        insets.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom == 0
                    val bottom = if (gestureOverlay) insets.getInsets(android.view.WindowInsets.Type.captionBar()).bottom else bars.bottom
                    val reservedTop = insets.getInsets(android.view.WindowInsets.Type.navigationBars() or
                        android.view.WindowInsets.Type.captionBar()).top
                    // Revealing transient bars in fullscreen must not move the
                    // menu anchors. Permanent cutouts still reach the HUD.
                    val top = if (isInMultiWindowMode) bars.top else reservedTop
                    view.setPadding(bars.left, top, bars.right, bottom)
                    extendScene((top - reservedTop).coerceAtLeast(0))
                    insets.inset(bars.left, top, bars.right, bottom)
                } else {
                    @Suppress("DEPRECATION")
                    val bars = intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                    val top = if (isInMultiWindowMode) bars[1] else 0
                    view.setPadding(bars[0], top, bars[2], bars[3])
                    extendScene(top)
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        insets.inset(bars[0], top, bars[2], bars[3])
                    } else {
                        @Suppress("DEPRECATION")
                        insets.replaceSystemWindowInsets(0, 0, 0, 0)
                    }
                }
            }
        }
        root.addView(gameView, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        if (::hud.isInitialized) root.addView(hud, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        openingTouch?.let { root.addView(it, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT) }
        // Back into a kept run: the launch picture stays up, exactly as Android drew it,
        // until the frozen run is on screen beneath it, then melts into it. No black cut, no pop.
        // The splash's own cube where its turn ended (launch_background's cube is always the classic rose one):
        // anything else changes colour under Android's splash as it is handed over.
        fun splashPicture(): android.graphics.drawable.Drawable {
            if (splashStyle == 0) return getDrawable(R.drawable.launch_background)!!
            val themed = android.view.ContextThemeWrapper(this, splashStyle)
            val cube = (themed.getDrawable(R.drawable.launch_cube_motion) as? android.graphics.drawable.AnimatedVectorDrawable)
                ?.apply { start(); stop() } // stop() ends it: the pose and colours Android's splash stands still in
                ?: return themed.getDrawable(R.drawable.launch_background)!!
            val size = Math.round(288 * resources.displayMetrics.density)
            return android.graphics.drawable.LayerDrawable(arrayOf(android.graphics.drawable.ColorDrawable(getColor(R.color.bg)), cube)).apply {
                setLayerSize(1, size, size); setLayerGravity(1, android.view.Gravity.CENTER)
            }
        }
        val thawCover = if (thawing != null) View(this).apply {
            background = splashPicture()
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = true // nothing under it can be tapped before the run is there
        } else null
        thawCover?.let { root.addView(it, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT) }
        var thawSplash: View? = null
        var thawRevealed = false
        fun revealThaw() {
            if (thawRevealed || isFinishing || isDestroyed) return
            thawRevealed = true
            val fade = 340L
            val ease = android.view.animation.DecelerateInterpolator(1.6f)
            thawSplash?.let { splash ->
                splash.animate().alpha(0f).scaleX(1.12f).scaleY(1.12f).setDuration(fade).setInterpolator(ease)
                    .withEndAction { if (android.os.Build.VERSION.SDK_INT >= 31) (splash as android.window.SplashScreenView).remove() }.start()
            }
            thawSplash = null
            thawCover?.animate()?.alpha(0f)?.scaleX(1.12f)?.scaleY(1.12f)?.setDuration(fade)?.setInterpolator(ease)
                ?.withEndAction { root.removeView(thawCover) }?.start()
            if (::hud.isInitialized) hud.animate().alpha(1f).setStartDelay(fade - 80L).setDuration(240L).start()
        }
        var splashHandoff = false
        var sceneReady = false
        fun revealScene() {
            if (!sceneReady || splashHandoff || isFinishing || isDestroyed) return
            cube.run.core.LaunchTrace.mark("scene revealed")
            openingTouch?.drawingCube = false
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            if (clock != null && openingTouch != null) {
                openingSplash = cube.run.intro.OpeningSplashHandoff(this, openingTouch, clock,
                    onBegin = { splashHandoff = true },
                    onRemoved = {
                        game.afterFreshSceneFrame { runOnUiThread {
                            splashHandoff = false
                            sceneReady = true
                            revealScene()
                        } }
                    }).also { it.install() }
            } else if (thawCover != null) {
                val standIn = cube.run.intro.ThawSplashStandIn(this, ::splashPicture) { start, length ->
                    val clock = cube.run.intro.OpeningClock(cube.run.intro.LaunchAppearance.saved(this)).apply { adoptSystemStart(start, length) }
                    cube.run.intro.NativeCubeView(this, clock, cube.run.data.Skins.get(Progress.skin), cube.run.data.Worlds.get(firstWorld).hue)
                }.also { it.install() }
                splashScreen.setOnExitAnimationListener { splash ->
                    standIn.standIn(splash)
                    // Hold Android's splash too, and fade it with the cover once the run is drawn. Back into a
                    // live process the run can be drawn first: the splash, still turning, then melts on its own
                    // (removed at once it would cut to the cover's still cube for a frame).
                    if (thawRevealed) splash.animate().alpha(0f).scaleX(1.12f).scaleY(1.12f).setDuration(340L)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).withEndAction { splash.remove() }.start()
                    else thawSplash = splash
                }
            } else splashScreen.setOnExitAnimationListener { it.remove() }
        }
        game.onSceneFrame = { runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            sceneReady = true
            revealScene()
            // One more frame in hand before the cover lifts: the first ones can still hitch while shaders warm.
            if (thawCover != null) root.postDelayed({ revealThaw() }, 60L)
            if (launchOpening) root.postDelayed({
                if (!isFinishing && !isDestroyed && !::hud.isInitialized) {
                    cube.run.core.LaunchTrace.mark("hud begin")
                    hud = Hud(this, openingEntrance = true); hud.setBest(Scores.best(SCORE_ID))
                    hud.setOpeningProgress(openingAmount)
                    root.addView(hud, 1, FrameLayout.LayoutParams(-1, -1))
                    root.requestApplyInsets()
                    session.attach(hud)
                    if (openingAmount >= 1f) openingTouch?.let { root.removeView(it) }
                    cube.run.core.LaunchTrace.mark("hud ready")
                }
            }, 40L)
        } }
        // TCL Flip 2's Activity.setContentView enables a proprietary 30px MenuBar
        // in DecorView, even in immersive mode and outside system-bar insets.
        // Install directly on Window to avoid that hook. Our NoActionBar theme
        // doesn't need Activity's action-bar initialization; Window still sends
        // onContentChanged and requests insets for the entire game/HUD tree.
        window.setContentView(root)
        cube.run.ui.ScreenShake.attach(root)
        if (thawCover != null) root.postDelayed({ revealThaw() }, 5_000L) // the run never drew: show what there is
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val decor = window.decorView as android.view.ViewGroup
            // DecorView forces status-bar consumption in split screen even with
            // decorFitsSystemWindows=false. Let the game own that inset instead:
            // its scene fills the pane and its HUD reserves space for the icons.
            decor.setOnApplyWindowInsetsListener { view, insets ->
                val applied = view.onApplyWindowInsets(insets)
                val status = insets.getInsets(android.view.WindowInsets.Type.statusBars())
                val remaining = applied.getInsets(android.view.WindowInsets.Type.statusBars())
                val consumedTop = (status.top - remaining.top).coerceAtLeast(0)
                val navigation = insets.getInsets(android.view.WindowInsets.Type.navigationBars())
                val gestureOverlay = insets.getInsets(android.view.WindowInsets.Type.systemGestures()).bottom > 0 &&
                    insets.getInsets(android.view.WindowInsets.Type.tappableElement()).bottom == 0
                val consumedBottom = if (gestureOverlay) (navigation.bottom - applied.getInsets(
                    android.view.WindowInsets.Type.navigationBars()).bottom).coerceAtLeast(0) else 0
                var content: View = root
                while (content.parent is View && content.parent !== decor) content = content.parent as View
                val params = content.layoutParams as? android.view.ViewGroup.MarginLayoutParams
                val restoreTop = params != null && consumedTop > 0 && params.topMargin >= consumedTop
                val restoreBottom = params != null && consumedBottom > 0 && params.bottomMargin >= consumedBottom
                if (params != null && (restoreTop || restoreBottom)) {
                    if (restoreTop) params.topMargin -= consumedTop
                    if (restoreBottom) params.bottomMargin -= consumedBottom
                    content.layoutParams = params
                    android.view.WindowInsets.Builder(applied)
                        .apply {
                            if (restoreTop) setInsets(android.view.WindowInsets.Type.statusBars(), status)
                            if (restoreBottom) setInsets(android.view.WindowInsets.Type.navigationBars(), navigation)
                        }.build()
                } else applied
            }
        }
        cube.run.core.LaunchTrace.mark("content attached")
        goFullscreen()
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            backCallback = android.window.OnBackInvokedCallback { if (::hud.isInitialized) hud.navigateBack() }.also {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
            }
        }
    }

    @Deprecated("Legacy Back dispatch")
    override fun onBackPressed() { if (::hud.isInitialized) hud.navigateBack() }

    private var handedToCrashScreen = false

    override fun onDestroy() {
        if (handedToCrashScreen) {
            // libGDX was never initialised: its onDestroy finishes Activity.onDestroy first,
            // then trips over its missing keyboard helper.
            runCatching { super.onDestroy() }
            return
        }
        openingSplash?.dispose()
        if (isFinishing && cube.run.data.RunVault.instrumented && ::game.isInitialized) game.dropLiveRun()
        if (android.os.Build.VERSION.SDK_INT >= 33) backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        // libGDX only releases its static per-app shader/mesh/texture lists when the activity is
        // already finishing at onPause. One paused first and destroyed later (backgrounded, then
        // reclaimed or recreated) would otherwise stay reachable through them with the whole game.
        graphics?.clearManagedCaches()
        try {
            super.onDestroy()
        } catch (e: NullPointerException) {
            // libGDX starts its keyboard helper from a post in onResume and closes it last in
            // onDestroy, after Activity.onDestroy. Recreated before that post ran (a language or
            // display change during launch), the helper has no view yet: nothing is left to close.
            if (e.stackTrace.none { it.className.contains("KeyboardHeightProvider") }) throw e
        }
    }

    /** Edge to edge with every system bar hidden (they come back with a swipe and hide again). */
    private fun goFullscreen() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(android.view.WindowInsets.Type.systemBars())
                it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) physicalInput.reset()
        if (hasFocus) goFullscreen()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        physicalInput.key(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        physicalInput.motion(event) || super.dispatchGenericMotionEvent(event)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && ::hud.isInitialized) hud.clearHardwareFocus()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> Stage.userInteraction(down = true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Stage.pointerDown = false
        }
        // Discrete flicks need the first threshold crossing, not resampled drag
        // positions. Keep Android's normal batching for smooth positional control.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !Settings.smoothControl &&
            Stage.mode == Stage.NONE && !Stage.paused)
            gameSurface?.requestUnbufferedDispatch(event)
        return super.dispatchTouchEvent(event)
    }

    /** Leaving the app mid-run (home, a call) pauses it: the run resumes from the pause card. */
    override fun onPause() {
        foreground = false
        if (returningToMenu) pauseAfterReset = true
        physicalInput.reset()
        Stage.userInteraction()
        openingClock?.pause()
        if (::hud.isInitialized) hud.autoPause()
        if (::game.isInitialized) game.closing = isFinishing
        super.onPause() // the GL thread has checkpointed a live run by now (CubeRun.pause)
        Progress.flush()
        cube.run.data.Stats.flush()
        cube.run.data.RunVault.flush()
    }

    override fun onResume() {
        foreground = true
        openingClock?.resume()
        super.onResume()
        goFullscreen()
    }

    companion object {
        private const val SCORE_ID = "cuberun"
    }
}

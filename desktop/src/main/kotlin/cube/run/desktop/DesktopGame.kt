package cube.run.desktop

import com.badlogic.gdx.ApplicationListener
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.math.Matrix4
import cube.run.core.BuildFlags
import cube.run.core.PhysicalAction
import cube.run.desktop.ui.DFonts
import cube.run.desktop.ui.DTheme
import cube.run.desktop.ui.DUi
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.data.Worlds
import cube.run.game.CubeRun
import java.io.File
import kotlin.math.min

/** The desktop UI states, the sibling of the Android activity stack. */
enum class GameState { MENU, RUN, PAUSED, OVER, SETTINGS, SHOP, WARDROBE, ACHIEVEMENTS }

/**
 * The desktop host: owns the platform services (file persistence, libGDX
 * audio for the synthesized samples), wraps [CubeRun] as the application
 * listener, and layers the ported UI on top of the GL scene — the home
 * screen, the run HUD, the pause card, the results flow and the settings
 * page, each a screen that draws into the shared 2D renderers and
 * registers its widgets with the immediate-mode kit.
 */
class DesktopGame : ApplicationListener {

    private val session = DesktopSession()
    internal val game = CubeRun(session, firstWorld = Worlds.all.random().id)

    private lateinit var batch: SpriteBatch
    private lateinit var shapes: ShapeRenderer
    internal lateinit var ui: DUi
    private val ortho = Matrix4()

    private lateinit var mainMenu: MainMenuScreen
    private lateinit var runHud: RunHud
    private lateinit var pauseScreen: PauseScreen
    private lateinit var gameOver: GameOverScreen
    private lateinit var settings: SettingsScreen
    private lateinit var shop: ShopScreen
    private lateinit var wardrobe: WardrobeScreen
    private lateinit var achievements: AchievementsScreen
    private lateinit var keys: DesktopKeys

    var state = GameState.MENU
        private set

    /**
     * Debug-only scripted walkthrough (`-DcubeRun.debug=true
     * -DcubeRun.devScript=true`): start, pause, resume, crash, results —
     * exercises every screen without input, then exits. The sibling of the
     * Android test bots; inert in normal builds.
     */
    private val devScript = BuildFlags.debug && java.lang.Boolean.getBoolean("cubeRun.devScript")
    /** Debug: inject collected mystery boxes into the scripted run, then walk the gift flow. */
    private val testBoxes = if (BuildFlags.debug) System.getProperty("cubeRun.testBoxes")?.toIntOrNull() ?: 0 else 0
    private var scriptT = 0f

    override fun create() {
        // The samples are synthesized WAVs; the sink plays them through libGDX
        // audio and keeps every OpenAL call on the GL thread.
        SoundFx.init(DesktopSoundSink(), File(System.getProperty("java.io.tmpdir"), "cube-run"))
        game.create()
        batch = SpriteBatch()
        shapes = ShapeRenderer()
        ui = DUi(batch, shapes)
        mainMenu = MainMenuScreen(ui, ::startRun, ::openSettings, ::openShop, ::openWardrobe, ::openAchievements)
        runHud = RunHud(ui, session, ::openPause)
        pauseScreen = PauseScreen(ui, ::resumeRun, ::restartRun, ::toMenu)
        gameOver = GameOverScreen(ui, session, ::restartRun, ::toMenu)
        settings = SettingsScreen(ui, ::toMenu)
        shop = ShopScreen(ui, ::leaveShop, ::openAchievements)
        wardrobe = WardrobeScreen(ui, ::leaveWardrobe)
        achievements = AchievementsScreen(ui, ::leaveAchievements)
        // debug: jump straight to a screen (screenshot verification)
        when (System.getProperty("cubeRun.testScreen")) {
            "settings" -> state = GameState.SETTINGS
            "achievements" -> state = GameState.ACHIEVEMENTS
        }
        keys = DesktopKeys(this)
        resize(Gdx.graphics.width, Gdx.graphics.height)
        // Gdx3DGame installed its TouchInput (mouse included); the UI router
        // goes in front so widgets eat their clicks, then the keyboard.
        val touch = Gdx.input.inputProcessor
        Gdx.input.inputProcessor = InputMultiplexer(UiInput(this), keys, touch)
    }

    override fun resize(width: Int, height: Int) {
        game.resize(width, height)
        DTheme.scale = min(width / 450f, height / 800f).coerceAtLeast(0.35f)
        DFonts.dispose() // regenerate at the new scale
        ortho.setToOrtho2D(0f, 0f, width.toFloat(), height.toFloat())
    }

    override fun render() {
        game.render()
        if (state == GameState.RUN && session.isOver) enterGameOver()
        if (devScript) stepScript(min(Gdx.graphics.deltaTime, 0.05f))

        // the 2D overlay pass: UI blends on its own state
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        batch.projectionMatrix = ortho
        shapes.projectionMatrix = ortho
        val dt = min(Gdx.graphics.deltaTime, 0.05f)
        when (state) {
            GameState.MENU -> mainMenu.render(dt)
            GameState.RUN -> runHud.render(dt)
            GameState.PAUSED -> pauseScreen.render(dt)
            GameState.OVER -> gameOver.render(dt)
            GameState.SETTINGS -> settings.render(dt)
            GameState.SHOP -> shop.render(dt)
            GameState.WARDROBE -> wardrobe.render(dt)
            GameState.ACHIEVEMENTS -> achievements.render(dt)
        }
    }

    // ------------------------------------------------------- transitions

    /** TAP TO START: like the Android home tap, through the guarded CONFIRM. */
    private fun startRun() {
        if (state != GameState.MENU) return
        state = GameState.RUN
        Stage.userInteraction()
        game.onPhysicalAction(PhysicalAction.CONFIRM)
    }

    fun openPause() {
        if (state != GameState.RUN) return
        state = GameState.PAUSED
        Stage.paused = true
    }

    private fun resumeRun() {
        if (state != GameState.PAUSED) return
        state = GameState.RUN
        Stage.paused = false
    }

    /** Like the pause card's restart: reset the session, relaunch on the GL thread. */
    fun restartRun() {
        if (state != GameState.RUN && state != GameState.PAUSED && state != GameState.OVER) return
        session.resetRun()
        game.restartRun()
        Stage.paused = false
        state = GameState.RUN
    }

    fun toMenu() {
        if (state != GameState.PAUSED && state != GameState.OVER && state != GameState.SETTINGS) return
        session.resetRun()
        game.resetToMenu() // Stage.reset(): home screen, mode NONE, unpaused
        state = GameState.MENU
    }

    private fun openSettings() {
        if (state != GameState.MENU) return
        state = GameState.SETTINGS
    }

    /** The shop takes the engine's showroom stage ([Stage.SHOP]). */
    private fun openShop() {
        if (state != GameState.MENU) return
        state = GameState.SHOP
        shop.enter()
    }

    private fun leaveShop() {
        if (state != GameState.SHOP) return
        shop.leave()
        state = GameState.MENU
    }

    /** The wardrobe takes the dark stage and poses the item ([Stage.SKINS]). */
    private fun openWardrobe() {
        if (state != GameState.MENU) return
        state = GameState.WARDROBE
        wardrobe.enter()
    }

    private fun leaveWardrobe() {
        if (state != GameState.WARDROBE) return
        wardrobe.leave()
        state = GameState.MENU
    }

    private fun openAchievements() {
        if (state != GameState.MENU && state != GameState.SHOP) return
        if (state == GameState.SHOP) shop.leave()
        state = GameState.ACHIEVEMENTS
        achievements.enter()
    }

    private fun leaveAchievements() {
        if (state != GameState.ACHIEVEMENTS) return
        state = GameState.MENU
    }

    private fun enterGameOver() {
        state = GameState.OVER
        Stage.mode = Stage.RESULT // the engine poses the cube on the sunburst
        Stage.focusFraction = DTheme.dp(196f) / Gdx.graphics.height // the column starts below this band
        Stage.resultHue = gameOver.rayHue()
        Stage.resultRecord = session.newBest
        gameOver.enter()
    }

    /** Keyboard routing for the non-run states; RUN keys live in [DesktopKeys]. */
    fun uiKeyDown(keycode: Int): Boolean = when (state) {
        GameState.MENU -> mainMenu.keyDown(keycode)
        GameState.PAUSED -> pauseScreen.keyDown(keycode)
        GameState.OVER -> gameOver.keyDown(keycode)
        GameState.SETTINGS -> settings.keyDown(keycode)
        GameState.SHOP -> shop.keyDown(keycode)
        GameState.WARDROBE -> wardrobe.keyDown(keycode)
        GameState.ACHIEVEMENTS -> achievements.keyDown(keycode)
        GameState.RUN -> false
    }

    /** The mouse wheel: browsing and scrolling, per screen. */
    fun uiScrolled(amount: Float): Boolean = when (state) {
        GameState.SHOP -> shop.scrolled(amount)
        GameState.WARDROBE -> wardrobe.scrolled(amount)
        GameState.ACHIEVEMENTS -> achievements.scrolled(amount)
        else -> false
    }

    private var scriptStep = 0

    /** Each step fires once; a `when` over bare time thresholds would re-fire every frame. */
    private fun stepScript(dt: Float) {
        scriptT += dt
        fun at(step: Int, t: Float, cond: Boolean = true) = scriptStep == step && scriptT >= t && cond
        when {
            at(0, 1f, state == GameState.MENU) -> { scriptStep = 1; startRun(); if (testBoxes > 0) session.setBoxes(testBoxes) }
            at(1, 3.2f, state == GameState.RUN && session.runStarted) -> { scriptStep = 2; openPause() }
            at(2, 5.2f) -> { scriptStep = 3; resumeRun() }
            at(3, 7f, state == GameState.RUN && session.runStarted) -> { scriptStep = 4; Stage.endRun = true }
            at(4, 12.5f, state == GameState.OVER) -> {
                if (testBoxes > 0) { scriptStep = 20; gameOver.debugOpenGifts() } else { scriptStep = 5; toMenu() }
            }
            // the gift flow: tap per box, then the final tap leaves to the menu
            at(20, 14.5f, state == GameState.OVER) -> { scriptStep = 21; gameOver.debugTap() }
            at(21, 17.5f, state == GameState.OVER) -> { scriptStep = 22; gameOver.debugTap() }
            at(22, 20.5f, state == GameState.OVER) -> { scriptStep = 23; gameOver.debugTap() }
            at(23, 22.5f, state == GameState.MENU) -> Gdx.app.exit()
            at(5, 13.2f, state == GameState.MENU) -> { scriptStep = 6; openShop() }
            at(6, 15.4f, state == GameState.SHOP) -> { scriptStep = 7; leaveShop() }
            at(7, 16f, state == GameState.MENU) -> { scriptStep = 8; openWardrobe() }
            at(8, 17f, state == GameState.WARDROBE) -> { scriptStep = 9; wardrobe.step(1) }
            at(9, 18f, state == GameState.WARDROBE) -> { scriptStep = 10; leaveWardrobe() }
            at(10, 18.6f, state == GameState.MENU) -> { scriptStep = 11; openAchievements() } // debug walks the page even when locked
            at(11, 20.5f, state == GameState.ACHIEVEMENTS) -> { scriptStep = 12; leaveAchievements() }
            scriptT >= 21f && scriptStep >= 10 -> Gdx.app.exit() // achievements skipped when locked
            scriptT >= 32f -> Gdx.app.exit() // safety net: never wedge a scripted run
        }
    }

    /** Minimizing mid-run pauses like backgrounding on Android does. */
    override fun pause() {
        game.pause()
        if (state == GameState.RUN && !session.isOver) openPause()
        // shop/wardrobe keep their stage: the window losing focus pauses nothing
    }

    override fun resume() = game.resume()

    override fun dispose() {
        game.dispose()
        batch.dispose()
        shapes.dispose()
        DFonts.dispose()
    }
}

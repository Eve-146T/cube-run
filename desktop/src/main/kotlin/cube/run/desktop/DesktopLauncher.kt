package cube.run.desktop

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import cube.run.core.BuildFlags
import cube.run.core.LaunchTrace
import cube.run.data.Progress
import cube.run.data.Scores
import cube.run.data.Settings
import java.io.File

/**
 * Cube Run on the desktop: the platform-neutral `:core` game on the LWJGL3
 * backend, with keyboard + mouse steering and the ported candy UI on
 * top of the GL scene: home menu, run HUD, pause card, results, settings.
 *
 * Persistence lives in `~/.config/cube-run` (scores, wallet,
 * settings) so runs and the coin bank survive restarts.
 */
fun main() {
    BuildFlags.debug = java.lang.Boolean.getBoolean("cubeRun.debug") // -DcubeRun.debug=true
    val stores = FileStores(File(System.getProperty("user.home"), ".config/cube-run"))
    Scores.init(stores)
    Settings.init(stores)
    Progress.init(stores)
    DesktopSettings.init(stores)
    LaunchTrace.mark("desktop start")
    val config = Lwjgl3ApplicationConfiguration().apply {
        setTitle("Cube Run")
        // The run is portrait. The default window fills a good share of the
        // screen at the game's 450:800 aspect, so the UI (which scales with
        // the window) is readable on any display — 450×800 is the floor.
        val screen = Lwjgl3ApplicationConfiguration.getDisplayMode()
        // a debug override pins the window size (screenshot verification on displays smaller than the user's)
        val h = (System.getProperty("cubeRun.windowHeight")?.toIntOrNull() ?: (screen.height * 0.82f).toInt()).coerceAtLeast(800)
        setWindowedMode((h * 450f / 800f).toInt().coerceAtLeast(450), h)
        setResizable(true)
        setWindowSizeLimits(320, 480, -1, -1)
        // The Android host uses GLES 3 (falling back to 2); match it with desktop GL 3.
        setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2)
        setForegroundFPS(60)
        setIdleFPS(15)
    }
    Lwjgl3Application(DesktopGame(), config)
}

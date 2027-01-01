package cube.run.game

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.GameActivity
import cube.run.bot.LiveBotDriver.Companion.gl
import cube.run.core.Gdx3DGame
import cube.run.core.Stage
import cube.run.data.Bonus
import cube.run.data.Progress
import cube.run.data.RunVault
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.game.track.Track
import cube.run.data.Wardrobe
import cube.run.ui.Hud
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * RESUME LATER puts the run back exactly: every value the game holds (the road ahead,
 * each obstacle mid-swing, the cube mid-jump, the timers, the camera) is the same after
 * the app was closed and opened again, and the frozen scene looks the same, pixel for pixel.
 * Each case freezes a run under the pause card, keeps it for later (which closes the
 * activity), reads the vault back from disk as a new process would, opens the app and compares.
 *
 * Screenshots of every case go to the app's external files (`resume-shots/`): the pause
 * card right before RESUME LATER, TAP TO RESUME after reopening, and the bare scenes compared.
 */
class FrozenRunTest {
    /** What still eases while a run is frozen (the camera's swoop at the start) settles in this long. */
    private val SETTLE_MS = 2000L

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun field(owner: Any, name: String) = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }
    private fun <T> value(owner: Any, name: String): T {
        @Suppress("UNCHECKED_CAST") return field(owner, name).get(owner) as T
    }

    private val saves = listOf("progress", "scores")
    private var saved: List<Map<String, *>> = emptyList()

    @Before fun clean() {
        saved = saves.map { context.getSharedPreferences(it, 0).all }
        reset()
        RunVault.clear(); assertTrue(RunVault.flush())
        // The plain cube: Toxic's fortune would end a run on any green coin, which no test observer stops.
        Progress.equip(Wardrobe.CUBE, 0)
    }

    private fun reset() {
        Settings.setDevMode(false); Settings.testPillWorld = false; Settings.testSection = -1; Settings.testLoopWorld = -1
        Settings.testBonus = -1; Settings.testBonusNow = -1
        Progress.zenRun = false
    }

    @After fun cleanup() {
        reset(); Stage.paused = false
        RunVault.clear(); RunVault.flush()
        for ((name, values) in saves.zip(saved)) {
            val edit = context.getSharedPreferences(name, 0).edit().clear()
            values.forEach { (key, v) -> when (v) {
                is Int -> edit.putInt(key, v); is Long -> edit.putLong(key, v); is Float -> edit.putFloat(key, v)
                is Boolean -> edit.putBoolean(key, v); is String -> edit.putString(key, v)
            } }
            edit.commit()
        }
        Scores.init(context); Progress.init(context)
    }

    private fun waitFor(what: String, seconds: Int = 15, check: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + seconds * 1000L
        while (!check()) {
            assertTrue("Timed out waiting for $what", SystemClock.uptimeMillis() < until)
            SystemClock.sleep(30)
        }
    }

    private fun started() = gl { field(it, "started").getBoolean(it) }

    /** A screenshot of the whole display, saved under resume-shots/[name].png. */
    private fun shot(name: String): Bitmap {
        SystemClock.sleep(300) // a few frames of the same frozen scene
        val bitmap = instrumentation.uiAutomation.takeScreenshot()!!
        val dir = File(context.getExternalFilesDir(null), "resume-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun hud(activity: GameActivity): Hud = value(activity, "hud")

    /** Finish the live activity first: closing a scenario waits for an idle main thread, which a live run never has. */
    private fun close() {
        val activity = host()
        main { activity.finish() }
        waitFor("the app to close") { activity.isDestroyed }
    }

    /** The live activity: libGDX's application is the activity itself. */
    private fun host(): GameActivity = gl { com.badlogic.gdx.Gdx.app as GameActivity }

    /** On the main thread, without waiting for it to idle (a live HUD never does, which `onActivity` waits for). */
    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)

    /** The bare scene: the HUD hidden for the moment of the screenshot. */
    private fun scene(name: String): Bitmap {
        main { hud(host()).visibility = View.INVISIBLE }
        SystemClock.sleep(500)
        val bitmap = shot(name)
        main { hud(host()).visibility = View.VISIBLE }
        return bitmap
    }

    /** Share of pixels that differ visibly (any channel by more than 24 of 255). */
    private fun difference(a: Bitmap, b: Bitmap): Float {
        assertEquals(a.width, b.width); assertEquals(a.height, b.height)
        val pa = IntArray(a.width * a.height); val pb = IntArray(pa.size)
        a.getPixels(pa, 0, a.width, 0, 0, a.width, a.height); b.getPixels(pb, 0, b.width, 0, 0, b.width, b.height)
        var off = 0
        for (i in pa.indices) {
            val x = pa[i]; val y = pb[i]
            if (abs((x shr 16 and 255) - (y shr 16 and 255)) > 24 || abs((x shr 8 and 255) - (y shr 8 and 255)) > 24 ||
                abs((x and 255) - (y and 255)) > 24) off++
        }
        return off.toFloat() / pa.size
    }

    /** What legitimately differs between a run and the same run continued: how often it was continued, and its last checkpoint. */
    private fun comparable(line: String) = line.substringBefore('=').let { !it.endsWith(".resumes") && !it.endsWith(".lastCheckpointT") }

    /**
     * Launch a run, [prepare] it (GL thread, right after the start), let it play [playMs]
     * until [ready], then [before] (GL thread) sets up the moment, which is frozen under the
     * pause card [beforeMs] later. Keep it for later, reopen, and compare every value and the scene.
     */
    private fun roundTrip(case: String, dev: Boolean = false, prepare: (CubeRun) -> Unit = {}, playMs: Long = 3000,
                          ready: (CubeRun) -> Boolean = { true }, before: (CubeRun) -> Unit = {}, beforeMs: Long = 0) {
        Settings.setDevMode(dev)
        lateinit var trace: List<String>
        lateinit var bareBefore: Bitmap
        var score = 0
        // From the menu (its main thread idles, which launching needs), so no crash ends the test before it is watched.
        // Unbreakable here, so a hit is only noted. A run frozen while touching an obstacle would die at once
        // in the reopened app (a paused frame still checks contacts), as it would have died here.
        val hits = java.util.concurrent.atomic.AtomicInteger()
        var lastHit = 0L
        ActivityScenario.launch<GameActivity>(Intent(context, GameActivity::class.java).putExtra(Hud.EXTRA_AUTOSTART, false)).use { scenario ->
            gl { game ->
                field(game, "testCrashObserver").set(game, { hits.incrementAndGet(); lastHit = SystemClock.uptimeMillis() })
                CubeRun::class.java.getDeclaredMethod("start").apply { isAccessible = true }.invoke(game)
            }
            waitFor("the run") { started() }
            gl { game -> prepare(game) }
            // Test worlds keep their runs in memory only: from here on this one is saved like a real run.
            reset()
            SystemClock.sleep(playMs)
            waitFor("$case to come up", 60) { gl { ready(it) } }
            // Frozen touching an obstacle, the run would die at once in the reopened app (a paused frame still
            // checks contacts), as it would have died here: such a moment is played on and taken again.
            for (attempt in 1..6) {
                waitFor("a moment clear of obstacles", 60) { SystemClock.uptimeMillis() - lastHit > 700 }
                // A kept run comes back without the start's warp, so the moment is taken once it has faded.
                gl { game -> (field(game, "startWarp").get(game) as StartWarp).reset() }
                SystemClock.sleep(300)
                gl { before(it) }
                SystemClock.sleep(beforeMs)
                main { hud(host()).pause(animate = false) }
                var why = ""
                main { val h = hud(host()); why = listOf("runStarted", "runOver", "pauseSheet", "resumePrompt", "restartBlocker").joinToString { "$it=${value<Any?>(h, it)}" } }
                why += gl { game -> " dead=${value<Boolean>(game, "dead")} over=${game.session.isOver}" }
                waitFor("the freeze ($why)") { Stage.paused }
                SystemClock.sleep(SETTLE_MS)
                val touching = hits.get(); SystemClock.sleep(200)
                if (touching == hits.get()) break
                assertTrue("$case: never frozen clear of obstacles", attempt < 6)
                main { value<cube.run.ui.Sheet>(hud(host()), "pauseSheet").dismiss() }
                waitFor("the run to go on") { !Stage.paused }
            }
            shot("$case-1-paused")
            bareBefore = scene("$case-2-scene-before")
            trace = gl { game -> ArrayList<String>().also { game.freeze(trace = it); score = game.session.score } }
            val activity = host()
            main { activity.resumeLater() }
            // (Not scenario.state: it waits for an idle main thread, which a live HUD never has.)
            waitFor("RESUME LATER to close the app") { activity.isDestroyed }
        }
        // A new process reads the run back from disk.
        assertTrue(RunVault.flush())
        RunVault.init(context)
        assertNotNull("The run waits on disk, image and all", RunVault.pending?.image)
        ActivityScenario.launch<GameActivity>(Intent(context, GameActivity::class.java)).use { scenario ->
            waitFor("the frozen run") { started() && Stage.paused }
            waitFor("TAP TO RESUME") { var shown = false; main { shown = value<View?>(hud(host()), "resumePrompt") != null }; shown }
            SystemClock.sleep(SETTLE_MS)
            assertNull("The image was used, not the named keys alone", FrozenRun.lastRefusal)
            val after = gl { game -> ArrayList<String>().also { game.freeze(trace = it) } }
            // By path, so one value missing on a side shows as itself, not as every line after it.
            val was = trace.filter { comparable(it) }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val now = after.filter { comparable(it) }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val mismatches = (was.keys + now.keys).filter { was[it] != now[it] }.map { "$it: ${was[it]}  ≠  ${now[it]}" }
            Log.i("FROZEN_RUN", "$case: ${trace.size} values, ${mismatches.size} differ")
            // Particles first would hide the cause: the rest of the run first.
            mismatches.sortedBy { ".shards." in it }.take(80).forEach { Log.i("FROZEN_RUN", "  $it") }
            assertTrue("$case: every value comes back (${mismatches.size} differ): ${mismatches.take(6)}", mismatches.isEmpty())

            shot("$case-3-tap-to-resume")
            val bareAfter = scene("$case-4-scene-after")
            val off = difference(bareBefore, bareAfter)
            Log.i("FROZEN_RUN", "$case: ${"%.4f".format(off * 100)}% of pixels differ")
            assertTrue("$case: the scene looks the same (${off * 100}% of pixels differ)", off < 0.005f)

            // One tap and it goes on from there (unbreakable, as before the freeze: an obstacle just ahead is no failure).
            gl { game -> field(game, "testCrashObserver").set(game, {}) }
            var tapped = false
            main { tapped = hud(host()).confirmResumePrompt() }
            assertTrue(tapped)
            assertFalse(Stage.paused)
            val runT = gl { value<Float>(it, "runT") }
            SystemClock.sleep(600)
            gl { game ->
                assertTrue("$case: the run goes on", value<Float>(game, "runT") > runT)
                assertTrue(game.session.score >= score)
                Stage.paused = true
            }
            close()
        }
    }

    @Test fun defaultWorldMidJump() = roundTrip("default-jump", before = { it.onSwipe(Gdx3DGame.UP) }, beforeMs = 180)

    @Test fun magnetAndDoubleScore() = roundTrip("magnet-x2", dev = true, before = { game ->
        val powers = value<PowerUps>(game, "powerUps")
        powers.magnet.start(10f); powers.mult.start(10f)
    }, beforeMs = 1500)

    @Test fun obstaclesMidSwing() = roundTrip("machine-room", prepare = { Settings.testSection = 29 }, playMs = 6000)

    @Test fun midPortal() = roundTrip("portal", dev = true, prepare = { game ->
        val track = value<Track>(game, "track")
        track.portalPool = arrayListOf(Bonus.WIDE)
        field(track, "rowsSincePortal").setInt(track, 999); field(track, "rowsSpawned").setInt(track, 999)
    }, playMs = 0, ready = { field(it, "bonus").getInt(it) == Bonus.WIDE }, beforeMs = 300)

    /**
     * The image is taken while the run stands still (the pause card, leaving the app, RESUME LATER):
     * leaving must not wait on it. Logs what goes in, for a look at the image's size and parts.
     */
    @Test fun captureIsQuickEnoughToLeaveOn() {
        ActivityScenario.launch<GameActivity>(Intent(context, GameActivity::class.java).putExtra(Hud.EXTRA_AUTOSTART, true)).use {
            waitFor("the run") { started() }
            gl { game -> field(game, "testCrashObserver").set(game, {}) }
            SystemClock.sleep(3000)
            val report = StringBuilder()
            val ms = gl { game ->
                Stage.paused = true
                game.freeze(report)
                repeat(5) { game.freeze() }
                val t0 = System.nanoTime()
                repeat(20) { game.freeze() }
                (System.nanoTime() - t0) / 20e6
            }
            report.lines().forEach { Log.i("FROZEN_RUN", it) }
            Log.i("FROZEN_RUN", "capture: ${"%.2f".format(ms)} ms")
            close()
            assertTrue("A capture took $ms ms", ms < 60.0)
        }
    }

    @Test fun wideOpen() = bonusWorld(Bonus.WIDE)
    @Test fun rollercoaster() = bonusWorld(Bonus.HILLS)
    @Test fun zeroG() = bonusWorld(Bonus.FLOAT)
    @Test fun kaleidoscope() = bonusWorld(Bonus.KALEIDO)
    @Test fun outerSpace() = bonusWorld(Bonus.SPACE)

    private fun bonusWorld(id: Int) {
        Settings.testBonusNow = id
        roundTrip("bonus-$id", dev = true, playMs = 4000, before = { it.onSwipe(Gdx3DGame.UP) }, beforeMs = 150)
    }
}

package cube.run.game

import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.GameActivity
import cube.run.bot.LiveBotDriver.Companion.gl
import cube.run.core.GameHostSession
import cube.run.core.Stage
import cube.run.data.Bonus
import cube.run.data.Progress
import cube.run.data.RunVault
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.game.space.SpaceWorld
import cube.run.ui.Hud
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Resume later and crash recovery: a checkpoint carries every piece of a run, a
 * damaged one is dropped, resuming pays nothing twice and is spent by dying.
 */
class ResumeLaterTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val file get() = File(context.filesDir, "suspended-run.bin")
    private fun field(owner: Any, name: String) = owner.javaClass.getDeclaredField(name).apply { isAccessible = true }
    private fun <T> value(owner: Any, name: String): T {
        @Suppress("UNCHECKED_CAST") return field(owner, name).get(owner) as T
    }
    private fun call(game: CubeRun, name: String, vararg args: Any?) =
        game.javaClass.declaredMethods.single { it.name == name && it.parameterCount == args.size }
            .apply { isAccessible = true }.invoke(game, *args)

    private val saves = listOf("progress", "scores")
    private var saved: List<Map<String, *>> = emptyList()

    @Before fun clean() {
        saved = saves.map { context.getSharedPreferences(it, 0).all }
        Settings.setDevMode(false); Settings.testPillWorld = false; Settings.testSection = -1; Settings.testLoopWorld = -1
        Progress.zenRun = false
        RunVault.clear(); assertTrue(RunVault.flush())
    }

    @After fun cleanup() {
        if (InstrumentationRegistry.getArguments().getString("drill") != null) return // the drill leaves its run for adb to inspect
        Settings.setDevMode(false); Progress.zenRun = false; Stage.paused = false
        RunVault.clear(); RunVault.flush()
        // Records and banks made here must not unlock portals or pay for other tests.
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

    /**
     * [autoStart]: a run as RESTART starts one, begun from the menu once the launch is done (launching waits
     * for an idle main thread, which a live run never has: the run would play unwatched until then).
     */
    private fun launch(autoStart: Boolean) = ActivityScenario.launch<GameActivity>(
        Intent(context, GameActivity::class.java).putExtra(Hud.EXTRA_AUTOSTART, false)).also {
        if (autoStart) gl { game -> field(game, "testCrashObserver").set(game, {}); call(game, "start") }
    }

    /** Opening the app from the launcher: a run kept for later takes it over. */
    private fun reopen() = ActivityScenario.launch<GameActivity>(Intent(context, GameActivity::class.java))

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 10_000
        while (!check()) {
            assertTrue("Timed out waiting for $what", SystemClock.uptimeMillis() < until)
            SystemClock.sleep(30)
        }
    }

    private fun started() = gl { field(it, "started").getBoolean(it) }

    /** Waits for the auto-started run and makes it unbreakable, so it is still live when checked. */
    private fun liveRun() {
        waitFor("the run") { started() }
        gl { game ->
            field(game, "testCrashObserver").set(game, {})
            if (field(game, "dead").getBoolean(game)) { // crashed before it was made unbreakable: start again
                (game.session as GameHostSession).resetToMenu(); call(game, "resetToMenu")
                Stage.paused = false; Stage.mode = Stage.NONE; game.onTap(.5f, .5f)
            }
            Stage.paused = true
        }
    }

    /** Clock-driven session fields the paused frames in between still advance. */
    private fun steady(state: JSONObject) = JSONObject(state.toString()).apply {
        for (key in listOf("version", "runAlive", "lastDistance", "observedDistance", "tier")) remove(key)
    }

    /** A quiet, populated run: score, haul, boxes, shards and every timer running. */
    private fun populate(game: CubeRun) {
        Stage.paused = true
        game.session.setScore(1234)
        field(game, "coinsRunF").setDouble(game, 250.75); field(game, "coinsRun").setInt(game, 250)
        game.session.setCoins(250)
        field(game, "boxesRun").setInt(game, 2); game.session.setBoxes(2)
        game.session.addShard(1)
        field(game, "dist").setFloat(game, 812.5f); field(game, "rowsPassed").setInt(game, 333)
        field(game, "runT").setFloat(game, 42f); field(game, "sideBounces").setInt(game, 7); field(game, "coinStreak").setInt(game, 9)
        value<Difficulty>(game, "difficulty").resumeAt(.5f)
        val powers = value<PowerUps>(game, "powerUps")
        powers.magnet.start(10f); powers.magnet.hold(6.5f)
        powers.mult.start(12f); powers.mult.hold(3f)
        val bubble = value<Bubble>(game, "bubble")
        bubble.duration = 9f; bubble.activate(0f, 0f, quiet = true); bubble.timer.hold(4.25f)
        value<RedPill>(game, "redPill").collect(12f); value<RedPill>(game, "redPill").timer.hold(5f)
    }

    @Test fun suspendedRunContinuesWithEveryPieceAndPaysNothingTwice() {
        lateinit var before: JSONObject
        var bank = 0; var boxes = 0; var shards = 0; var runs = 0
        launch(autoStart = true).use { scenario ->
            liveRun()
            gl { game ->
                populate(game)
                before = game.checkpoint()!!
                bank = Progress.coins; boxes = Progress.unopenedBoxes; shards = Progress.shards(1); runs = Progress.runs
            }
            lateinit var activity: GameActivity
            scenario.onActivity { activity = it; it.resumeLater() }
            // (Not scenario.state: it waits for an idle main thread, which a live HUD never has.)
            waitFor("RESUME LATER to close the app") { activity.isDestroyed }
        }
        assertEquals("Resume later neither counts nor ends the run", runs, Progress.runs)
        assertTrue("Its score is recorded right away", Scores.best("cuberun") >= 1234)

        // A new process reads the checkpoint back from disk.
        assertTrue(RunVault.flush()); RunVault.init(context)
        val pending = RunVault.pending!!
        assertEquals(1234, pending.score)
        assertEquals(steady(before).toString(), steady(pending.json).toString())

        // Opening the app goes straight into the run, frozen until one tap.
        reopen().use { scenario ->
            waitFor("the frozen run") { started() && Stage.paused }
            gl { game ->
                assertEquals("The run's biome", pending.world, value<cube.run.game.world.WorldRunner>(game, "worlds").world.id)
                val after = game.checkpoint()!!
                for (key in listOf("score", "coins", "boxes", "runBoxes", "rowsPassed", "world", "worldsVisited", "bonus", "sideBounces",
                    "coinStreak", "skin", "bubbleSkin", "trail", "runSmashed", "bonusMask"))
                    assertEquals(key, before.get(key).toString(), after.get(key).toString())
                for (key in listOf("coinsF", "dist", "runT", "diff"))
                    assertEquals(key, before.getDouble(key), after.getDouble(key), 1e-3)
                assertEquals(before.getJSONArray("shards").toString(), after.getJSONArray("shards").toString())
                for (timer in listOf("magnet", "mult", "bubble", "pill"))
                    assertEquals(timer, before.getJSONObject(timer).getDouble("left"), after.getJSONObject(timer).getDouble("left"), 1e-3)
                assertEquals("The checkpoint is spent: the live run replaced it", 1, RunVault.pending!!.int("resumes"))
                assertEquals("Nothing is paid again", bank, Progress.coins)
                assertEquals(boxes, Progress.unopenedBoxes)
                assertEquals(shards, Progress.shards(1))
                assertEquals(1234, game.session.score)
            }
            var tapped = false
            scenario.onActivity { tapped = (field(it, "hud").get(it) as Hud).confirmResumePrompt() }
            assertTrue("TAP TO RESUME is up, and one tap goes on", tapped)
            assertFalse(Stage.paused)
            gl { game ->
                Stage.paused = true
                // The next coin banks only itself; the HUD and session pick up at the banked total.
                field(game, "coinsRun").setInt(game, 251); field(game, "coinsRunF").setDouble(game, 251.75)
                game.session.setCoins(251)
                assertEquals(bank + 1, Progress.coins)

                // Losing the run spends it for good.
                call(game, "die")
                assertNull(RunVault.pending)
            }
        }
        assertTrue(RunVault.flush()); RunVault.init(context)
        assertNull("Dying after a resume leaves nothing to resume", RunVault.pending)
        assertFalse(file.exists())
    }

    /** RESUME LATER leaves the process alive: opening the app again from the launcher finds the run in memory. */
    @Test fun reopeningRightAwayFindsTheRunFrozen() {
        var score = 0
        launch(autoStart = true).use { scenario ->
            liveRun()
            gl { game -> game.session.setScore(321); score = game.session.score }
            lateinit var activity: GameActivity
            scenario.onActivity { activity = it; it.resumeLater() }
            waitFor("RESUME LATER to close the app") { activity.isDestroyed }
        }
        assertEquals(321, RunVault.pending?.score)
        reopen().use { scenario ->
            waitFor("the frozen run") { started() && Stage.paused }
            var prompt = false
            scenario.onActivity { prompt = value<android.view.View?>(field(it, "hud").get(it) as Hud, "resumePrompt") != null }
            assertTrue("TAP TO RESUME is up", prompt)
            gl { game -> assertEquals(score, game.session.score) }
        }
    }

    /**
     * A run begun by RESTART (an activity launched to start a run) and kept, whose activity Android
     * later recreates with that same intent (its process died in the background): the kept run comes
     * back frozen. Starting another run would have thrown the kept one away.
     */
    @Test fun anActivityRecreatedFromRestartsIntentThawsTheKeptRun() {
        ActivityScenario.launch<GameActivity>(Intent(context, GameActivity::class.java).putExtra(Hud.EXTRA_AUTOSTART, true)).use { scenario ->
            liveRun()
            // As the pause card or the 3 s checkpoint would keep it; the test run stands still for that.
            gl { game -> game.session.setScore(456); RunVault.save(game.checkpoint()!!) }
            assertTrue(RunVault.flush()); assertEquals(456, RunVault.pending?.score)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).single().recreate()
            }
            waitFor("the recreated host") {
                var fresh = false
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    fresh = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).isNotEmpty()
                }
                fresh && runCatching { started() && Stage.paused }.getOrDefault(false)
            }
            var prompt = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val activity = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).single()
                prompt = value<android.view.View?>(field(activity, "hud").get(activity) as Hud, "resumePrompt") != null
            }
            assertTrue("TAP TO RESUME is up", prompt)
            gl { game -> assertEquals("the kept run, not a new one", 456, game.session.score) }
            assertEquals(456, RunVault.pending?.score)
        }
    }

    /** No usable image (an update changed the game's classes, or it is damaged): the run goes on from its named keys. */
    @Test fun withoutItsImageARunGoesOnFromItsNamedKeysInOuterSpace() {
        lateinit var state: JSONObject
        launch(autoStart = true).use {
            liveRun()
            gl { game ->
                game.session.setScore(600)
                state = game.checkpoint()!!.put("bonus", Bonus.SPACE).put("spaceSeed", 4242)
                    .put("track", JSONObject().put("bonusRowsLeft", 17).put("rowsSpawned", 400))
            }
        }
        RunVault.save(state, image = ByteArray(300) { it.toByte() }); assertTrue(RunVault.flush()); RunVault.init(context)
        reopen().use {
            waitFor("the frozen run") { started() && Stage.paused }
            assertNotNull("The damaged image was refused", FrozenRun.lastRefusal)
            gl { game ->
                assertEquals(Bonus.SPACE, field(game, "bonus").getInt(game))
                assertEquals(4242, value<SpaceWorld>(game, "space").trip!!.seed)
                assertEquals(Bonus.SPACE, value<cube.run.game.track.Track>(game, "track").bonus)
                assertEquals(600, game.session.score)
            }
        }
    }

    /** The vault's file as RunVault writes it: a magic number, the named keys, the image. */
    private fun vaultBytes(json: String, image: ByteArray = ByteArray(0)): ByteArray {
        val bytes = java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(bytes).apply {
            writeInt(0x4352554E); val j = json.toByteArray(); writeInt(j.size); write(j); writeInt(image.size); write(image)
        }
        return bytes.toByteArray()
    }

    @Test fun damagedOldAndNewerCheckpointsAreDroppedQuietly() {
        val good = JSONObject().put("version", RunVault.VERSION).put("score", 10).put("skin", 0)
        val whole = vaultBytes(good.toString(), ByteArray(64) { 1 })
        for ((name, bytes) in listOf("empty" to ByteArray(0), "text" to "{\"score\":1}".toByteArray(), "garbage" to ByteArray(40) { 7 },
            "torn" to whole.copyOf(whole.size - 10), "huge length" to whole.copyOf().also { it[4] = 0x7F },
            "not json" to vaultBytes("{"), "no version" to vaultBytes("{\"version\":1}"),
            "older" to vaultBytes(JSONObject(good.toString()).put("version", RunVault.VERSION - 1).toString()),
            "newer" to vaultBytes(JSONObject(good.toString()).put("version", RunVault.VERSION + 1).toString()))) {
            file.writeBytes(bytes)
            RunVault.init(context)
            assertNull("Dropped: $name", RunVault.pending)
            assertFalse("Removed: $name", file.exists())
        }
        file.writeBytes(whole)
        RunVault.init(context)
        assertEquals(10, RunVault.pending!!.score)
        assertEquals(64, RunVault.pending!!.image!!.size)
    }

    @Test fun nonsenseValuesAreClampedAndTheRunStillStarts() {
        val state = JSONObject().put("version", RunVault.VERSION).put("score", 77).put("skin", 9999).put("bubbleSkin", -3)
            .put("trail", "pink").put("world", 99).put("bonus", 99).put("coins", -50).put("coinsF", "NaN").put("dist", 1e30)
            .put("runT", -4).put("diff", 7).put("magnet", JSONObject().put("left", 1e9).put("duration", 0))
            .put("bubble", JSONObject().put("left", 3).put("duration", 1)).put("shards", "x").put("track", 5).put("boostPresses", 999)
        file.writeBytes(vaultBytes(state.toString()))
        RunVault.init(context)
        assertNotNull(RunVault.pending)
        reopen().use {
            waitFor("the frozen run") { started() && Stage.paused }
            gl { game ->
                assertEquals(77, game.session.score)
                assertTrue(field(game, "coinsRun").getInt(game) >= 0)
                assertTrue(value<Difficulty>(game, "difficulty").diff <= 1f)
                assertTrue(value<PowerUps>(game, "powerUps").magnet.left <= 3600f)
                val bubble = value<Bubble>(game, "bubble")
                assertTrue("A timer's left never exceeds its bar", bubble.timer.left <= bubble.timer.duration)
            }
        }
    }

    /** A kept run goes straight on, from its named keys or from an image frozen mid-warp: no start-speed warp, no launch swoop, no wind-up. */
    @Test fun aKeptRunComesBackWithoutTheWarp() { for (exact in listOf(false, true)) comesBackWithoutTheWarp(exact) }

    private fun comesBackWithoutTheWarp(exact: Boolean) {
        val wasSpeed = Settings.startSpeed; val wasOn = Settings.startSpeedEnabled
        try {
            Settings.setStartSpeed(6)
            lateinit var state: JSONObject
            var image: ByteArray? = null
            launch(autoStart = true).use { liveRun(); gl { game ->
                state = game.checkpoint()!!
                if (exact) { value<StartWarp>(game, "startWarp").boost(6, 10, launch = true); image = game.freeze() }
            } }
            RunVault.save(state, image)
            assertTrue(RunVault.flush()); RunVault.init(context)
            reopen().use {
                waitFor("the frozen run") { started() && Stage.paused }
                gl { game ->
                    assertFalse("No warp", value<StartWarp>(game, "startWarp").active)
                    assertEquals(0f, value<RunCamera>(game, "rig").warp, 0f)
                    if (!exact) {
                        assertEquals("The camera is down already", 1f, value<RunCamera>(game, "rig").intro, 0f)
                        assertTrue("Past the start ease", field(game, "runT").getFloat(game) - field(game, "rampFrom").getFloat(game) >= 1.5f)
                    }
                }
            }
        } finally { Settings.setStartSpeed(wasSpeed); Settings.setStartSpeedEnabled(wasOn) }
    }

    /** An image of a run already over is never thawed into a frozen corpse: the run goes on from its named keys. */
    @Test fun anImageOfADeadRunFallsBackToTheNamedKeys() {
        lateinit var state: JSONObject
        lateinit var image: ByteArray
        launch(autoStart = true).use {
            liveRun()
            gl { game ->
                game.session.setScore(250)
                state = game.checkpoint()!!
                val dead = field(game, "dead")
                dead.setBoolean(game, true); image = game.freeze(); dead.setBoolean(game, false)
            }
        }
        RunVault.save(state, image); assertTrue(RunVault.flush()); RunVault.init(context)
        reopen().use {
            waitFor("the frozen run") { started() && Stage.paused }
            gl { game ->
                assertFalse("Not dead", field(game, "dead").getBoolean(game))
                assertFalse(game.session.isOver)
                assertEquals(250, game.session.score)
            }
        }
    }

    /** A score at the top of Int would wrap negative with the next point (and post a nonsense best). */
    @Test fun anAbsurdScoreIsCappedSoItCannotWrap() {
        val state = JSONObject().put("version", RunVault.VERSION).put("score", 1e18).put("skin", 0).put("coins", 3e9)
            .put("resumes", Int.MAX_VALUE).put("rowsPassed", 1e12)
        file.writeBytes(vaultBytes(state.toString()))
        RunVault.init(context)
        assertEquals(RunVault.COUNT_MAX, RunVault.pending!!.score)
        reopen().use {
            waitFor("the frozen run") { started() && Stage.paused }
            gl { game ->
                assertEquals(RunVault.COUNT_MAX, game.session.score)
                assertTrue(field(game, "resumes").getInt(game) > 0)
                game.session.addScore(5)
                assertTrue("Counting on stays positive", game.session.score > 0)
            }
        }
    }

    @Test fun menuAndRestartQuitTheRunButKeepEverythingCollected() {
        val bank = Progress.coins; val boxes = Progress.unopenedBoxes; val runs = Progress.runs
        launch(autoStart = true).use { scenario ->
            liveRun()
            gl { game ->
                Stage.paused = true
                game.session.setScore(4321)
                field(game, "coinsRun").setInt(game, 40); field(game, "coinsRunF").setDouble(game, 40.0); game.session.setCoins(40)
                field(game, "boxesRun").setInt(game, 1); game.session.setBoxes(1)
                RunVault.save(game.checkpoint()!!)
            }
            scenario.onActivity { it.returnToMenu() }
            waitFor("the menu") { !started() }
            assertNull("MENU leaves nothing to continue", RunVault.pending)
            assertEquals(bank + 40, Progress.coins)
            assertEquals("A box picked up is kept for the next results", boxes + 1, Progress.unopenedBoxes)
            assertEquals(runs + 1, Progress.runs)
            assertTrue("A quit run's score still counts", Scores.best("cuberun") >= 4321)

            gl { game -> game.onTap(.5f, .5f) }
            waitFor("a new run") { started() }
            gl { game ->
                Stage.paused = true
                assertEquals("A new run starts from nothing", 0, game.session.score)
                field(game, "coinsRun").setInt(game, 5); field(game, "coinsRunF").setDouble(game, 5.0); game.session.setCoins(5)
                RunVault.save(game.checkpoint()!!)
            }
            scenario.onActivity { it.restartFromPause() }
            SystemClock.sleep(500)
            gl { game -> Stage.paused = true; assertEquals(0, game.session.score) }
            assertEquals(bank + 45, Progress.coins)
            assertEquals(runs + 2, Progress.runs)
            assertNull("RESTART leaves nothing to continue", RunVault.pending?.takeIf { it.score > 0 })
        }
        Progress.flush(); Progress.init(context)
        assertEquals(bank + 45, Progress.coins)
    }

    @Test fun keptBoxesOpenOnceAndShowOnTheNextResults() {
        val boxes = Progress.unopenedBoxes
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val session = GameHostSession(android.app.Activity(), "cuberun").also { it.runStarted() }
            session.setBoxes(1); session.setBoxes(3); session.setBoxes(3)
            assertEquals(boxes + 3, Progress.unopenedBoxes)
            session.abandonRun()
            Progress.openKeptBox()
            assertEquals(boxes + 2, Progress.unopenedBoxes)
            Progress.zenRun = true
            GameHostSession(android.app.Activity(), "cuberun").also { it.runStarted() }.setBoxes(5)
            Progress.zenRun = false
            assertEquals("Zen keeps nothing", boxes + 2, Progress.unopenedBoxes)
        }
        Progress.flush(); Progress.init(context)
        assertEquals(boxes + 2, Progress.unopenedBoxes)
        repeat(2) { Progress.openKeptBox() }
        assertEquals(boxes, Progress.unopenedBoxes)
    }

    @Test fun testRunsNeverReachTheDiskOrReplaceARealRun() {
        val real = JSONObject().put("score", 55).put("skin", 0)
        RunVault.save(real); assertTrue(RunVault.flush())
        Settings.setDevMode(true)
        assertNull("A real run is not offered to a dev session", RunVault.pending)
        RunVault.save(JSONObject().put("score", 9).put("skin", 0))
        assertEquals(9, RunVault.pending!!.score)
        RunVault.clear(); assertTrue(RunVault.flush())
        Settings.setDevMode(false)
        RunVault.init(context)
        assertEquals("The real run waited on disk, untouched", 55, RunVault.pending!!.score)
    }

    @Test fun closingTheHostOnPurposeLeavesNothingBehind() {
        launch(autoStart = true).use {
            liveRun()
            gl { game -> Stage.paused = true; game.session.setScore(12); RunVault.save(game.checkpoint()!!) }
        }
        assertTrue(RunVault.flush())
        assertNull(RunVault.pending)
    }

    /**
     * Not a test: the device drill for docs/resume.md. `-e drill <seconds>` starts an
     * unbreakable run with a magnet and leaves it playing, so it can be backgrounded,
     * killed or rebooted from adb while it is live; `-e crash java|gl|native` crashes it
     * at the end instead.
     */
    @Test fun drill() {
        val seconds = InstrumentationRegistry.getArguments().getString("drill")?.toLongOrNull()
        assumeTrue(seconds != null)
        launch(autoStart = true).use {
            liveRun()
            gl { game ->
                Stage.paused = false
                value<PowerUps>(game, "powerUps").magnet.start(3600f)
            }
            SystemClock.sleep(seconds!! * 1000)
            // `-e crash java|gl|native`: then crash the app as CrashDrill does, mid-run.
            when (InstrumentationRegistry.getArguments().getString("crash")) {
                "java" -> { android.os.Handler(android.os.Looper.getMainLooper()).post { throw IllegalStateException("Drill: main thread crash") }; SystemClock.sleep(5000) }
                "gl" -> { com.badlogic.gdx.Gdx.app.postRunnable { throw IllegalStateException("Drill: GL thread crash") }; SystemClock.sleep(5000) }
                "native" -> android.os.Process.sendSignal(android.os.Process.myPid(), 11)
            }
        }
    }
}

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
    private val file get() = File(context.filesDir, "suspended-run.json")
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
        Settings.setDevMode(false); Settings.testPillWorld = false; Settings.testSection = -1; Settings.testSpaceWorld = false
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

    private fun launch(autoStart: Boolean) = ActivityScenario.launch<GameActivity>(
        Intent(context, GameActivity::class.java).putExtra(Hud.EXTRA_AUTOSTART, autoStart))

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
            scenario.onActivity { it.returnToMenu(keepRun = true) }
            waitFor("the menu") { !started() }
            assertEquals("Resume later neither counts nor ends the run", runs, Progress.runs)
            assertTrue("Its score is recorded right away", Scores.best("cuberun") >= 1234)

            // A new process reads the checkpoint back from disk.
            assertTrue(RunVault.flush()); RunVault.init(context)
            val pending = RunVault.pending!!
            assertEquals(1234, pending.score)
            assertEquals(steady(before).toString(), steady(pending.json).toString())

            gl { game ->
                assertEquals("The menu stands in the run's biome", pending.world, value<cube.run.game.world.WorldRunner>(game, "worlds").world.id)
                game.onTap(.5f, .5f)
                assertTrue(field(game, "started").getBoolean(game))
                game.onTap(.5f, .5f) // a second tap is just a tap
                Stage.paused = true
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

    @Test fun outerSpaceAndItsTripComeBack() {
        launch(autoStart = true).use {
            liveRun()
            gl { game ->
                Stage.paused = true
                game.session.setScore(600)
                val state = game.checkpoint()!!.put("bonus", Bonus.SPACE).put("spaceSeed", 4242)
                    .put("track", JSONObject().put("bonusRowsLeft", 17).put("rowsSpawned", 400))
                (game.session as GameHostSession).resetToMenu(); call(game, "resetToMenu") // quitting clears the live run's own save
                assertNull(RunVault.pending)
                RunVault.save(state)
                game.onTap(.5f, .5f)
                assertEquals(Bonus.SPACE, field(game, "bonus").getInt(game))
                assertEquals(4242, value<SpaceWorld>(game, "space").trip!!.seed)
                assertEquals(Bonus.SPACE, value<cube.run.game.track.Track>(game, "track").bonus)
                assertEquals(600, game.session.score)
            }
        }
    }

    @Test fun damagedOldAndNewerCheckpointsAreDroppedQuietly() {
        val good = JSONObject().put("version", RunVault.VERSION).put("score", 10).put("skin", 0)
        for (text in listOf("", "{", "garbage\u0000", "[]", "{\"version\":1}",
            JSONObject(good.toString()).put("version", RunVault.VERSION - 1).toString(),
            JSONObject(good.toString()).put("version", RunVault.VERSION + 1).toString())) {
            file.writeText(text)
            RunVault.init(context)
            assertNull("Dropped: $text", RunVault.pending)
            assertFalse("Removed: $text", file.exists())
        }
        file.writeText(good.toString())
        RunVault.init(context)
        assertEquals(10, RunVault.pending!!.score)
    }

    @Test fun nonsenseValuesAreClampedAndTheRunStillStarts() {
        val state = JSONObject().put("version", RunVault.VERSION).put("score", 77).put("skin", 9999).put("bubbleSkin", -3)
            .put("trail", "pink").put("world", 99).put("bonus", 99).put("coins", -50).put("coinsF", "NaN").put("dist", 1e30)
            .put("runT", -4).put("diff", 7).put("magnet", JSONObject().put("left", 1e9).put("duration", 0))
            .put("bubble", JSONObject().put("left", 3).put("duration", 1)).put("shards", "x").put("track", 5).put("boostPresses", 999)
        file.writeText(state.toString())
        RunVault.init(context)
        assertNotNull(RunVault.pending)
        launch(autoStart = false).use {
            waitFor("the scene") { runCatching { gl { true } }.getOrDefault(false) }
            gl { game ->
                call(game, "finishOpening")
                game.onTap(.5f, .5f)
                assertTrue(field(game, "started").getBoolean(game))
                Stage.paused = true
                assertEquals(77, game.session.score)
                assertTrue(field(game, "coinsRun").getInt(game) >= 0)
                assertTrue(value<Difficulty>(game, "difficulty").diff <= 1f)
                assertTrue(value<PowerUps>(game, "powerUps").magnet.left <= 3600f)
                val bubble = value<Bubble>(game, "bubble")
                assertTrue("A timer's left never exceeds its bar", bubble.timer.left <= bubble.timer.duration)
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

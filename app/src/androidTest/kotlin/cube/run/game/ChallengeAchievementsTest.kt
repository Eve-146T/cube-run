package cube.run.game

import android.content.SharedPreferences
import com.badlogic.gdx.graphics.Color
import cube.run.core.Stage
import cube.run.data.Achievements
import cube.run.data.Progress
import cube.run.data.Skins
import cube.run.game.track.*
import org.junit.Assert.*
import org.junit.Test

/** Icarus, Poltergeist, Juggernaut and Full Throttle are earned the way the page says (#73). */
class ChallengeAchievementsTest {
    private fun cube(id: Int, extra: (SharedPreferences.Editor) -> Unit = {}): (SharedPreferences.Editor) -> Unit = {
        it.putInt("owned_skins", 1 or (1 shl id)).putInt("skin", id); extra(it)
    }
    /** A road-wide pillar, or a narrow one at [x] that the cube does not touch. */
    private fun pillar(x: Float? = null) = Ob(Color.RED, x ?: 0f, .31f, if (x == null) 3f else .7f, ObType.SOLID, 1.4f, .62f, .7f)
    private fun earned(id: String) = Achievements.snapshot(Achievements.all.single { it.id == id }).earnedTiers
    private fun method(name: String, vararg types: Class<*>) =
        CubeRun::class.java.getDeclaredMethod(name, *types).apply { isAccessible = true }

    @Test fun juggernautCountsEverySolidABubbleSmashesInOneRun() = playingRun(cube(0) { it.putInt("bubbles", 5) }) { run ->
        val bubble = run.read<Bubble>("bubble")
        bubble.activate(0f, .5f, quiet = true)
        run.rows(listOf(
            Row(-6f, arrayListOf(pillar(), pillar(-2f))),
            Row(-10f, arrayListOf(pillar(), Ob(Color.BLUE, 2f, .5f, .7f, ObType.PLAT, 1.4f, 1f, 2f))),
        ))
        run.frames(40)
        assertFalse("The bubble took the hit", run.read<Boolean>("dead"))
        assertEquals("Both solids in the row hit and the one in the breather zone; the platform is not an obstacle", 3, Progress.metric("juggernaut"))
        bubble.activate(0f, .5f, quiet = true)
        run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
        run.frames(40)
        assertEquals("Smashes add up within a run", 4, Progress.metric("juggernaut"))
        run.restart()
        run.read<Bubble>("bubble").activate(0f, .5f, quiet = true)
        run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
        run.frames(40)
        assertEquals("A new run starts from zero and keeps the best", 4, Progress.metric("juggernaut"))
        assertEquals(0, earned("juggernaut"))
        Progress.bestMetric("juggernaut", 300)
        assertEquals(1, earned("juggernaut"))
    }

    @Test fun aSecondWindSmashCountsTowardsJuggernaut() = playingRun(cube(0) { it.putInt("revives", 1) }) { run ->
        run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
        run.frames(40)
        assertFalse(run.read<Boolean>("dead"))
        assertEquals(1, Progress.metric("juggernaut"))
    }

    @Test fun poltergeistCountsEachGhostPhaseAcrossRuns() = playingRun(cube(13)) { run ->
        run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
        run.frames(40)
        assertFalse("The Ghost slipped through", run.read<Boolean>("dead"))
        assertEquals(1, Progress.metric("poltergeist"))
        repeat(Skins.PHASES_PER_RUN - 1) {
            run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
            run.frames(40)
            assertFalse("Three slips a run", run.read<Boolean>("dead"))
        }
        assertEquals(Skins.PHASES_PER_RUN, Progress.metric("poltergeist"))
        run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
        run.frames(40)
        assertTrue("No fourth slip", run.read<Boolean>("dead"))
        assertEquals(Skins.PHASES_PER_RUN, Progress.metric("poltergeist"))
        run.restart()
        run.rows(listOf(Row(-6f, arrayListOf(pillar()))))
        run.frames(40)
        assertEquals("Lifetime count", Skins.PHASES_PER_RUN + 1, Progress.metric("poltergeist"))
        Progress.addMetric("poltergeist", 100 - Skins.PHASES_PER_RUN - 1)
        assertEquals(1, earned("poltergeist"))
    }

    @Test fun icarusNeedsAToxicDeathInFlight() = playingRun(cube(Skins.TOXIC_ID)) { run ->
        val collect = method("collectCoin", Coin::class.java, Float::class.javaPrimitiveType!!)
        val player = run.read<Player>("player")
        collect.invoke(run.game, Coin(0f, .5f, 0f).apply { toxic = true; toxicAssigned = true }, 0f)
        assertTrue(run.read<Boolean>("dead"))
        assertEquals("On the ground it does not count", 0, Progress.metric("icarus"))
        run.restart()
        player.setFlying(true)
        collect.invoke(run.game, Coin(0f, 3f, 0f).apply { toxic = true; toxicAssigned = true }, 0f)
        assertTrue(run.read<Boolean>("dead"))
        assertEquals(1, Progress.metric("icarus"))
        assertEquals(1, earned("icarus"))
    }

    @Test fun icarusIsOnlyForTheToxicCube() = playingRun(cube(3)) { run ->
        run.read<Player>("player").setFlying(true)
        method("die").invoke(run.game)
        assertTrue(run.read<Boolean>("dead"))
        assertEquals(0, Progress.metric("icarus"))
    }

    @Test fun fullThrottleNeedsAllTenBoosts() = playingRun({ it.putInt("perk_fasterstart", 5) }) { run ->
        Stage.boostRequests.set(9); run.frames(1)
        run.game.session.setScore(1600)
        assertEquals("Nine boosts are not enough", 0, Progress.metric("full_throttle"))
        Stage.boostRequests.set(1); run.frames(1)
        run.game.session.setScore(1480)
        assertEquals("Progress counts in steps of 50", 1450, Progress.metric("full_throttle"))
        assertEquals(0, earned("full_throttle"))
        run.game.session.setScore(1500)
        assertEquals(1500, Progress.metric("full_throttle"))
        assertEquals(1, earned("full_throttle"))
        run.game.session.setScore(2237)
        assertEquals("The record keeps climbing past the goal", 2200, Progress.metric("full_throttle"))
        run.game.session.gameOver()
        assertEquals("Game over records the exact score", 2237, Progress.metric("full_throttle"))
    }

    /** Untouchable (#97): a road bubble goes into the stock and leaves the run untouched; real power-ups still spoil it. */
    @Test fun untouchableLetsRoadBubblesPass() = playingRun(cube(0)) { run ->
        val pickup = method("collectPickup", Row::class.java, Float::class.javaPrimitiveType!!)
        fun take(kind: Int) = pickup.invoke(run.game, Row(-0.5f, arrayListOf()).apply { this.pickup = kind }, -0.5f)
        for (kind in listOf(Pickup.MAGNET, Pickup.MULT, Pickup.JET)) {
            run.restart()
            take(kind)
            run.game.session.setScore(150)
            assertEquals("pickup $kind is a power-up", 0, Progress.metric("untouchable"))
        }
        run.restart()
        val powerups = Progress.totalPowerups
        take(Pickup.BUBBLE); take(Pickup.SHARD_EMBER)
        run.game.session.setScore(150)
        assertEquals("a bubble and a shard leave it untouched", 150, Progress.metric("untouchable"))
        assertEquals("Power Collector still counts the bubble", powerups + 1, Progress.totalPowerups)
        assertEquals(1, earned("untouchable"))
    }

    /** Silent but Deadly (#102): run with quiet coins on as the Toxic cube, from start to finish. */
    private fun quietly(quiet: Boolean, body: () -> Unit) {
        val was = cube.run.data.Settings.quietCoins
        try { cube.run.data.Settings.setQuietCoins(quiet); body() } finally { cube.run.data.Settings.setQuietCoins(was) }
    }

    @Test fun silentButDeadlyNeedsTheToxicCubeWithQuietCoins() = quietly(true) {
        playingRun(cube(Skins.TOXIC_ID)) { run ->
            run.restart()
            run.game.session.setScore(499)
            assertEquals(499, Progress.metric("silent_but_deadly"))
            assertEquals(0, earned("silent_but_deadly"))
            run.game.session.setScore(620)
            assertEquals("capped while it counts live", 500, Progress.metric("silent_but_deadly"))
            assertEquals(1, earned("silent_but_deadly"))
            run.game.session.gameOver()
            assertEquals("the whole run's score is its record", 620, Progress.metric("silent_but_deadly"))
        }
    }

    @Test fun silentButDeadlyIsOnlyForTheToxicCube() = quietly(true) {
        playingRun(cube(3)) { run ->
            run.restart()
            run.game.session.setScore(600)
            assertEquals(0, Progress.metric("silent_but_deadly"))
        }
    }

    @Test fun silentButDeadlyNeedsQuietCoinsAllRun() = quietly(false) {
        playingRun(cube(Skins.TOXIC_ID)) { run ->
            run.restart()
            run.game.session.setScore(600)
            assertEquals("loud coins", 0, Progress.metric("silent_but_deadly"))
            cube.run.data.Settings.setQuietCoins(true)
            run.restart()
            run.game.session.setScore(200)
            cube.run.data.Settings.setQuietCoins(false)
            run.game.session.setScore(600)
            run.game.session.gameOver()
            assertEquals("turning the coins back up ends the attempt", 200, Progress.metric("silent_but_deadly"))
        }
    }

    @Test fun finishedChallengesKeepTheRealRecord() = playingRun(cube(0)) { run ->
        Progress.recordCenteredScore(140); Progress.recordCoinlessScore(75)
        repeat(12) { run.game.session.mysteryBoxMissed() }
        run.game.session.runSeconds(613)
        run.game.session.gameOver()
        Progress.init(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext)
        assertEquals("Stay Centered", 140, Progress.bestCenteredScore)
        assertEquals("Homeress", 75, Progress.bestCoinlessScore)
        assertEquals("Gambliphobic", 12, Progress.maxRunMissedBoxes)
        assertEquals("Long Con: the exact time, not the last ten", 613, Progress.metric("long_con"))
    }

    /** Start a flight, then lay hand-placed coins of that flight (and others) in its path; true if Sky Sweeper is earned once it lands. */
    private fun sweep(run: RunControls, coins: (flight: Int, y: Float) -> List<Coin>): Boolean {
        method("collectPickup", Row::class.java, Float::class.javaPrimitiveType!!)
            .invoke(run.game, Row(-0.5f, arrayListOf()).apply { pickup = Pickup.JET }, -0.5f)
        val player = run.read<Player>("player")
        run.frames(90) // the climb
        val flight = run.read<Track>("track").flight
        run.rows(listOf(Row(-12f, arrayListOf()).apply { this.coins = ArrayList(coins(flight, player.py)); scored = true }))
        var n = 0
        while (player.flying && n++ < 1200) run.frames(1)
        assertFalse("landed", player.flying)
        run.frames(30)
        assertFalse(run.read<Boolean>("dead"))
        return Progress.metric("sky_sweeper") > 0
    }

    @Test fun skySweeperMissingALineCoinDoesNotCount() = playingRun(cube(0)) { run ->
        assertFalse(sweep(run) { f, y -> listOf(Coin(0f, y, 0f).apply { flight = f }, Coin(Lanes.NORMAL_W, y, -2f).apply { flight = f }) })
        assertEquals(0, earned("sky_sweeper"))
    }

    @Test fun skySweeperCountsEveryLineCoinButNotTheLanding() = playingRun(cube(0)) { run ->
        assertTrue(sweep(run) { f, y -> listOf(
            Coin(0f, y, 0f).apply { flight = f }, Coin(0f, y, -2f).apply { flight = f },
            Coin(Lanes.NORMAL_W, 0.5f, -3f), // a checkerboard coin out of reach: never asked for
        ) })
        assertEquals(1, earned("sky_sweeper"))
    }
}

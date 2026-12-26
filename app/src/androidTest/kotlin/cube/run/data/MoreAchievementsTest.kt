package cube.run.data

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.core.GameHostSession
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** The new cards are driven by real persisted events and per-run host state. */
class MoreAchievementsTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var prefs: SharedPreferences
    private lateinit var saved: Map<String, *>
    private lateinit var scorePrefs: SharedPreferences
    private lateinit var savedScores: Map<String, *>

    @Before fun setUp() {
        prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)
        saved = prefs.all
        scorePrefs = context.getSharedPreferences("scores", Context.MODE_PRIVATE)
        savedScores = scorePrefs.all
        prefs.edit().clear().putBoolean("achievements_unlocked", true).commit()
        scorePrefs.edit().clear().commit()
        Settings.init(context)
        Progress.init(context)
        Scores.init(context)
    }

    @After fun tearDown() {
        fun restore(store: SharedPreferences, values: Map<String, *>) {
            val edit = store.edit().clear()
            for ((key, value) in values) when (value) {
                is Int -> edit.putInt(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
            }
            edit.commit()
        }
        restore(prefs, saved); restore(scorePrefs, savedScores)
        Progress.init(context)
    }

    private fun value(id: String) = Achievements.snapshot(Achievements.tracked.single { it.id == id }).value
    private fun session() = GameHostSession(Activity(), "cuberun").also { it.runStarted() }

    @Test fun pileDriverRequires300InOneRunAndPersistsItsReward() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val s = GameHostSession(Activity(), "cuberun")
        s.groundPounded(); assertEquals(0, value("pile_driver"))
        s.runStarted(); repeat(150) { s.groundPounded() }
        s.resetToMenu(); s.runStarted(); repeat(150) { s.groundPounded() }
        assertEquals("Separate runs do not add together", 150, value("pile_driver"))
        val definition = Achievements.all.single { it.id == "pile_driver" }
        assertEquals(0, Achievements.snapshot(definition).earnedTiers)
        repeat(149) { s.groundPounded() }
        assertEquals(299, value("pile_driver")); assertEquals(0, Achievements.snapshot(definition).earnedTiers)
        s.groundPounded(); assertEquals(1, Achievements.snapshot(definition).earnedTiers)
        Progress.init(context); assertEquals(300, value("pile_driver"))
        assertEquals(2000, Achievements.claim("pile_driver")); assertEquals(0, Achievements.claim("pile_driver"))
        }
    }

    @Test fun allSelectedAchievementsHaveTargetsAndPayouts() {
        val all = Achievements.all
        assertEquals(47, all.size)
        assertEquals(listOf("very_silent_treatment", "neo", "what_goes_up"), all.filter { it.secret }.map { it.id })
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertFalse(all.any { it.id == "portal_hopper" })
        for (definition in all) {
            assertTrue(definition.title, definition.thresholds.all { it > 0 })
            assertTrue(definition.title, definition.thresholds.toList().zipWithNext().all { (a, b) -> a < b })
            for (tier in definition.thresholds.indices) assertTrue(definition.title, Achievements.reward(definition, tier) > 0)
        }
    }

    @Test fun runCountersUseBoundariesAndPersist() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val s = session()
        assertEquals(1, value("regular"))
        s.nearMiss(); s.boxCollected(); s.coalCollected(); s.fullKitHeld()
        s.runSeconds(600); s.distanceCovered(125); s.distanceCovered(249)
        s.setBonus(Bonus.WIDE); s.setBonus(Bonus.HILLS); s.setBonus(Bonus.FLOAT); s.setBonus(Bonus.KALEIDO)
        s.addShard(0); s.addShard(1); s.addShard(2)
        s.setCoins(10_000)
        s.jackpotWon(5_000)
        s.runCrashed(2f)
        assertEquals(0, value("stage_fright"))
        s.gameOver()
        assertEquals(249, value("long_hauler"))
        assertEquals(1, value("near_miss"))
        assertEquals(1, value("greedy"))
        assertEquals(1, value("coal_miner"))
        assertEquals(1, value("full_kit"))
        assertEquals(600, value("long_con"))
        assertEquals(4, value("globetrotter"))
        assertEquals(4, value("scenic_route"))
        assertEquals(3, value("shard_hunter"))
        assertEquals(10_000, value("magpie"))
        assertEquals(1, value("house_loses"))
        assertEquals(3, value("shardsmith"))
        Progress.init(context)
        assertEquals(249, value("long_hauler"))
        assertEquals(4, value("globetrotter"))
        }
    }

    @Test fun qualifyingRunsAndShopVisitsDoNotLeakAcrossRuns() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
        assertEquals(0, value("bankrupt"))
        val first = session()
        first.setScore(149); first.powerupPickedUp(); first.setScore(150)
        assertEquals(149, value("untouchable"))
        first.setBonus(Bonus.WIDE); first.setBonus(Bonus.HILLS)
        first.runCrashed(1.9f)
        assertEquals(1, value("stage_fright"))
        val second = session()
        second.setBonus(Bonus.FLOAT); second.setBonus(Bonus.KALEIDO)
        assertEquals(2, value("scenic_route"))
        second.setScore(150)
        assertEquals(150, value("untouchable"))
        Progress.shopOpened(); Progress.shopClosed()
        assertEquals(1, value("just_browsing"))
        Progress.addCoins(120)
        Progress.shopOpened(); assertTrue(Progress.buyBubble()); Progress.shopClosed()
        assertEquals(0, value("just_browsing"))
        assertEquals(0, value("bubble_popper")) // Buying does not spend a bubble.
        assertEquals(1, value("bankrupt"))
        }
    }

    @Test fun pointlessSwipesAndSilentRunRequireTheExactActions() {
        val sound = Settings.soundEnabled
        val haptics = Settings.hapticsEnabled
        try {
            Settings.setSoundEnabled(false); Settings.setHapticsEnabled(false)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val first = session()
                first.laneChanged(0, 3) // A portal remap or generic lane event is not a swipe.
                assertEquals(0, value("two_ez"))
                first.userLaneSwipe(1, 0); first.userLaneSwipe(0, 1)
                assertEquals(1, value("two_ez"))
                first.setScore(100)
                Settings.setSoundEnabled(true); Settings.setSoundEnabled(false)
                first.gameOver()
                assertEquals(0, value("silent_treatment"))
                val second = session()
                second.setScore(100); second.gameOver()
                assertEquals(1, value("silent_treatment"))
            }
        } finally {
            Settings.setSoundEnabled(sound); Settings.setHapticsEnabled(haptics)
        }
    }

    /** What is equipped, set directly (equipping normally needs the item bought). */
    private fun equip(field: String, id: Int) =
        Progress::class.java.getDeclaredField(field).apply { isAccessible = true }.setInt(Progress, id)

    @Test fun verySilentRunNeedsEverythingStrippedAndAThousandPoints() {
        val sound = Settings.soundEnabled; val haptics = Settings.hapticsEnabled
        val quiet = Settings.quietCoins; val speed = Settings.startSpeed; val speedOn = Settings.startSpeedEnabled
        val trail = Progress.trail; val bubble = Progress.bubbleSkin; val skin = Progress.skin
        try {
            Settings.setSoundEnabled(false); Settings.setHapticsEnabled(false)
            Settings.setQuietCoins(true); Settings.setStartSpeed(0)
            equip("skin", 0); equip("bubbleSkin", 0); equip("trail", Trails.NONE_ID)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val short = session(); short.setScore(999); short.gameOver()
                assertEquals("999 is not enough", 0, value("very_silent_treatment"))
                assertEquals("but it is plenty for the plain silent run", 1, value("silent_treatment"))
                equip("trail", 0)
                val trailed = session(); trailed.setScore(1000); trailed.gameOver()
                assertEquals("a trail breaks the silence", 0, value("very_silent_treatment"))
                equip("trail", Trails.NONE_ID); Settings.setStartSpeed(1)
                val sped = session(); sped.setScore(1000); sped.gameOver()
                assertEquals("a head start does too", 0, value("very_silent_treatment"))
                Settings.setStartSpeed(0)
                val bare = session(); bare.setScore(1000); bare.gameOver()
                assertEquals(1, value("very_silent_treatment"))
            }
        } finally {
            Settings.setSoundEnabled(sound); Settings.setHapticsEnabled(haptics)
            Settings.setQuietCoins(quiet); Settings.setStartSpeed(speed); Settings.setStartSpeedEnabled(speedOn)
            equip("trail", trail); equip("bubbleSkin", bubble); equip("skin", skin)
        }
    }

    @Test fun remainingTargetsCanBeReachedByTheirOrdinaryActions() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            Progress.addBubble(10)
            repeat(10) { assertTrue(Progress.useBubble()) }
            assertEquals(1, Achievements.snapshot().single { it.definition.id == "bubble_popper" }.earnedTiers)
            Progress.addShards(0, 25)
            assertEquals(1, Achievements.snapshot().single { it.definition.id == "shardsmith" }.earnedTiers)
            repeat(10) { session() }
            assertEquals(1, Achievements.snapshot().single { it.definition.id == "regular" }.earnedTiers)
            val run = session()
            repeat(50) { run.nearMiss() }
            repeat(13) { run.boxCollected() }
            run.distanceCovered(10_000)
            repeat(50) {
                run.userLaneSwipe(1, 0)
                run.userLaneSwipe(0, 1)
            }
            for (id in listOf("near_miss", "greedy", "long_hauler", "two_ez"))
                assertEquals(id, 1, Achievements.snapshot().single { it.definition.id == id }.earnedTiers)
            repeat(100) { Progress.shopOpened(); Progress.shopClosed() }
            assertEquals(100, value("just_browsing"))
            val exact = session(); exact.setScore(67); exact.gameOver()
            assertEquals(1, value("exactly_67"))
        }
        prefs.edit().putInt("coins", 100_000).putInt("total_coins", 100_000).commit()
        Progress.init(context)
        repeat(5) { assertTrue(Progress.buyVoid()) }
        assertEquals(5, value("voidwalker"))
        assertEquals(1, Achievements.snapshot().single { it.definition.id == "voidwalker" }.earnedTiers)
    }
}

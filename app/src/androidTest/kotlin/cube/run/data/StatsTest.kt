package cube.run.data

import android.app.Activity
import androidx.test.platform.app.InstrumentationRegistry
import cube.run.core.GameHostSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Lifetime stats count real play only, survive a restart and are written in batches. */
class StatsTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs get() = context.getSharedPreferences("stats", 0)
    private var saved: Map<String, *> = emptyMap<String, Any>()
    private val names = listOf("progress", "scores")
    private var savedOthers: List<Map<String, *>> = emptyList()

    @Before fun remember() {
        Stats.flush()
        saved = prefs.all
        savedOthers = names.map { context.getSharedPreferences(it, 0).all }
        Settings.setDevMode(false); Progress.zenRun = false
    }

    @After fun restore() {
        Settings.setDevMode(false); Progress.zenRun = false
        for ((name, values) in (listOf("stats") + names).zip(listOf(saved) + savedOthers)) {
            val edit = context.getSharedPreferences(name, 0).edit().clear()
            values.forEach { (k, v) -> when (v) {
                is Int -> edit.putInt(k, v); is Long -> edit.putLong(k, v); is Float -> edit.putFloat(k, v)
                is Boolean -> edit.putBoolean(k, v); is String -> edit.putString(k, v)
            } }
            edit.commit()
        }
        Stats.init(context); Progress.init(context); Scores.init(context)
        RunVault.clear()
    }

    @Test fun countsAreBatchedAndSurviveARestart() {
        val jumps = Stats[Stats.JUMPS]
        Stats.add(Stats.JUMPS, 3); Stats.add(Stats.JUMPS)
        Stats.add(Stats.JUMPS, 0); Stats.add(Stats.JUMPS, -5)
        assertEquals(jumps + 4, Stats[Stats.JUMPS])
        assertEquals("Nothing is written per event", saved["jumps"] ?: 0L, prefs.getLong("jumps", 0L))
        Stats.flush()
        Stats.init(context)
        assertEquals(jumps + 4, Stats[Stats.JUMPS])
    }

    @Test fun testRunsCountNothing() {
        val slams = Stats[Stats.SLAMS]
        Settings.setDevMode(true)
        Stats.add(Stats.SLAMS, 10)
        Settings.setDevMode(false)
        assertEquals(slams, Stats[Stats.SLAMS])
    }

    @Test fun aRunAddsItsScoreTimeAndJackpots() {
        val score = Stats[Stats.SCORE]; val time = Stats[Stats.PLAY_SECONDS]; val jackpots = Stats[Stats.JACKPOTS]
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val session = GameHostSession(Activity(), "stats_test").also { it.runStarted() }
            for (s in 1..12) session.runSeconds(s)
            session.runSeconds(12) // the same second twice counts once
            session.jackpotWon(300)
            session.setScore(4500)
            session.abandonRun()
        }
        assertEquals(score + 4500, Stats[Stats.SCORE])
        assertEquals(time + 12, Stats[Stats.PLAY_SECONDS])
        assertEquals(jackpots + 1, Stats[Stats.JACKPOTS])
        assertEquals("A run's end writes the batch", score + 4500, prefs.getLong("score", 0L))
    }

    @Test fun spendingCoinsCountsWhatWasSpent() {
        val spent = Stats[Stats.COINS_SPENT]
        Progress.addCoins(Progress.BUBBLE_PRICE)
        val bought = Progress.buyBubble()
        assertEquals(true, bought)
        assertEquals(spent + Progress.BUBBLE_PRICE, Stats[Stats.COINS_SPENT])
    }

    @Test fun zenScoresAreNotTotalled() {
        val score = Stats[Stats.SCORE]
        Progress.zenRun = true
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            GameHostSession(Activity(), "stats_test").also { it.runStarted() }.apply { setScore(900); abandonRun() }
        }
        assertEquals(score, Stats[Stats.SCORE])
    }
}

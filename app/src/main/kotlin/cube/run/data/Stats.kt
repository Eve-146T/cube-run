package cube.run.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Lifetime numbers for the Stats page that nothing else keeps. Counted in memory
 * and written in one batch every 30 s of play, at the end of a run and when the
 * app leaves the foreground, never per event. Test runs (dev mode, the explorers)
 * count nothing.
 *
 * Counters other systems already keep (runs, lifetime coins, distance, near
 * misses, power-ups, boxes, shards, the longest run) are read from [Progress].
 */
object Stats {
    const val SCORE = 0
    const val PLAY_SECONDS = 1
    const val COINS_SPENT = 2
    const val JACKPOTS = 3
    const val JUMPS = 4
    const val SLAMS = 5
    const val ROLLS = 6
    const val BUBBLE_SAVES = 7
    const val SECOND_WINDS = 8
    const val PORTALS = 9
    const val CRASHES = 10
    private const val COUNT = 11
    private val keys = arrayOf("score", "play_seconds", "coins_spent", "jackpots", "jumps", "slams", "rolls",
        "bubble_saves", "second_winds", "portals", "crashes")

    private var prefs: SharedPreferences? = null
    private val values = LongArray(COUNT)
    @Volatile private var dirty = false

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("stats", Context.MODE_PRIVATE)
        prefs = p
        synchronized(this) {
            for (i in 0 until COUNT) values[i] = p.getLong(keys[i], 0L).coerceAtLeast(0L)
            dirty = false
        }
    }

    operator fun get(stat: Int): Long = values[stat]

    /** Count [amount] more of [stat] (in memory; see [flush]). */
    fun add(stat: Int, amount: Long = 1L) {
        if (amount <= 0L || RunVault.testRun) return
        synchronized(this) {
            values[stat] = (values[stat] + amount).coerceAtLeast(0L) // saturates instead of wrapping
            dirty = true
        }
    }

    /** Write what changed since the last flush, in one asynchronous preferences write. */
    fun flush() {
        if (!dirty) return
        val p = prefs ?: return
        synchronized(this) {
            val edit = p.edit()
            for (i in 0 until COUNT) edit.putLong(keys[i], values[i])
            edit.apply()
            dirty = false
        }
    }

    /** The developer's progress reset forgets these too. */
    fun reset() {
        synchronized(this) {
            values.fill(0L); dirty = false
            prefs?.edit()?.clear()?.apply()
        }
    }
}

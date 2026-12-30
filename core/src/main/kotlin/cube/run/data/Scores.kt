package cube.run.data

import cube.run.core.platform.KeyValueStore
import cube.run.core.platform.KeyValueStores

/** Persistent high scores, one entry per game id. */
object Scores {
    private lateinit var prefs: KeyValueStore

    fun init(stores: KeyValueStores) {
        prefs = stores.open("scores")
    }

    fun best(id: String): Int = prefs.int("best_$id", 0)

    /** Records [v] if it beats the stored best. Returns true when it is a new best. */
    fun submit(id: String, v: Int): Boolean {
        if (v <= best(id)) return false
        prefs.edit().putInt("best_$id", v).apply()
        return true
    }
}

package cube.run.core.platform

/**
 * Minimal persistence surface with the semantics the game uses, mirroring the
 * shape of Android's `SharedPreferences` so the data objects stay untouched:
 * reads are immediate, writes go through [Editor], `apply()` schedules and
 * `commit()` flushes synchronously.
 */
interface KeyValueStore {
    fun int(key: String, def: Int): Int
    fun long(key: String, def: Long): Long
    fun float(key: String, def: Float): Float
    fun boolean(key: String, def: Boolean): Boolean
    fun string(key: String, def: String?): String?
    fun contains(key: String): Boolean
    fun edit(): Editor

    interface Editor {
        fun putInt(key: String, v: Int): Editor
        fun putLong(key: String, v: Long): Editor
        fun putFloat(key: String, v: Float): Editor
        fun putBoolean(key: String, v: Boolean): Editor
        fun putString(key: String, v: String?): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun apply()
        fun commit(): Boolean
    }
}

/** Opens one named store per surface (settings / progress / scores / …). */
fun interface KeyValueStores {
    fun open(name: String): KeyValueStore
}

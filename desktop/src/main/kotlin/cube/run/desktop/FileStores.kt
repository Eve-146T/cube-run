package cube.run.desktop

import cube.run.core.platform.KeyValueStore
import cube.run.core.platform.KeyValueStores
import java.io.File
import java.util.Properties

/**
 * File-backed persistence for the desktop: one human-readable properties
 * file per store (`settings`, `progress`, `scores`, …) under the game's
 * config directory. Reads are served from memory; writes merge and save
 * synchronously — the files are tiny and crash-safe writes beat latency here.
 */
class FileStores(private val dir: File) : KeyValueStores {
    override fun open(name: String): KeyValueStore = FileStore(File(dir, "$name.properties"))

    private class FileStore(private val file: File) : KeyValueStore {
        private val props = Properties()

        init {
            file.parentFile?.mkdirs()
            if (file.exists()) file.inputStream().use { props.load(it) }
        }

        private fun raw(key: String): String? = synchronized(this) { props.getProperty(key) }

        override fun int(key: String, def: Int): Int = raw(key)?.toIntOrNull() ?: def
        override fun long(key: String, def: Long): Long = raw(key)?.toLongOrNull() ?: def
        override fun float(key: String, def: Float): Float = raw(key)?.toFloatOrNull() ?: def
        override fun boolean(key: String, def: Boolean): Boolean = raw(key)?.let { it.equals("true", ignoreCase = true) } ?: def
        override fun string(key: String, def: String?): String? = raw(key) ?: def
        override fun contains(key: String): Boolean = raw(key) != null

        override fun edit(): KeyValueStore.Editor = object : KeyValueStore.Editor {
            private val puts = HashMap<String, String>()
            private val removals = HashSet<String>()
            private var cleared = false

            override fun putInt(key: String, v: Int) = put(key, v.toString())
            override fun putLong(key: String, v: Long) = put(key, v.toString())
            override fun putFloat(key: String, v: Float) = put(key, v.toString())
            override fun putBoolean(key: String, v: Boolean) = put(key, v.toString())
            override fun putString(key: String, v: String?) = if (v == null) remove(key) else put(key, v)
            override fun remove(key: String): KeyValueStore.Editor { removals.add(key); return this }
            override fun clear(): KeyValueStore.Editor { cleared = true; return this }
            override fun apply() { commit() }
            override fun commit(): Boolean = save(cleared, puts, removals)

            private fun put(key: String, value: String): KeyValueStore.Editor {
                puts[key] = value
                return this
            }
        }

        private fun save(cleared: Boolean, puts: Map<String, String>, removals: Set<String>): Boolean = synchronized(this) {
            if (cleared) props.clear()
            for (key in removals) props.remove(key)
            for ((key, value) in puts) props[key] = value
            try {
                file.outputStream().use { props.store(it, null) }
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}

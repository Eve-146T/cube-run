package cube.run.platform

import android.content.Context
import android.content.SharedPreferences
import cube.run.core.platform.KeyValueStore
import cube.run.core.platform.KeyValueStores

/** One store per name, backed by Android's SharedPreferences exactly as before the split. */
class AndroidStores(private val context: Context) : KeyValueStores {
    override fun open(name: String): KeyValueStore = SharedPrefsStore(context.getSharedPreferences(name, Context.MODE_PRIVATE))
}

private class SharedPrefsStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun int(key: String, def: Int): Int = prefs.getInt(key, def)
    override fun long(key: String, def: Long): Long = prefs.getLong(key, def)
    override fun float(key: String, def: Float): Float = prefs.getFloat(key, def)
    override fun boolean(key: String, def: Boolean): Boolean = prefs.getBoolean(key, def)
    override fun string(key: String, def: String?): String? = prefs.getString(key, def)
    override fun contains(key: String): Boolean = prefs.contains(key)
    override fun edit(): KeyValueStore.Editor = Editor(prefs.edit())

    private class Editor(private val editor: SharedPreferences.Editor) : KeyValueStore.Editor {
        override fun putInt(key: String, v: Int) = apply { putInt(key, v) }
        override fun putLong(key: String, v: Long) = apply { putLong(key, v) }
        override fun putFloat(key: String, v: Float) = apply { putFloat(key, v) }
        override fun putBoolean(key: String, v: Boolean) = apply { putBoolean(key, v) }
        override fun putString(key: String, v: String?) = apply { putString(key, v) }
        override fun remove(key: String) = apply { remove(key) }
        override fun clear() = apply { clear() }
        override fun apply() = editor.apply()
        override fun commit(): Boolean = editor.commit()
        private inline fun apply(block: SharedPreferences.Editor.() -> Unit): KeyValueStore.Editor {
            editor.block(); return this
        }
    }
}

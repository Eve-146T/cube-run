package cube.run.core

/**
 * Diagnostic notes attached to crash reports (GPU string, launch stage…).
 * The host wires [sink] to its crash reporter; without one, notes are dropped.
 */
object CrashNotes {
    @Volatile var sink: ((key: String, value: String) -> Unit)? = null
    fun note(key: String, value: String) { sink?.invoke(key, value) }
}

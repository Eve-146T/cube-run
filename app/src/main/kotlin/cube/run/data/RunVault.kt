package cube.run.data

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * The one suspended run: what "resume later", a backgrounded app and a killed
 * process all continue from. The game hands it a checkpoint on the GL thread;
 * the file is written on its own thread (temp file, fsync, rename), so a frame
 * never waits for the disk and a crash mid-write leaves the previous checkpoint.
 *
 * Rewards are never in here: coins, shards, bubbles and boxes are banked the
 * moment they are collected (see `Progress`), so a checkpoint only carries the
 * run itself and resuming one can never pay anything twice.
 *
 * Test runs (dev mode, the section explorer, the performance course) live in
 * memory only, so they can neither leak into real progress nor replace a real
 * run waiting on disk.
 */
object RunVault {
    /** Bump when a field changes meaning; older and newer checkpoints are then dropped, never misread. */
    const val VERSION = 1
    private const val FILE = "suspended-run.json"

    private var file: AtomicFile? = null
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "run-vault").apply { isDaemon = true } }
    /** Every save or clear supersedes the writes queued before it. */
    private val generation = AtomicLong()
    @Volatile private var saved: Snapshot? = null
    @Volatile private var test: Snapshot? = null

    /** A test run is never written to disk. */
    val testRun: Boolean get() = Settings.devMode || Settings.performanceCourse || Settings.testSection >= 0 ||
        Settings.testPillWorld || Settings.testSpaceWorld

    /**
     * Running inside instrumentation tests, which close one activity and open the next in
     * the same process: a run left live by one test must not be offered to the next.
     * (Real closes keep it: a swipe-away may report "finishing" after the run was saved.)
     */
    val instrumented: Boolean by lazy {
        runCatching { Class.forName("androidx.test.platform.app.InstrumentationRegistry") }.isSuccess
    }

    fun init(context: Context) {
        val f = AtomicFile(File(context.applicationContext.filesDir, FILE))
        file = f
        saved = read(f)
        test = null
    }

    /** The run waiting to be continued, if any. */
    val pending: Snapshot? get() = if (testRun) test else saved

    /** GL thread: keep [state] as the run to continue. Cheap: the disk write happens elsewhere. */
    fun save(state: JSONObject) {
        state.put("version", VERSION)
        val snapshot = Snapshot(state)
        if (testRun) { test = snapshot; return }
        saved = snapshot
        val text = state.toString()
        val gen = generation.incrementAndGet()
        writer.execute {
            if (gen != generation.get()) return@execute // a newer checkpoint or a clear is already queued
            write(text)
        }
    }

    /** The run ended (a crash, MENU, RESTART): nothing is left to continue. */
    fun clear() {
        if (testRun) { test = null; return }
        saved = null
        generation.incrementAndGet()
        writer.execute { runCatching { file?.delete() } }
    }

    /** The developer's progress reset: no run of any kind is left to continue. */
    fun forget() {
        test = null; saved = null
        generation.incrementAndGet()
        writer.execute { runCatching { file?.delete() } }
    }

    /** Wait (briefly) until every queued write has reached the disk: the activity may be reclaimed after this. */
    fun flush(timeoutMs: Long = 600L): Boolean = runCatching {
        writer.submit {}.get(timeoutMs, TimeUnit.MILLISECONDS); true
    }.getOrDefault(false)

    private fun write(text: String) {
        val f = file ?: return
        var stream: java.io.FileOutputStream? = null
        try {
            stream = f.startWrite()
            stream.write(text.toByteArray(Charsets.UTF_8))
            f.finishWrite(stream) // fsync, then rename over the old checkpoint
        } catch (_: Exception) {
            stream?.let { f.failWrite(it) }
        }
    }

    /** Anything unreadable, partial, from another format version or nonsensical is dropped. */
    private fun read(f: AtomicFile): Snapshot? {
        val snapshot = try {
            if (!f.baseFile.exists()) return null
            Snapshot(JSONObject(f.readFully().toString(Charsets.UTF_8)))
        } catch (_: Exception) { null }
        if (snapshot != null && snapshot.valid) return snapshot
        runCatching { f.delete() }
        return null
    }

    /** Typed, clamped access to a checkpoint: a damaged value falls back to a safe default instead of throwing. */
    class Snapshot(val json: JSONObject) {
        val valid: Boolean get() = json.optInt("version", -1) == VERSION && json.has("score") && json.has("skin")

        fun int(key: String, default: Int = 0, min: Int = 0, max: Int = Int.MAX_VALUE): Int {
            val v = json.optDouble(key, Double.NaN)
            return if (v.isNaN()) default else v.coerceIn(min.toDouble(), max.toDouble()).toInt()
        }

        fun float(key: String, default: Float = 0f, min: Float = 0f, max: Float = Float.MAX_VALUE): Float {
            val v = json.optDouble(key, Double.NaN)
            return if (v.isNaN() || v.isInfinite()) default else v.coerceIn(min.toDouble(), max.toDouble()).toFloat()
        }

        fun double(key: String, default: Double = 0.0, min: Double = 0.0, max: Double = Double.MAX_VALUE): Double {
            val v = json.optDouble(key, Double.NaN)
            return if (v.isNaN() || v.isInfinite()) default else v.coerceIn(min, max)
        }

        fun bool(key: String) = json.optBoolean(key, false)
        fun part(key: String) = Snapshot(json.optJSONObject(key) ?: JSONObject())

        val score: Int get() = int("score")
        val coins: Int get() = int("coins")
        /** The biome the run was in, so the menu can already stand there. */
        val world: Int get() = int("world", 0, 0, Worlds.all.size - 1)
    }
}

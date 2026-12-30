package cube.run.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import cube.run.core.platform.HapticsDriver
import cube.run.core.platform.SoundSink
import cube.run.data.Settings
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android's playback of the synthesized samples: a game-usage SoundPool.
 * Mirrors the original `SoundFx` wiring, including the load-completion gate.
 */
class SoundPoolSink : SoundSink {
    private val pool = SoundPool.Builder().setMaxStreams(12)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val loading = AtomicInteger(0)

    override fun load(names: List<String>, file: (String) -> File, onReady: () -> Unit): Map<String, Int> {
        pool.setOnLoadCompleteListener { _, _, _ -> if (loading.incrementAndGet() >= names.size) onReady() }
        return names.associateWith { pool.load(file(it).path, 1) }
    }

    override fun play(id: Int, vol: Float, rate: Float): Int = pool.play(id, vol, vol, 1, 0, rate)
    override fun loop(id: Int, vol: Float): Int = pool.play(id, vol, vol, 2, -1, 1f)
    override fun setVolume(stream: Int, vol: Float) = pool.setVolume(stream, vol, vol)
    override fun stop(stream: Int) = pool.stop(stream)
}

/**
 * The phone's rumble, moved verbatim from the pre-split `Haptics` object:
 * Vibrator calls cross Binder and can take several milliseconds on older
 * phones, so they run on a worker thread and a burst keeps one pending
 * strongest effect — never a queue of stale coin ticks playing after the
 * collision that produced them.
 */
class AndroidHapticsDriver(context: Context) : HapticsDriver {
    private val vib: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
    private var worker: Handler? = null
    private val lock = Any()
    private var pending: VibrationEffect? = null
    private var pendingPriority = 0
    private var scheduled = false
    private val tickEffect = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        else VibrationEffect.createOneShot(10, 70)
    private val clickEffect = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        else VibrationEffect.createOneShot(16, 160)
    private val heavyEffect = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        else VibrationEffect.createOneShot(24, 255)
    private val successEffect = VibrationEffect.createWaveform(longArrayOf(0, 26, 70, 40), intArrayOf(0, 170, 0, 255), -1)
    private val failEffect = VibrationEffect.createWaveform(longArrayOf(0, 70, 60, 140), intArrayOf(0, 120, 0, 230), -1)

    init {
        worker = Handler(HandlerThread("cube-haptics").apply { start() }.looper)
    }

    private val dispatch = object : Runnable {
        override fun run() {
            val next = synchronized(lock) { pending.also { pending = null; pendingPriority = 0 } }
            if (Settings.hapticsEnabled && next != null) runCatching { vib.vibrate(next) }
            synchronized(lock) {
                if (pending != null) worker?.post(this) else scheduled = false
            }
        }
    }

    override fun tick() = submit(tickEffect, 0)
    override fun click() = submit(clickEffect, 1)
    override fun heavy() = submit(heavyEffect, 2)
    override fun success() = submit(successEffect, 3)
    override fun fail() = submit(failEffect, 3)

    override fun buzz(ms: Int, amp: Int) {
        submit(VibrationEffect.createOneShot(ms.toLong().coerceAtLeast(1), amp.coerceIn(1, 255)), 2)
    }

    private fun submit(effect: VibrationEffect, priority: Int) {
        if (!Settings.hapticsEnabled) return
        val handler = worker ?: return
        synchronized(lock) {
            if (pending == null || priority >= pendingPriority) { pending = effect; pendingPriority = priority }
            if (!scheduled) { scheduled = true; handler.post(dispatch) }
        }
    }
}

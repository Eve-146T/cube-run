package cube.run.core.platform

import java.io.File

/**
 * Plays the procedurally synthesized WAV samples (see `core.SoundFx`).
 * Implemented per platform; [load] may work asynchronously but must invoke
 * [onReady] (from any thread) once every sample can actually play. Ids and
 * stream handles are opaque to the caller.
 */
interface SoundSink {
    /** Loads [names], resolving each sample's file through [file]. Returns name → sample id. */
    fun load(names: List<String>, file: (String) -> File, onReady: () -> Unit): Map<String, Int>

    /** Fires a one-shot at [vol] (0..1) and [rate] (0.5..2). Returns a stream handle, 0 = not playing. */
    fun play(id: Int, vol: Float, rate: Float): Int

    /** Starts sample [id] looping at [vol]. Returns a stream handle, 0 = not playing. */
    fun loop(id: Int, vol: Float): Int

    fun setVolume(stream: Int, vol: Float)
    fun stop(stream: Int)
}

/** Platform haptic pulses; a host without a rumble simply runs without a driver. */
interface HapticsDriver {
    fun tick()
    fun click()
    fun heavy()
    fun success()
    fun fail()
    /** One-shot buzz: [ms] milliseconds at [amp] 1..255 strength. */
    fun buzz(ms: Int, amp: Int)
}

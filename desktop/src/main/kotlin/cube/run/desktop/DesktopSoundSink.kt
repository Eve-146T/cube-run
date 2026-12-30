package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.files.FileHandle
import cube.run.core.platform.SoundSink
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Plays the synthesized samples through libGDX audio (OpenAL). Sound calls
 * arrive from the playback queue's worker thread, but OpenAL must only be
 * touched on the GL thread, so every operation is marshalled over with
 * [Gdx.app.postRunnable]. Stream handles are assigned synchronously so the
 * game's loop-volume control keeps working across the frame boundary.
 */
class DesktopSoundSink : SoundSink {

    private val nextHandle = AtomicInteger(1)
    private val sampleFiles = HashMap<Int, File>()
    private val sounds = ConcurrentHashMap<Int, Sound>()
    private val streams = ConcurrentHashMap<Int, Pair<Sound, Long>>()
    private val volumes = ConcurrentHashMap<Int, Float>()
    private val stopping = ConcurrentHashMap.newKeySet<Int>()

    override fun load(names: List<String>, file: (String) -> File, onReady: () -> Unit): Map<String, Int> {
        val ids = HashMap<String, Int>()
        for (name in names) {
            val id = nextHandle.getAndIncrement()
            ids[name] = id
            sampleFiles[id] = file(name)
        }
        Gdx.app.postRunnable {
            for (id in ids.values) {
                val handle: FileHandle = Gdx.files.absolute(sampleFiles[id]!!.absolutePath)
                sounds[id] = Gdx.audio.newSound(handle)
            }
            onReady()
        }
        return ids
    }

    override fun play(id: Int, vol: Float, rate: Float): Int {
        val handle = nextHandle.getAndIncrement()
        Gdx.app.postRunnable {
            val sound = sounds[id] ?: return@postRunnable
            register(handle, sound, sound.play(vol, rate, 0f))
        }
        return handle
    }

    override fun loop(id: Int, vol: Float): Int {
        val handle = nextHandle.getAndIncrement()
        Gdx.app.postRunnable {
            val sound = sounds[id] ?: return@postRunnable
            register(handle, sound, sound.loop(vol))
        }
        return handle
    }

    /** A stop that raced the play still silences the loop once it starts. */
    private fun register(handle: Int, sound: Sound, gdxId: Long) {
        if (gdxId == 0L) return
        if (stopping.remove(handle)) sound.stop(gdxId)
        else {
            streams[handle] = Pair(sound, gdxId)
            volumes.remove(handle)?.let { sound.setVolume(gdxId, it) }
        }
    }

    override fun setVolume(stream: Int, vol: Float) {
        if (stream == 0) return
        volumes[stream] = vol
        Gdx.app.postRunnable { streams[stream]?.let { it.first.setVolume(it.second, vol) } }
    }

    override fun stop(stream: Int) {
        if (stream == 0) return
        stopping.add(stream)
        Gdx.app.postRunnable { streams.remove(stream)?.let { it.first.stop(it.second) } }
    }
}

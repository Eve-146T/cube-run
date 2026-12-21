package cube.run.desktop

import com.badlogic.gdx.ApplicationListener
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import cube.run.core.SoundFx
import cube.run.core.Stage
import cube.run.game.CubeRun
import cube.run.data.Worlds
import java.io.File

/**
 * The desktop host: owns the platform services (file persistence, libGDX
 * audio for the synthesized samples), wraps [CubeRun] as the application
 * listener, chains the keyboard in front of the touch/mouse input, and
 * draws the minimal text HUD on top of the rendered frame.
 */
class DesktopGame : ApplicationListener {

    private val session = DesktopSession()
    private val game = CubeRun(session, firstWorld = Worlds.all.random().id)
    private val keys = DesktopKeys(game, session)
    private lateinit var hud: DesktopHud

    override fun create() {
        // The samples are synthesized WAVs; the sink plays them through libGDX
        // audio and keeps every OpenAL call on the GL thread.
        SoundFx.init(DesktopSoundSink(), File(System.getProperty("java.io.tmpdir"), "cube-run"))
        game.create()
        // Gdx3DGame installed its TouchInput (which also turns mouse drags into
        // swipes); chain the keyboard in front of it, like Android multiplexes
        // the key dispatcher above the touch surface.
        val touch = Gdx.input.inputProcessor
        Gdx.input.inputProcessor = InputMultiplexer(keys, touch)
        hud = DesktopHud(session)
    }

    override fun resize(width: Int, height: Int) = game.resize(width, height)

    override fun render() {
        game.render()
        hud.render()
    }

    /** Minimizing mid-run pauses like backgrounding on Android does (the pause card). */
    override fun pause() {
        game.pause()
        if (!session.isOver && session.runStarted) Stage.paused = true
    }

    override fun resume() = game.resume()

    override fun dispose() {
        game.dispose()
        hud.dispose()
    }
}

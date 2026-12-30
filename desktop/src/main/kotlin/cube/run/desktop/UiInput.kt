package cube.run.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import cube.run.core.Stage

/**
 * The mouse router, first in the input multiplexer. UI screens own the
 * pointer whenever the game is not running, and during a run the HUD
 * widgets (pause chip, BOOST) eat their clicks before the GL surface
 * sees them — the desktop sibling of Android's overlay views. A press
 * that lands on a widget never reaches the game's touch decoder.
 */
class UiInput(private val host: DesktopGame) : InputAdapter() {

    private var uiPress = false

    private fun yUp(y: Int) = (Gdx.graphics.height - y).toFloat()

    override fun mouseMoved(x: Int, y: Int): Boolean {
        host.ui.moved(x.toFloat(), yUp(y))
        return false
    }

    override fun touchDown(x: Int, y: Int, pointer: Int, button: Int): Boolean {
        if (pointer != 0) return false
        Stage.userInteraction(true)
        val overUi = host.state != GameState.RUN || host.ui.hitAt(x.toFloat(), yUp(y)) != null
        if (!overUi) return false // the game decodes this press (tap / drag)
        uiPress = true
        host.ui.touchedDown(x.toFloat(), yUp(y), button)
        return true
    }

    override fun touchUp(x: Int, y: Int, pointer: Int, button: Int): Boolean {
        if (pointer != 0) return false
        Stage.userInteraction(false)
        if (uiPress || host.state != GameState.RUN) {
            uiPress = false
            host.ui.touchedUp(x.toFloat(), yUp(y), button)
            return true
        }
        return false // the running game handles the release
    }

    override fun touchDragged(x: Int, y: Int, pointer: Int): Boolean {
        if (pointer != 0) return false
        host.ui.moved(x.toFloat(), yUp(y))
        if (host.state != GameState.RUN) return true // screens swallow drags
        if (uiPress) return true // a press a widget owns stays with it
        return !DesktopSettings.mouseDrag // else: the game turns drags into swipes
    }

    override fun scrolled(amountX: Float, amountY: Float): Boolean {
        return host.uiScrolled(amountY)
    }
}

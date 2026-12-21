package cube.run.desktop

import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import cube.run.core.PhysicalAction
import cube.run.core.Stage
import cube.run.game.CubeRun

/**
 * Keyboard steering, mapping 1:1 onto the touch swipes — the same table the
 * Android keypad support uses (`PhysicalInput`):
 *
 *   ← / A   swipe left   — move one lane left
 *   → / D   swipe right  — move one lane right
 *   ↑ / W   swipe up     — jump
 *   ↓ / S   swipe down   — roll on the ground, slam mid-air
 *   ⏎ / space  tap       — start the run; double-tap pops a bubble shield
 *   P / Esc   pause (and back)
 *   B         boost (the BOOST button)
 *   R         restart (desktop convenience: works from the results screen and mid-run)
 *
 * Mouse dragging already produces swipes through the game's `TouchInput`, so
 * flick gestures work unchanged; a click is a tap.
 */
class DesktopKeys(private val game: CubeRun, private val session: DesktopSession) : InputAdapter() {

    private val pressed = HashSet<Int>()

    private fun action(keycode: Int): PhysicalAction? = when (keycode) {
        Input.Keys.LEFT, Input.Keys.A -> PhysicalAction.LEFT
        Input.Keys.RIGHT, Input.Keys.D -> PhysicalAction.RIGHT
        Input.Keys.UP, Input.Keys.W -> PhysicalAction.UP
        Input.Keys.DOWN, Input.Keys.S -> PhysicalAction.DOWN
        Input.Keys.CENTER, Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE -> PhysicalAction.CONFIRM
        Input.Keys.ESCAPE -> PhysicalAction.BACK
        Input.Keys.P -> PhysicalAction.PAUSE
        Input.Keys.B -> PhysicalAction.BOOST
        else -> null
    }

    override fun keyDown(keycode: Int): Boolean {
        // Held-key auto-repeat must not flick the cube: one press, one move
        // (the Android decoder's `repeatCount == 0` rule).
        if (!pressed.add(keycode)) return true
        if (keycode == Input.Keys.R) { Stage.userInteraction(); restart(); return true }
        val a = action(keycode) ?: return false
        Stage.userInteraction()
        return route(a)
    }

    override fun keyUp(keycode: Int): Boolean {
        pressed.remove(keycode)
        return false
    }

    /**
     * The desktop's stand-in for the HUD's key routing: pause, boost and the
     * run-over restart are handled here, everything else goes to the game's
     * guarded actions — exactly where touch input lands too.
     */
    private fun route(a: PhysicalAction): Boolean {
        if (session.isOver) {
            if (a == PhysicalAction.CONFIRM || a == PhysicalAction.BACK) restart()
            return true
        }
        if (a == PhysicalAction.PAUSE || a == PhysicalAction.BACK) {
            Stage.paused = !Stage.paused
            return true
        }
        if (a == PhysicalAction.BOOST) {
            Stage.boostRequests.incrementAndGet()
            return true
        }
        game.onPhysicalAction(a)
        return true
    }

    /** Like the pause card's restart: reset the session, relaunch the run on the GL thread. */
    private fun restart() {
        session.resetRun()
        game.restartRun()
    }
}

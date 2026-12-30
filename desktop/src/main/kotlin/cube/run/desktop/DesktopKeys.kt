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
 *   ⏎ / space  tap       — pop a bubble shield
 *   P / Esc  pause (and back, like the Android back key)
 *   B        boost (the BOOST button)
 *   R        restart (desktop convenience, mid-run and from the results)
 *
 * Outside a run the keys go to the active screen (focus + buttons), so the
 * whole app — menus, pause, results, settings — is keyboard-driven too.
 * Mouse dragging produces swipes through the game's `TouchInput` unless
 * the desktop mouse-drag switch turns it off.
 */
class DesktopKeys(private val host: DesktopGame) : InputAdapter() {

    private val pressed = HashSet<Int>()

    private fun swipe(keycode: Int): PhysicalAction? = when (keycode) {
        Input.Keys.LEFT, Input.Keys.A -> PhysicalAction.LEFT
        Input.Keys.RIGHT, Input.Keys.D -> PhysicalAction.RIGHT
        Input.Keys.UP, Input.Keys.W -> PhysicalAction.UP
        Input.Keys.DOWN, Input.Keys.S -> PhysicalAction.DOWN
        else -> null
    }

    override fun keyDown(keycode: Int): Boolean {
        // Held-key auto-repeat must not flick the cube: one press, one move
        // (the Android decoder's `repeatCount == 0` rule).
        if (!pressed.add(keycode)) return true
        Stage.userInteraction()
        if (host.state == GameState.RUN) return runKey(keycode)
        return host.uiKeyDown(keycode)
    }

    private fun runKey(keycode: Int): Boolean {
        swipe(keycode)?.let {
            host.game.onPhysicalAction(it)
            return true
        }
        when (keycode) {
            Input.Keys.CENTER, Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER, Input.Keys.SPACE -> {
                host.game.onPhysicalAction(PhysicalAction.CONFIRM)
                return true
            }
            Input.Keys.P, Input.Keys.ESCAPE -> {
                host.openPause()
                return true
            }
            Input.Keys.B -> {
                Stage.boostRequests.incrementAndGet()
                return true
            }
            Input.Keys.R -> {
                host.restartRun()
                return true
            }
            else -> return false
        }
    }

    override fun keyUp(keycode: Int): Boolean {
        pressed.remove(keycode)
        return false
    }
}

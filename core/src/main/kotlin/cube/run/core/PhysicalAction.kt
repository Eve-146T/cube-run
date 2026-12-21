package cube.run.core

import cube.run.core.gfx.TouchInput

/**
 * A discrete action from a keyboard or gamepad. [swipe] maps the action 1:1
 * onto the equivalent touch swipe ([TouchInput.LEFT] / [RIGHT] / [UP] / [DOWN]),
 * so a physical key drives exactly the same move a flick does.
 */
enum class PhysicalAction(val swipe: Int? = null) {
    LEFT(TouchInput.LEFT), RIGHT(TouchInput.RIGHT), UP(TouchInput.UP), DOWN(TouchInput.DOWN),
    CONFIRM, BACK, PAUSE, BOOST,
}

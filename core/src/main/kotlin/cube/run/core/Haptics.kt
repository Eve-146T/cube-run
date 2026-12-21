package cube.run.core

import cube.run.core.platform.HapticsDriver
import cube.run.data.Settings

/**
 * Haptic feedback shared by every game. The platform driver owns the hardware:
 * Android keeps its worker thread and effect coalescing, a desktop without a
 * rumble simply runs without one.
 *
 * tick   – subtle, for rapid repeated events (movement, counting)
 * click  – standard, for taps/placements
 * heavy  – impactful, for smashes/landings
 * success/fail – game-over flourishes
 * buzz   – custom one-shot
 */
object Haptics {
    @Volatile private var driver: HapticsDriver? = null

    fun init(driver: HapticsDriver) { this.driver = driver }

    fun tick() = submit { it.tick() }
    fun click() = submit { it.click() }
    fun heavy() = submit { it.heavy() }
    fun success() = submit { it.success() }
    fun fail() = submit { it.fail() }

    fun buzz(ms: Int, amp: Int = 200) {
        if (!Settings.hapticsEnabled) return
        submit { it.buzz(ms, amp) }
    }

    private fun submit(effect: (HapticsDriver) -> Unit) {
        if (!Settings.hapticsEnabled) return
        driver?.let(effect)
    }
}

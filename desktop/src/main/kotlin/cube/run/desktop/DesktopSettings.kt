package cube.run.desktop

import cube.run.core.platform.KeyValueStores

/**
 * Desktop-only preferences, persisted through the same file-store surface
 * the core uses (a `desktop` store next to `settings`/`progress`), so the
 * mouse-drag toggle survives restarts exactly like the Android options.
 */
object DesktopSettings {
    private const val KEY_MOUSE_DRAG = "mouse_drag"

    /** Whether mouse dragging emulates swipes during a run (the touch fallback). */
    var mouseDrag = true
        private set

    private var stores: KeyValueStores? = null

    fun init(stores: KeyValueStores) {
        this.stores = stores
        mouseDrag = stores.open("desktop").boolean(KEY_MOUSE_DRAG, true)
    }

    fun setMouseDrag(on: Boolean) {
        if (mouseDrag == on) return
        mouseDrag = on
        stores?.open("desktop")?.edit()?.putBoolean(KEY_MOUSE_DRAG, on)?.apply()
    }
}

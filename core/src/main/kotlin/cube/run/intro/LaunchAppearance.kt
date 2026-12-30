package cube.run.intro

import cube.run.core.platform.KeyValueStores
import cube.run.data.Progress
import cube.run.data.Skins
import cube.run.data.Worlds
import kotlin.math.sin

/** The palette the launcher can render before our process starts, saved when a cube is equipped. */
class LaunchAppearance(val skin: Skins.Skin, val worldHue: Float) {
    fun color(seconds: Float, shell: Boolean): Int = hsvToArgb(
        ((skin.hueAt(seconds, worldHue)%360f)+360f)%360f,
        skin.sat*(if (shell) .9f else 1f), if (shell) 1f else skin.valueAt(seconds))

    fun shellOpacity(seconds: Float): Float = ((.22f+.08f*sin(seconds*6f))*skin.glow).coerceAtMost(.75f)*
        (if (skin.opacity < 1f) .35f else 1f)

    companion object {
        val ROSE = LaunchAppearance(Skins.Skin(-1, "Launch", 0, Skins.FIXED, hue = 329.33333f, sat = .45f), 0f)

        fun saved(stores: KeyValueStores): LaunchAppearance {
            val saved = stores.open("launch_appearance")
            val id = saved.int("skin", -1)
            return if (id < 0) ROSE else LaunchAppearance(Skins.get(id), Worlds.get(saved.int("world", 0)).hue)
        }
    }
}

/** HSV (hue 0..360, saturation/value 0..1) to an opaque ARGB int, like Android's Color.HSVToColor. */
private fun hsvToArgb(h: Float, s: Float, v: Float): Int {
    val i = (h / 60f).toInt() % 6
    val f = h / 60f - (h / 60f).toInt()
    val p = v * (1 - s)
    val q = v * (1 - f * s)
    val t = v * (1 - (1 - f) * s)
    val (r, g, b) = when (i) {
        0 -> Triple(v, t, p)
        1 -> Triple(q, v, p)
        2 -> Triple(p, v, t)
        3 -> Triple(p, q, v)
        4 -> Triple(t, p, v)
        else -> Triple(v, p, q)
    }
    fun c(x: Float) = (x * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
}

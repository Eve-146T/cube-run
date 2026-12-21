package cube.run.intro

import android.app.Activity
import android.content.Context
import android.os.Build
import cube.run.data.Progress
import cube.run.data.Skins
import cube.run.data.Worlds

/**
 * The platform persists the theme name for future cold starts; no launcher
 * aliases or extra library. (The Android 12+ splash-screen hand-off is host
 * code, so it lives here next to the launcher rather than in `core`.)
 */
fun rememberLaunchAppearance(activity: Activity, world: Int? = null) {
    if (Build.VERSION.SDK_INT < 31) return
    val saved = activity.getSharedPreferences("launch_appearance", Context.MODE_PRIVATE)
    val worldId = Worlds.get(world ?: saved.getInt("world", 0)).id
    val skinId = Skins.get(Progress.skin).id
    val style = if (skinId == 0 && worldId > 0) LaunchThemes.worlds[worldId-1] else LaunchThemes.skins[skinId]
    activity.splashScreen.setSplashScreenTheme(style)
    saved.edit().putInt("skin", skinId).putInt("world", worldId).apply()
}

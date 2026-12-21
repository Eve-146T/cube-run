package cube.run

import android.app.Application
import cube.run.core.BuildFlags
import cube.run.core.CrashNotes
import cube.run.core.Haptics
import cube.run.core.LaunchTrace
import cube.run.core.SoundFx
import cube.run.data.Progress
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.platform.AndroidHapticsDriver
import cube.run.platform.AndroidStores
import cube.run.platform.SoundPoolSink

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // The crash screen's process shows a report and nothing else.
        if (cube.run.crash.CrashCatcher.inCrashProcess) return
        cube.run.crash.CrashCatcher.install(this)
        // The core module is platform-neutral: feed it this build's flags and
        // wire its service hooks to the Android implementations.
        BuildFlags.debug = BuildConfig.DEBUG
        BuildFlags.jackpotTestWorld = BuildConfig.JACKPOT_TEST_WORLD
        BuildFlags.performanceTest = BuildConfig.PERFORMANCE_TEST
        CrashNotes.sink = { key, value -> cube.run.crash.CrashCatcher.note(key, value) }
        val stores = AndroidStores(this)
        LaunchTrace.mark("app start")
        Scores.init(stores)
        Settings.init(stores)
        Progress.init(stores)
        Haptics.init(AndroidHapticsDriver(this))
        SoundFx.init(SoundPoolSink(), cacheDir)
        LaunchTrace.mark("app ready")
    }
}

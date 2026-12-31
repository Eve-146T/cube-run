package cube.run

import android.app.Application
import cube.run.core.Haptics
import cube.run.data.Progress
import cube.run.data.Scores
import cube.run.data.Settings
import cube.run.core.SoundFx

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // The crash screen's process shows a report and nothing else.
        if (cube.run.crash.CrashCatcher.inCrashProcess) return
        cube.run.crash.CrashCatcher.install(this)
        cube.run.core.LaunchTrace.mark("app start")
        Scores.init(this)
        Settings.init(this)
        Progress.init(this)
        cube.run.data.RunVault.init(this)
        cube.run.data.Stats.init(this)
        // A run the app was killed in still counts towards your best, even if it is never continued.
        cube.run.data.RunVault.pending?.let { if (!it.bool("zen")) Scores.submit("cuberun", it.score) }
        Haptics.init(this)
        SoundFx.init(this)
        cube.run.core.LaunchTrace.mark("app ready")
    }
}

package cube.run.core

/**
 * Build-type flags. The Android host copies these from its generated
 * `BuildConfig` at process start; other platforms set them before the game
 * starts. Defaults are release values.
 */
object BuildFlags {
    @Volatile var debug: Boolean = false
    @Volatile var jackpotTestWorld: Boolean = false
    @Volatile var performanceTest: Boolean = false
}

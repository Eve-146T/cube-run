package cube.run.core

/** Debug-only timestamps for cold-launch work; never delays or gates rendering. */
object LaunchTrace {
    private val start = System.nanoTime()
    fun mark(stage: String) {
        if (BuildFlags.debug) println("CUBE_START ${(System.nanoTime()-start)/1_000_000}ms $stage")
    }
}

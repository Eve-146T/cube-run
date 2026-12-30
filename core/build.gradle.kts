plugins {
    id("org.jetbrains.kotlin.jvm")
}

val gdxVersion = "1.13.1"

kotlin { jvmToolchain(17) }

dependencies {
    // The run's automated pilot: pure decision logic the game drives from the GL thread.
    api(project(":bot"))
    api("com.badlogicgames.gdx:gdx:$gdxVersion")
    testImplementation("junit:junit:4.13.2")
}

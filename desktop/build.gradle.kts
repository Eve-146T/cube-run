plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

val gdxVersion = "1.13.1"

kotlin { jvmToolchain(17) }

application {
    mainClass.set("cube.run.desktop.DesktopLauncherKt")
}

dependencies {
    implementation(project(":core"))
    implementation("com.badlogicgames.gdx:gdx-backend-lwjgl3:$gdxVersion")
    runtimeOnly("com.badlogicgames.gdx:gdx-platform:$gdxVersion:natives-desktop")
}

// `./gradlew desktop:run` — plays from the checkout as-is (no assets to stage:
// the world, sounds and samples are all procedural).
tasks.named<JavaExec>("run") {
    mainClass.set("cube.run.desktop.DesktopLauncherKt")
}

// `./gradlew desktop:dist` — one runnable jar with the LWJGL natives inside.
val dist = tasks.register<Jar>("dist") {
    dependsOn(configurations.runtimeClasspath)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest { attributes["Main-Class"] = "cube.run.desktop.DesktopLauncherKt" }
    from(sourceSets.main.get().output)
    from({ configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
    }
}
tasks.named("build") { dependsOn(dist) }


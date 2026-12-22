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
    implementation("com.badlogicgames.gdx:gdx-freetype:$gdxVersion")
    runtimeOnly("com.badlogicgames.gdx:gdx-platform:$gdxVersion:natives-desktop")
    runtimeOnly("com.badlogicgames.gdx:gdx-freetype-platform:$gdxVersion:natives-desktop")
}

// The bundled display font is copied from the Android assets at build time
// (one source of truth; the UI loads it off the classpath as fonts/Fredoka.ttf).
sourceSets.main { resources.srcDir(layout.buildDirectory.dir("generated-resources")) }
val copySharedFont = tasks.register<Copy>("copySharedFont") {
    from(project(":app").layout.projectDirectory.file("src/main/assets/fonts/Fredoka.ttf"))
    into(layout.buildDirectory.dir("generated-resources/fonts"))
}
tasks.named("processResources") { dependsOn(copySharedFont) }

// `./gradlew desktop:run` — plays from the checkout as-is (no assets to stage:
// the world, sounds and samples are all procedural).
tasks.named<JavaExec>("run") {
    mainClass.set("cube.run.desktop.DesktopLauncherKt")
    dependsOn("processResources")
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


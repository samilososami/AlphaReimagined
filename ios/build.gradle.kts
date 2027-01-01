plugins {
    kotlin("multiplatform") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}
/** Mete el cuerpo de cada función marcada con @Synchronized dentro de synchronized(this) { … }. */
fun lock(s: String): String {
    val o = StringBuilder(s); var from = 0
    while (true) {
        val a = o.indexOf("@Synchronized", from); if (a < 0) break; val b = o.indexOf("{", a); var n = 0; var i = b
        while (true) { when (o[i]) { '{' -> n++; '}' -> n-- }; if (n == 0) break; i++ }
        o.insert(i, "}"); o.insert(b + 1, " synchronized(this) {"); o.delete(a, a + 13); from = b
    }
    return o.toString()
}
/** Los textos son los mismos, salvo el nombre del sistema y el modo USB: un iPhone habla con la cámara en MTP, no como disco. */
fun words(s: String) = s.replace(Regex("\\bAndroid\\b"), "iOS").replace("Mass Storage", "MTP").replace("Almac.masivo", "MTP").replace("QR, NFC ", "QR ")
/** El código de la app de Android, tal cual. Lo que toca piezas que en iPhone no existen se queda fuera y tiene su propia versión en src/. */
val mirror = tasks.register<Sync>("espejo") {
    val (no, yes) = file("compartido.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.partition { it.startsWith("!") }
    inputs.file("compartido.txt")
    from("../app/src/main/java") { include(yes.map { "app/alphareimagined/$it" }); exclude(no.map { "app/alphareimagined/${it.drop(1)}" }) }
    into(layout.buildDirectory.dir("espejo"))
    // En Kotlin/Native no hay @Synchronized: la función entera va dentro de un cerrojo.
    doLast { destinationDir.walk().filter { it.extension == "kt" }.forEach { f -> val t = f.readText(); val n = (if ("@Synchronized" in t) lock(t) else t).let { if (f.name.startsWith("Words") || f.name == "Hub.kt") words(it) else it }; if (n != t) f.writeText(n) } }
}
tasks.withType<AbstractTestTask>().configureEach { testLogging { events("passed", "failed"); showExceptions = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
kotlin {
    iosArm64(); iosSimulatorArm64()
    compilerOptions { freeCompilerArgs.addAll("-Xallow-kotlin-package", "-opt-in=kotlinx.cinterop.ExperimentalForeignApi,kotlinx.cinterop.BetaInteropApi,kotlin.experimental.ExperimentalNativeApi") }
    sourceSets.iosMain { kotlin.srcDir(mirror) }
    sourceSets.iosTest.dependencies { implementation(kotlin("test")) }
    sourceSets.iosMain.dependencies {
        // Lo que ve Swift está en kit/, que necesita dos de estas.
        implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
        implementation("org.jetbrains.compose.material3:material3:1.13.0")
        implementation("org.jetbrains.compose.ui:ui:1.13.0")
        implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
        implementation("androidx.sqlite:sqlite-bundled:2.7.1")
    }
}

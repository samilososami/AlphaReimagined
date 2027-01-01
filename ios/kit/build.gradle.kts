plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}
/** Lo único que ve Swift. Toda la app va dentro, pero sin enseñarle cada clase. */
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { it.binaries.framework { baseName = "AlphaKit"; isStatic = true } }
    compilerOptions { freeCompilerArgs.addAll("-opt-in=kotlinx.cinterop.ExperimentalForeignApi") }
    sourceSets.iosMain.dependencies { implementation(project(":")); implementation("org.jetbrains.compose.ui:ui:1.13.0"); implementation("org.jetbrains.compose.runtime:runtime:1.13.0") }
}

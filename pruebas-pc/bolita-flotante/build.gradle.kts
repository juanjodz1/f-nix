import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins {
    kotlin("jvm") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
}
kotlin { jvmToolchain(21) }
dependencies { implementation(compose.desktop.currentOs) }
compose.desktop {
    application {
        mainClass = "BolitaKt"
        nativeDistributions { targetFormats(TargetFormat.Deb); packageName = "bolita-flotante"; packageVersion = "1.0.0" }
    }
}

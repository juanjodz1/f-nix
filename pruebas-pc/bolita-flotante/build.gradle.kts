import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins {
    kotlin("jvm") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("org.jetbrains.compose") version "1.13.0"
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation(compose.desktop.currentOs)
    // Para pedirle a GNOME (vía X11) que muestre la bolita en todos los escritorios.
    implementation("net.java.dev.jna:jna-platform:5.19.1")
}
compose.desktop {
    application {
        mainClass = "BolitaKt"
        // Dibujo sin OpenGL: con OpenGL la prueba se cerraba (SIGABRT) en tarjetas NVIDIA.
        jvmArgs += listOf("-Dskiko.renderApi=SOFTWARE_FAST")
        nativeDistributions { targetFormats(TargetFormat.Deb); packageName = "bolita-flotante"; packageVersion = "1.0.0" }
    }
}

// Fénix para PC (Linux/GNOME). Ejecutar: fish pc/fenix.fish  (o ./gradlew :pc:run)
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":nucleo"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    // Para pedirle a GNOME (vía X11) que muestre la bolita en todos los escritorios.
    implementation(libs.jna.platform)
    implementation(libs.vosk.jvm)
    // Para pedirle a GNOME la foto de la pantalla (portal org.freedesktop.portal.Screenshot).
    implementation(libs.dbus.java.core)
    implementation(libs.dbus.java.unixsocket)
    // dbus-java escribe avisos por slf4j; sin esto, salen tres líneas de «No SLF4J providers».
    runtimeOnly(libs.slf4j.nop)
    // Leer resultados de búsqueda y el texto de las páginas (etapa 4).
    implementation(libs.jsoup)
    // Enviar correo por el SMTP de Gmail (etapa 7).
    implementation(libs.angus.mail)
    // Navegador manejado por Claude: SDK oficial de Anthropic y Playwright para Chromium.
    implementation(libs.anthropic.java)
    implementation(libs.playwright)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // Servidor de correo de mentira para probar el envío sin internet.
    testImplementation(libs.greenmail)
}

compose.desktop {
    application {
        mainClass = "com.fenixasistente.pc.MainKt"
        // Dibujo sin OpenGL: con OpenGL la JVM se cierra (SIGABRT) en la NVIDIA de Juan.
        // jna.encoding: sin LANG en UTF-8, JNA pasaría «fénix» a Vosk en ASCII y nunca reconocería la frase.
        jvmArgs += listOf("-Dskiko.renderApi=SOFTWARE_FAST", "-Dfenix.repo=${rootDir}", "-Djna.encoding=UTF-8")
    }
}

tasks.withType<Test>().configureEach {
    jvmArgs("-Djna.encoding=UTF-8")
    // Las pruebas de archivos usan nombres con ñ y emojis: sin un idioma UTF-8, Java no los puede crear.
    if (!(System.getenv("LC_ALL") ?: System.getenv("LANG") ?: "").contains("UTF-8", ignoreCase = true)) {
        environment("LC_ALL", "C.UTF-8")
    }
}

// Prueba suelta de la foto de pantalla por el portal de GNOME (etapa 3).
tasks.register<JavaExec>("probarControl") {
    group = "fenix"
    description = "Pide el permiso de GNOME y mueve el ratón al centro y a (100, 100)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.fenixasistente.pc.escritorio.ProbarControlKt")
}

tasks.register<JavaExec>("probarCaptura") {
    group = "fenix"
    description = "Toma una foto de la pantalla por el portal de GNOME y la deja en /tmp/fenix-captura.png"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.fenixasistente.pc.pantalla.ProbarCapturaKt")
}

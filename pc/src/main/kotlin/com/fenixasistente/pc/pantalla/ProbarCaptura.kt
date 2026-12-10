package com.fenixasistente.pc.pantalla

import kotlinx.coroutines.runBlocking
import java.io.File
import javax.imageio.ImageIO
import kotlin.system.exitProcess

/**
 * Prueba suelta de la foto de pantalla, sin abrir Fénix: `./gradlew :pc:probarCaptura`.
 * Deja la foto (ya achicada, como la vería el modelo) en /tmp/fenix-captura.png.
 */
fun main() {
    val inicio = System.currentTimeMillis()
    val r = runBlocking { CapturaPortal(BusPortalReal::abrir).capturar() }
    val segundos = "%.1f".format((System.currentTimeMillis() - inicio) / 1000.0)
    when (r) {
        is ResultadoCaptura.Ok -> {
            val original = ImageIO.read(r.png.inputStream())
            val chica = achicar(r.png)
            val destino = File("/tmp/fenix-captura.png").apply { writeBytes(chica) }
            val c = ImageIO.read(chica.inputStream())
            println("Listo en $segundos s: foto de ${original.width}×${original.height}, achicada a ${c.width}×${c.height}.")
            println("Puedes verla en ${destino.path}")
        }
        ResultadoCaptura.Negada -> println("GNOME no dio permiso (a los $segundos s). Para que vuelva a preguntar: fish ~/f-nix/pc/permitir-pantalla.fish")
        is ResultadoCaptura.Fallo -> println("No pude: ${r.mensaje} (a los $segundos s).")
    }
    // La conexión a D-Bus deja hilos vivos: sin esto el programa no termina.
    exitProcess(0)
}

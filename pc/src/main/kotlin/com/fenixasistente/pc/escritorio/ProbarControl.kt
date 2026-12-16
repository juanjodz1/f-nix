package com.fenixasistente.pc.escritorio

import com.fenixasistente.pc.sistema.Rutas
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.awt.GraphicsEnvironment
import java.io.File
import kotlin.system.exitProcess

/**
 * Prueba suelta del control del ratón, sin abrir Fénix: `./gradlew :pc:probarControl`.
 * Pide el permiso de GNOME, lleva el ratón al centro de la pantalla, espera un segundo y lo lleva a (100, 100).
 */
fun main() {
    val r = runBlocking {
        val p = PortalEscritorio({ BusEscritorioReal() }, File(Rutas.datos, "escritorio-permiso"))
        val a = p.abrir()
        if (a == AperturaControl.Lista) {
            val b = runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds }.getOrNull()
            p.mover((b?.width ?: 1366) / 2.0, (b?.height ?: 768) / 2.0)
            delay(1000)
            p.mover(100.0, 100.0)
            delay(300)
            p.cerrar()
        }
        a
    }
    when (r) {
        AperturaControl.Lista -> println("Listo: el ratón fue al centro y luego arriba a la izquierda. Si GNOME no preguntó, recordó el permiso.")
        AperturaControl.Negada -> println("GNOME no dio permiso.")
        is AperturaControl.Fallo -> println("No pude: ${r.mensaje}")
    }
    exitProcess(0)
}

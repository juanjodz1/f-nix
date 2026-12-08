package com.fenixasistente.app.bienvenida

import com.fenixasistente.app.asistente.limpiarNombre

/** Los pasos de la bienvenida, en orden. LISTO no es una pantalla: guarda y lleva al chat. */
enum class PasoBienvenida { NOMBRE, CEREBRO, VOZ, BOLITA, BATERIA, LISTO }

fun siguiente(paso: PasoBienvenida): PasoBienvenida =
    PasoBienvenida.entries.getOrElse(paso.ordinal + 1) { PasoBienvenida.LISTO }

/** Solo el nombre es obligatorio; lo demás se puede dejar «para más tarde». */
fun puedeAvanzar(paso: PasoBienvenida, nombre: String): Boolean =
    paso != PasoBienvenida.NOMBRE || limpiarNombre(nombre).isNotEmpty()

/** Aviso destacado que exige Google Play antes de usar el micrófono en segundo plano. Texto fijo. */
const val AVISO_MICROFONO =
    "Fénix escuchará el micrófono en segundo plano solo para reconocer “Fénix, despierta”. El audio no sale del teléfono."

/** Qué hacer al tocar el interruptor «Despertar con la voz». */
enum class PasoActivar { DESACTIVAR, FALTA_DETECTOR, MOSTRAR_AVISO }

/**
 * Encender la escucha en segundo plano pasa SIEMPRE por el aviso destacado ([AVISO_MICROFONO]), aunque el permiso
 * ya esté concedido (política de Google Play). Sin detector no se piden permisos que aún no sirven.
 */
fun alCambiarDespertar(encender: Boolean, detectorListo: Boolean): PasoActivar = when {
    !encender -> PasoActivar.DESACTIVAR
    !detectorListo -> PasoActivar.FALTA_DETECTOR
    else -> PasoActivar.MOSTRAR_AVISO
}

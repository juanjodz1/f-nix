package com.fenixasistente.pc.sistema

import kotlinx.coroutines.delay

/**
 * Espera a que Fénix esté libre: primero [primeraEsperaMs] (para que empiece a decir lo que tenga pendiente) y luego,
 * cada [pausaMs], mira [libre] hasta que sea true. Sirve para no reiniciar a mitad de una respuesta.
 */
suspend fun esperarLibre(libre: () -> Boolean, primeraEsperaMs: Long = 1_500, pausaMs: Long = 500) {
    delay(primeraEsperaMs)
    while (!libre()) delay(pausaMs)
}

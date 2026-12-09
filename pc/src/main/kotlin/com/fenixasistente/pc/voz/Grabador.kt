package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.FuenteAudio
import com.fenixasistente.app.activacion.PuertaSonido

sealed interface Grabacion {
    class Frase(val muestras: ShortArray) : Grabacion
    data object Silencio : Grabacion
    data object Fallo : Grabacion
}

private const val TROZO = 480          // 30 ms a 16 kHz
private const val MS_TROZO = 30

/**
 * Graba una frase: espera a que alguien hable (hasta [maxSilencioMs]) y corta tras [finSilencioMs] de silencio o al
 * llegar a [maxMs]. El ruido de fondo empieza fijo en -60 dB para no tomar como fondo una voz que empieza en el acto.
 */
suspend fun grabarFrase(
    fuente: FuenteAudio,
    maxSilencioMs: Long,
    finSilencioMs: Long = 900,
    maxMs: Long = 15_000,
): Grabacion {
    val puerta = PuertaSonido(colaMs = finSilencioMs.toInt(), muestrasPorTrozo = TROZO, ruidoInicialDb = -60f)
    val buf = ShortArray(TROZO)
    val trozos = mutableListOf<ShortArray>()
    var esperado = 0L
    var grabado = 0L
    var empezo = false
    var pendiente = ShortArray(0)
    while (true) {
        val n = fuente.leer(buf)
        if (n < 0) return if (empezo) frase(trozos) else Grabacion.Fallo
        if (n == 0) continue
        // Junta en trozos exactos de 30 ms para la puerta.
        pendiente += buf.copyOf(n)
        while (pendiente.size >= TROZO) {
            val t = pendiente.copyOf(TROZO)
            pendiente = pendiente.copyOfRange(TROZO, pendiente.size)
            val salida = puerta.procesar(t)
            if (!empezo) {
                if (puerta.abierta) empezo = true
                else {
                    esperado += MS_TROZO
                    if (esperado >= maxSilencioMs) return Grabacion.Silencio
                }
            }
            if (empezo) {
                trozos += salida
                grabado += MS_TROZO
                if (!puerta.abierta || grabado >= maxMs) return frase(trozos)
            }
        }
    }
}

private fun frase(trozos: List<ShortArray>): Grabacion {
    val total = ShortArray(trozos.sumOf { it.size })
    var i = 0
    for (t in trozos) { t.copyInto(total, i); i += t.size }
    return Grabacion.Frase(total)
}

package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.FuenteAudio
import com.fenixasistente.app.activacion.PuertaSonido
import com.fenixasistente.app.activacion.nivelDb

sealed interface Grabacion {
    class Frase(val muestras: ShortArray) : Grabacion
    data object Silencio : Grabacion
    data object Fallo : Grabacion
}

private const val TROZO = 480          // 30 ms a 16 kHz
private const val MS_TROZO = 30

private const val MARGEN_DB = 10f
private const val PISO_MINIMO_DB = -60f
/** Más fuerte que esto es voz aunque no se conozca aún el fondo (voz al micrófono ≈ -30…-15 dB; ventilador ≈ -45). */
private const val VOZ_SEGURA_DB = -35f

/**
 * Graba una frase: espera a que alguien hable (hasta [maxSilencioMs]) y corta tras [finSilencioMs] de silencio o al
 * llegar a [maxMs]. El ruido de fondo empieza fijo en -60 dB para no tomar como fondo una voz que empieza en el acto.
 *
 * En un cuarto con ventilador (o la tarjeta gráfica trabajando) el ruido pasa de esos -60 dB y abre la puerta en el
 * acto. Por eso, mientras graba, el fondo real es el trozo más bajo oído hasta ahora: corta cuando lleva
 * [finSilencioMs] sin nada por encima de ese fondo, y si nada lo superó, era solo ruido: se descarta y sigue esperando.
 */
suspend fun grabarFrase(
    fuente: FuenteAudio,
    maxSilencioMs: Long,
    finSilencioMs: Long = 900,
    maxMs: Long = 15_000,
): Grabacion {
    var puerta = PuertaSonido(colaMs = finSilencioMs.toInt(), muestrasPorTrozo = TROZO, ruidoInicialDb = PISO_MINIMO_DB)
    var fondo = Float.MAX_VALUE        // el trozo más bajo oído
    var calladoMs = 0L                 // seguidos sin nada por encima del fondo
    var maxNivel = -90f                // el trozo más fuerte de esta grabación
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
            val nivel = nivelDb(t)
            fondo = minOf(fondo, nivel)
            fun esVoz(n: Float) = n > VOZ_SEGURA_DB || n > maxOf(fondo, PISO_MINIMO_DB) + MARGEN_DB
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
                maxNivel = maxOf(maxNivel, nivel)
                if (esVoz(nivel)) calladoMs = 0 else calladoMs += MS_TROZO
                val fin = !puerta.abierta || calladoMs >= finSilencioMs || grabado >= maxMs
                // Se juzga con el fondo que se conoce al final: quien habla desde el primer trozo aún no lo sabía.
                if (fin && esVoz(maxNivel)) return frase(trozos)
                if (fin) {
                    // Solo ruido de fondo: no es una frase. La puerta aprende ese fondo y se sigue esperando.
                    esperado += grabado
                    if (esperado >= maxSilencioMs) return Grabacion.Silencio
                    puerta = PuertaSonido(colaMs = finSilencioMs.toInt(), muestrasPorTrozo = TROZO, ruidoInicialDb = maxOf(fondo, PISO_MINIMO_DB))
                    empezo = false; trozos.clear(); grabado = 0; calladoMs = 0; maxNivel = -90f
                }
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

package com.fenixasistente.app.activacion

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Deja pasar el audio al detector solo cuando hay sonido por encima del ruido de fondo: con la mesa en silencio
 * el detector casi no trabaja (ahorra batería).
 *
 * - Se abre cuando un trozo supera el ruido de fondo en [margenDb]; entrega también los [previoMs] anteriores
 *   para no cortar el principio de «Oye».
 * - Se cierra tras [colaMs] seguidos sin sonido por encima del margen.
 * - El ruido de fondo empieza en [ruidoInicialDb] o, si es null, en el nivel del primer trozo; se aprende despacio
 *   mientras está cerrada. Si se queda abierta más de 10 s seguidos
 *   (TV, ventilador), el ruido de fondo sube 1 dB por segundo hasta que se cierra.
 */
class PuertaSonido(
    private val margenDb: Float = 10f,
    private val colaMs: Int = 1500,
    private val previoMs: Int = 300,
    private val muestrasPorTrozo: Int = 480,
    ruidoInicialDb: Float? = null,
) {
    private val msPorTrozo = muestrasPorTrozo * 1000 / 16_000
    private val trozosPrevios = previoMs / msPorTrozo
    private val trozosCola = colaMs / msPorTrozo
    private val trozosEstable = 10_000 / msPorTrozo
    private val subidaPorTrozo = msPorTrozo / 1000f   // 1 dB por segundo

    private val previos = ArrayDeque<ShortArray>()
    private var ruidoDb: Float? = ruidoInicialDb
    private var silenciosSeguidos = 0
    private var abiertaDesde = 0

    var abierta = false
        private set

    fun procesar(trozo: ShortArray): List<ShortArray> {
        val nivel = nivelDb(trozo)
        val ruido = ruidoDb ?: nivel.also { ruidoDb = it }
        val fuerte = nivel > ruido + margenDb

        if (!abierta) {
            if (!fuerte) {
                ruidoDb = ruido * 0.95f + nivel * 0.05f
                previos.addLast(trozo.copyOf())
                while (previos.size > trozosPrevios) previos.removeFirst()
                return emptyList()
            }
            abierta = true
            abiertaDesde = 0
            silenciosSeguidos = 0
            val salida = previos.toList() + trozo
            previos.clear()
            return salida
        }

        abiertaDesde++
        if (abiertaDesde > trozosEstable) ruidoDb = ruido + subidaPorTrozo
        silenciosSeguidos = if (fuerte) 0 else silenciosSeguidos + 1
        if (silenciosSeguidos >= trozosCola) abierta = false
        return listOf(trozo)
    }

    /** Volumen del trozo en dB respecto al máximo (0 dB); el silencio digital queda en -90. */
    private fun nivelDb(t: ShortArray): Float {
        var suma = 0.0
        for (m in t) suma += m.toDouble() * m
        val rms = sqrt(suma / max(1, t.size))
        return if (rms < 1.0) -90f else (20 * log10(rms / 32768.0)).toFloat().coerceAtLeast(-90f)
    }
}

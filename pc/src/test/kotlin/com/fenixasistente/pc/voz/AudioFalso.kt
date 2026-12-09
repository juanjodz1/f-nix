package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.FuenteAudio
import kotlin.math.PI
import kotlin.math.sin

/** Audio de prueba a 16 kHz: silencio, seno de 440 Hz y fin. */
fun silencio(segundos: Double) = ShortArray((segundos * 16_000).toInt())

fun seno(segundos: Double, amplitud: Int = 8000) =
    ShortArray((segundos * 16_000).toInt()) { (amplitud * sin(2 * PI * 440 * it / 16_000.0)).toInt().toShort() }

/** Entrega [audio] en trozos; al acabarse, [alFinal] (-1 = micrófono cerrado, o repite ceros si es 0). */
class FuenteFalsa(private val audio: ShortArray, private val alFinal: Int = -1, private val senoSinFin: Boolean = false) : FuenteAudio {
    private var pos = 0
    private var fase = 0
    override suspend fun leer(buffer: ShortArray): Int {
        if (pos >= audio.size) {
            if (senoSinFin) {
                for (i in buffer.indices) buffer[i] = (8000 * sin(2 * PI * 440 * (fase + i) / 16_000.0)).toInt().toShort()
                fase += buffer.size
                return buffer.size
            }
            if (alFinal == 0) { buffer.fill(0); return buffer.size }
            return -1
        }
        val n = minOf(buffer.size, audio.size - pos)
        audio.copyInto(buffer, 0, pos, pos + n)
        pos += n
        return n
    }
}

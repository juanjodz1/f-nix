package com.fenixasistente.pc.voz

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/** Un pitido corto (seno con subida y bajada de 10 ms, sin chasquido) a [muestreo] Hz. */
fun tono(hz: Int = 880, ms: Int = 150, muestreo: Int = 22_050): ShortArray {
    val n = muestreo * ms / 1000
    val rampa = muestreo / 100
    return ShortArray(n) { i ->
        val env = minOf(1.0, i.toDouble() / rampa, (n - 1 - i).toDouble() / rampa)
        (12_000 * env * sin(2 * PI * hz * i / muestreo)).toInt().toShort()
    }
}

/** Suena el pitido con `pw-play`. Si no se puede, no pasa nada: el tono no es vital. */
suspend fun sonarTono(muestras: ShortArray, reproductor: List<String> = PW_PLAY) {
    withContext(Dispatchers.IO) {
        runCatching {
            val p = ProcessBuilder(reproductor).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            p.outputStream.use { o ->
                val b = ByteArray(muestras.size * 2)
                for (i in muestras.indices) { b[2 * i] = muestras[i].toByte(); b[2 * i + 1] = (muestras[i].toInt() shr 8).toByte() }
                o.write(b)
            }
            p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
            p.destroy()
        }
    }
}

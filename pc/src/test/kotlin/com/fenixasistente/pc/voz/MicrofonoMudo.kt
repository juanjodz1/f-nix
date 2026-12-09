package com.fenixasistente.pc.voz

import com.fenixasistente.pc.sistema.CanalAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch

/**
 * Micrófono que abre pero nunca entrega audio (micrófono USB desconectado, nodo de PipeWire suspendido): la lectura
 * se queda bloqueada en un hilo, sin atender la cancelación, como la de `pw-record`. Solo `close()` la suelta.
 */
class CanalMudo : CanalAudio {
    private val cierre = CountDownLatch(1)
    val cerrado: Boolean get() = cierre.count == 0L
    /** Ya hay una lectura esperando datos. */
    @Volatile var leyendo = false
    override suspend fun leer(buffer: ShortArray): Int = withContext(Dispatchers.IO) { leyendo = true; cierre.await(); -1 }
    override fun close() = cierre.countDown()
}

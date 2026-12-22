package com.fenixasistente.pc.mejora

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Resultado de un proceso: código de salida (124 = se pasó del límite, 127 = no existe el programa). */
data class Fin(val codigo: Int, val salida: String)

interface Lanzador {
    /**
     * Corre [args] en [dir] con SOLO las variables de [entorno] (no hereda nada). Cada línea de salida
     * (stdout y stderr juntos) va a [alLinea] según llega; [Fin.salida] guarda las últimas 200 líneas.
     * Si la corrutina se cancela o se pasa de [limiteMs], mata el proceso y sus hijos.
     */
    suspend fun correr(
        args: List<String>, dir: File, entorno: Map<String, String>, limiteMs: Long,
        alLinea: (String) -> Unit = {},
    ): Fin
}

class LanzadorReal : Lanzador {
    override suspend fun correr(
        args: List<String>, dir: File, entorno: Map<String, String>, limiteMs: Long,
        alLinea: (String) -> Unit,
    ): Fin {
        val builder = ProcessBuilder(args).directory(dir).redirectErrorStream(true)
        builder.environment().clear()
        builder.environment().putAll(entorno)
        // Marca única: permite encontrar y matar a los huérfanos que sobreviven a su padre.
        val marca = UUID.randomUUID().toString()
        builder.environment()[VARIABLE_MARCA] = marca
        val proceso = try {
            builder.start()
        } catch (e: IOException) {
            return Fin(127, e.message ?: "no se pudo arrancar ${args.firstOrNull()}")
        }
        val ultimas = ArrayDeque<String>()
        // El lector va en su propio hilo demonio, fuera de la corrutina: si un huérfano sin marca
        // mantiene la tubería abierta, el hilo se abandona en vez de colgar a quien nos llama.
        val lectorFin = CompletableDeferred<Unit>()
        thread(isDaemon = true, name = "lanzador-lector") {
            try {
                proceso.inputStream.bufferedReader().useLines { lineas ->
                    for (linea in lineas) {
                        synchronized(ultimas) {
                            ultimas.addLast(linea)
                            if (ultimas.size > 200) ultimas.removeFirst()
                        }
                        alLinea(linea)
                    }
                }
            } catch (_: IOException) {
                // tubería cerrada al matar
            } finally {
                lectorFin.complete(Unit)
            }
        }
        var terminado = false
        try {
            val codigo = try {
                withTimeoutOrNull(limiteMs) {
                    lectorFin.await()
                    // waitFor() a secas no se puede interrumpir: un proceso que cerró su salida y sigue vivo
                    // ignoraría el límite y la cancelación. Se espera a trozos de 100 ms.
                    withContext(Dispatchers.IO) {
                        while (!proceso.waitFor(100, TimeUnit.MILLISECONDS)) ensureActive()
                        proceso.exitValue()
                    }
                }
            } catch (e: CancellationException) {
                matar(proceso, marca)
                throw e
            }
            terminado = true
            if (codigo == null) matar(proceso, marca)
            // Un huérfano puede mantener la tubería abierta: no esperamos más de 2 s y abandonamos el hilo.
            withContext(NonCancellable) { withTimeoutOrNull(2_000) { lectorFin.await() } }
            val salida = synchronized(ultimas) { ultimas.joinToString("\n") }
            return Fin(codigo ?: 124, salida)
        } finally {
            if (!terminado || proceso.isAlive) matar(proceso, marca)
            // Siempre: si el proceso salió antes de que el lector leyera, el JDK vacía y cierra la tubería y el
            // lector ve el final aunque un huérfano con marca siga vivo (y quizá con la tubería abierta).
            huerfanos(marca).forEach { it.destroyForcibly() }
        }
    }

    private fun matar(proceso: Process, marca: String) {
        proceso.descendants().forEach { it.destroyForcibly() }
        proceso.destroyForcibly()
        huerfanos(marca).forEach { it.destroyForcibly() }
        runCatching { proceso.inputStream.close() }
    }

    /** Procesos (Linux) cuyo entorno lleva nuestra marca, aunque ya no cuelguen del padre. */
    private fun huerfanos(valor: String): List<ProcessHandle> {
        val buscado = "$VARIABLE_MARCA=$valor".toByteArray(Charsets.ISO_8859_1)
        return ProcessHandle.allProcesses().filter { ph ->
            ph.pid() != ProcessHandle.current().pid() && runCatching {
                val bytes = File("/proc/${ph.pid()}/environ").readBytes()
                String(bytes, Charsets.ISO_8859_1).split('\u0000').any { it == String(buscado, Charsets.ISO_8859_1) }
            }.getOrDefault(false)
        }.toList()
    }

    private companion object {
        const val VARIABLE_MARCA = "FENIX_LANZADOR"
    }
}

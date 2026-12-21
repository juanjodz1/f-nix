package com.fenixasistente.pc.mejora

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID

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
        val marca = "$VARIABLE_MARCA=${UUID.randomUUID()}"
        builder.environment()[VARIABLE_MARCA] = marca.substringAfter('=')
        val proceso = try {
            builder.start()
        } catch (e: IOException) {
            return Fin(127, e.message ?: "no se pudo arrancar ${args.firstOrNull()}")
        }
        val ultimas = ArrayDeque<String>()
        var terminado = false
        try {
            return coroutineScope {
                val lector = async(Dispatchers.IO) {
                    proceso.inputStream.bufferedReader().useLines { lineas ->
                        for (linea in lineas) {
                            synchronized(ultimas) {
                                ultimas.addLast(linea)
                                if (ultimas.size > 200) ultimas.removeFirst()
                            }
                            alLinea(linea)
                        }
                    }
                }
                val codigo = try {
                    withTimeoutOrNull(limiteMs) {
                        lector.await()
                        withContext(Dispatchers.IO) { proceso.waitFor() }
                    }
                } catch (e: CancellationException) {
                    // Hay que matar ya: el lector sigue bloqueado y el scope lo espera antes de salir.
                    matar(proceso, marca)
                    throw e
                }
                terminado = true
                if (codigo == null) matar(proceso, marca)
                withContext(NonCancellable) {
                    // Un huérfano puede mantener la tubería abierta: no esperamos más de 2 s.
                    if (withTimeoutOrNull(2_000) { lector.await() } == null) {
                        runCatching { proceso.inputStream.close() }
                    }
                }
                val salida = synchronized(ultimas) { ultimas.joinToString("\n") }
                Fin(codigo ?: 124, salida)
            }
        } finally {
            if (!terminado || proceso.isAlive) matar(proceso, marca)
        }
    }

    private fun matar(proceso: Process, marca: String) {
        proceso.descendants().forEach { it.destroyForcibly() }
        proceso.destroyForcibly()
        huerfanos(marca.substringAfter('=')).forEach { it.destroyForcibly() }
        runCatching { proceso.inputStream.close() }
    }

    /** Procesos (Linux) cuyo entorno lleva nuestra marca, aunque ya no cuelguen del padre. */
    private fun huerfanos(valor: String): List<ProcessHandle> {
        val buscado = "$VARIABLE_MARCA=$valor".toByteArray()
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

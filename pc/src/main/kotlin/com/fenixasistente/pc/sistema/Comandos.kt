package com.fenixasistente.pc.sistema

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import java.util.concurrent.TimeUnit

/** Resultado de un comando: código de salida (127 = el programa no existe) y lo que imprimió. */
data class Salida(val codigo: Int, val texto: String)

/** Corre programas del sistema (wpctl, gtk-launch, gdbus…). En las pruebas se usa uno falso. */
interface Comandos {
    suspend fun correr(vararg args: String): Salida
}

/**
 * Primero espera a que el programa termine y lee su salida en un hilo aparte: una app abierta con «gio launch»
 * hereda la salida y la mantiene abierta mientras viva, así que leer hasta el final colgaría la respuesta.
 * El hilo lector sigue vaciando esa salida para que la app nunca se bloquee al escribir.
 */
class ComandosReales(private val timeoutSeg: Long = 10) : Comandos {
    override suspend fun correr(vararg args: String): Salida = withContext(Dispatchers.IO) {
        val p = try {
            ProcessBuilder(*args).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.from(File("/dev/null"))).start()
        } catch (_: IOException) {
            return@withContext Salida(127, "")
        }
        val salida = ByteArrayOutputStream()
        val lector = thread(isDaemon = true, name = "salida-${args.firstOrNull()}") {
            val buf = ByteArray(4096)
            try {
                while (true) {
                    val n = p.inputStream.read(buf)
                    if (n < 0) break
                    synchronized(salida) { if (salida.size() < LIMITE) salida.write(buf, 0, n) }
                }
            } catch (_: IOException) { }
        }
        val termino = p.waitFor(timeoutSeg, TimeUnit.SECONDS)
        if (!termino) p.destroyForcibly()
        lector.join(300)
        val texto = synchronized(salida) { salida.toString(Charsets.UTF_8) }
        if (termino) Salida(p.exitValue(), texto.trim()) else Salida(124, texto)
    }

    private companion object { const val LIMITE = 1 shl 20 }
}

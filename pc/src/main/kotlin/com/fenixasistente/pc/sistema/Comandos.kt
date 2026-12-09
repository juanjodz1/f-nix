package com.fenixasistente.pc.sistema

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Resultado de un comando: código de salida (127 = el programa no existe) y lo que imprimió. */
data class Salida(val codigo: Int, val texto: String)

/** Corre programas del sistema (wpctl, gtk-launch, gdbus…). En las pruebas se usa uno falso. */
interface Comandos {
    suspend fun correr(vararg args: String): Salida
}

class ComandosReales(private val timeoutSeg: Long = 10) : Comandos {
    override suspend fun correr(vararg args: String): Salida = withContext(Dispatchers.IO) {
        try {
            val p = ProcessBuilder(*args).redirectErrorStream(true).start()
            val texto = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(timeoutSeg, TimeUnit.SECONDS)) { p.destroyForcibly(); Salida(124, texto) }
            else Salida(p.exitValue(), texto.trim())
        } catch (_: IOException) {
            Salida(127, "")
        }
    }
}

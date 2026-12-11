package com.fenixasistente.pc.archivos

import com.fenixasistente.pc.sistema.Comandos
import java.io.File
import java.net.URLDecoder
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Manda un archivo o carpeta a la papelera; true si quedó allí. */
fun interface PapeleraSistema {
    suspend fun mandar(f: File): Boolean
}

/** La papelera de GNOME, con `gio trash`. */
class PapeleraGio(private val comandos: Comandos) : PapeleraSistema {
    override suspend fun mandar(f: File): Boolean =
        runCatching { comandos.correr("gio", "trash", "--", f.absolutePath).codigo == 0 }.getOrDefault(false)
}

private fun decodificar(ruta: String) = URLDecoder.decode(ruta.replace("+", "%2B"), Charsets.UTF_8)

/**
 * Saca [original] de la papelera (formato freedesktop: `files/` + `info/` con un `.trashinfo` por archivo) si se mandó allí desde [desde];
 * no pisa nada: si su sitio está ocupado, devuelve false.
 */
fun restaurarDePapelera(original: File, desde: Instant, carpetaPapelera: File): Boolean {
    if (original.exists()) return false
    val limite = desde.minusSeconds(1)
    val entrada = File(carpetaPapelera, "info").listFiles { f -> f.name.endsWith(".trashinfo") }.orEmpty()
        .mapNotNull { info ->
            val lineas = runCatching { info.readLines() }.getOrNull() ?: return@mapNotNull null
            val ruta = lineas.firstOrNull { it.startsWith("Path=") }?.removePrefix("Path=")?.let(::decodificar)
            val fecha = lineas.firstOrNull { it.startsWith("DeletionDate=") }?.removePrefix("DeletionDate=")
                ?.let { runCatching { LocalDateTime.parse(it).atZone(ZoneId.systemDefault()).toInstant() }.getOrNull() }
            if (ruta == original.absolutePath && fecha != null && !fecha.isBefore(limite)) info to fecha else null
        }
        .maxByOrNull { it.second }?.first ?: return false
    val guardado = File(File(carpetaPapelera, "files"), entrada.name.removeSuffix(".trashinfo"))
    if (!guardado.exists() && !Files.isSymbolicLink(guardado.toPath())) return false
    original.parentFile?.mkdirs()
    return runCatching { Files.move(guardado.toPath(), original.toPath()) }.isSuccess.also { if (it) entrada.delete() }
}

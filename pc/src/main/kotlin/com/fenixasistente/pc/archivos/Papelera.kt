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
 * La papelera de GNOME (formato freedesktop: `files/` + `info/` con un `.trashinfo` por archivo), leída una sola vez:
 * deshacer una limpieza de miles de archivos no relee la papelera entera por cada uno.
 */
class IndicePapelera(private val carpeta: File) {
    private class Entrada(val info: File, val fecha: Instant)

    private val porRuta: MutableMap<String, MutableList<Entrada>> by lazy {
        val m = mutableMapOf<String, MutableList<Entrada>>()
        File(carpeta, "info").listFiles { f -> f.name.endsWith(".trashinfo") }.orEmpty().forEach { info ->
            val lineas = runCatching { info.readLines() }.getOrNull() ?: return@forEach
            val ruta = lineas.firstOrNull { it.startsWith("Path=") }?.removePrefix("Path=")?.let(::decodificar) ?: return@forEach
            val fecha = lineas.firstOrNull { it.startsWith("DeletionDate=") }?.removePrefix("DeletionDate=")
                ?.let { runCatching { LocalDateTime.parse(it).atZone(ZoneId.systemDefault()).toInstant() }.getOrNull() }
                ?: return@forEach
            m.getOrPut(ruta) { mutableListOf() } += Entrada(info, fecha)
        }
        m
    }

    /**
     * Devuelve [original] a su sitio si se mandó a la papelera entre [desde] y [hasta] (la operación que se deshace;
     * no lo que se botó después con el mismo nombre). No pisa nada: si su sitio está ocupado, false.
     */
    fun restaurar(original: File, desde: Instant, hasta: Instant): Boolean {
        if (original.exists() || Files.isSymbolicLink(original.toPath())) return false
        val lista = porRuta[original.absolutePath] ?: return false
        val inicio = desde.minusSeconds(1)
        val fin = hasta.plusSeconds(1)
        val e = lista.filter { !it.fecha.isBefore(inicio) && !it.fecha.isAfter(fin) }.maxByOrNull { it.fecha } ?: return false
        val guardado = File(File(carpeta, "files"), e.info.name.removeSuffix(".trashinfo"))
        if (!guardado.exists() && !Files.isSymbolicLink(guardado.toPath())) return false
        original.parentFile?.mkdirs()
        val ok = runCatching { Files.move(guardado.toPath(), original.toPath()) }.isSuccess
        if (ok) { e.info.delete(); lista.remove(e) }
        return ok
    }
}

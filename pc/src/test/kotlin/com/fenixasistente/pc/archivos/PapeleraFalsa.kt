package com.fenixasistente.pc.archivos

import java.io.File
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Codifica una ruta como lo hace GNOME en los .trashinfo (cada parte con %XX). */
fun codificarRuta(ruta: String): String =
    ruta.split('/').joinToString("/") { URLEncoder.encode(it, Charsets.UTF_8).replace("+", "%20") }

/** Papelera que imita el formato freedesktop: files/<nombre> e info/<nombre>.trashinfo. */
class PapeleraFalsa(val carpeta: File, private val fecha: () -> LocalDateTime = { LocalDateTime.now() }) : PapeleraSistema {
    val mandados = mutableListOf<File>()
    override suspend fun mandar(f: File): Boolean {
        val files = File(carpeta, "files").apply { mkdirs() }
        val info = File(carpeta, "info").apply { mkdirs() }
        var nombre = f.name
        var n = 2
        while (File(files, nombre).exists()) nombre = "${f.name}.${n++}"
        val ruta = f.absoluteFile.path
        if (!f.renameTo(File(files, nombre))) return false
        File(info, "$nombre.trashinfo").writeText(
            "[Trash Info]\nPath=${codificarRuta(ruta)}\nDeletionDate=${fecha().withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)}\n"
        )
        mandados += f
        return true
    }
}

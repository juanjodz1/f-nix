package com.fenixasistente.pc.panel

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDate

/** El resumen del día que Juan ve en su panel, tal como llega en el borrador de Gmail. */
data class Panel(val fecha: LocalDate, val enlace: String?, val leer: String, val datos: String)

private const val LEER = "PARA LEER:"
private const val DATOS = "DATOS:"

/**
 * Lee el texto del borrador: líneas «FECHA: 2026-12-23» y «PANEL: <identificador>», luego «PARA LEER:» (lo que se
 * dice en voz alta) y «DATOS:» (el contexto para los agentes). Sin fecha o sin nada que leer → null.
 */
fun leerPanel(texto: String): Panel? {
    val lineas = texto.replace("\r", "").replace('\u00a0', ' ').lines()
    val leer = lineas.indexOfFirst { it.trim() == LEER }
    if (leer < 0) return null
    val datos = lineas.withIndex().firstOrNull { (i, l) -> i > leer && l.trim() == DATOS }?.index ?: lineas.size
    fun campo(nombre: String) = lineas.take(leer).firstOrNull { it.trim().startsWith("$nombre:") }?.substringAfter(':')?.trim()
    val fecha = runCatching { LocalDate.parse(campo("FECHA").orEmpty().take(10)) }.getOrNull() ?: return null
    // Gmail puede partir las líneas largas: cada párrafo vuelve a ser una sola línea.
    val hablado = lineas.subList(leer + 1, datos).joinToString(" ") { it.trim() }.replace(Regex("\\s+"), " ").trim()
    if (hablado.isEmpty()) return null
    return Panel(fecha, campo("PANEL")?.let(::enlaceDe), hablado, lineas.drop(datos + 1).joinToString("\n").trim())
}

/**
 * El borrador trae solo el identificador: Gmail cambia los enlaces por otros de Google, y así lo que venga en el correo
 * no puede llevar a otro sitio.
 */
internal fun enlaceDe(id: String): String? =
    if (Regex("[A-Za-z0-9-]{10,60}").matches(id)) "https://claude.ai/artifact/$id" else null

/** La última copia buena del panel, para cuando no hay internet. Solo la puede leer el usuario. */
class CopiaPanel(private val archivo: File) {
    fun leer(): Panel? = runCatching { leerPanel(archivo.readText()) }.getOrNull()

    fun guardar(texto: String) {
        archivo.absoluteFile.parentFile.mkdirs()
        val nuevo = Files.createTempFile(
            archivo.absoluteFile.parentFile.toPath(), "panel", ".tmp",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")),
        )
        try {
            Files.writeString(nuevo, texto)
            Files.move(nuevo, archivo.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(nuevo)
        }
    }
}

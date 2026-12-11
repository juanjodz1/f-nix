package com.fenixasistente.pc.archivos

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Una carpeta personal de prueba con las carpetas de usuario de GNOME en español. */
class Casa(val home: File, val ahora: Instant = Instant.parse("2026-12-11T15:00:00Z")) {
    fun dir(rel: String): File = File(home, rel).apply { mkdirs() }
    val escritorio = dir("Escritorio")
    val descargas = dir("Descargas")
    val documentos = dir("Documentos")
    val imagenes = dir("Imágenes")
    val musica = dir("Música")
    val videos = dir("Vídeos")
    val zonas = Zonas(
        home.canonicalFile,
        mapOf(
            CarpetaUsuario.ESCRITORIO to escritorio, CarpetaUsuario.DESCARGAS to descargas,
            CarpetaUsuario.DOCUMENTOS to documentos, CarpetaUsuario.IMAGENES to imagenes,
            CarpetaUsuario.MUSICA to musica, CarpetaUsuario.VIDEOS to videos,
        ),
    )

    /** Crea (o reescribe) un archivo con [contenido] y fecha de hace [dias] días. */
    fun archivo(rel: String, contenido: String = "x", dias: Long = 0): File {
        val f = File(home, rel)
        f.parentFile.mkdirs()
        f.writeText(contenido)
        Files.setLastModifiedTime(f.toPath(), FileTime.from(ahora.minus(dias, ChronoUnit.DAYS)))
        return f
    }
}

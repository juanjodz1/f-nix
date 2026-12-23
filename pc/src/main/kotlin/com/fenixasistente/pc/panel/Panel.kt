package com.fenixasistente.pc.panel

import com.fenixasistente.app.panel.Panel
import com.fenixasistente.app.panel.leerPanel
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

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

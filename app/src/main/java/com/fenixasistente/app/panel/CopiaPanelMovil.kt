package com.fenixasistente.app.panel

import java.io.File

/**
 * La última copia buena del borrador, para verla sin internet. Vive en `filesDir/panel/` (privado de la app y excluido
 * de las copias de seguridad). Se escribe en un archivo aparte y se cambia de nombre: nunca queda a medias.
 */
class CopiaPanelMovil(private val archivo: File) {
    fun leer(): Panel? = runCatching { leerPanel(archivo.readText()) }.getOrNull()

    fun guardar(texto: String) {
        val carpeta = archivo.absoluteFile.parentFile!!.apply { mkdirs() }
        val nuevo = File.createTempFile("panel", ".tmp", carpeta)
        try {
            nuevo.writeText(texto)
            if (!nuevo.renameTo(archivo)) error("no se pudo guardar la copia del panel")
        } finally {
            nuevo.delete()
        }
    }

    fun borrar() {
        archivo.delete()
    }
}

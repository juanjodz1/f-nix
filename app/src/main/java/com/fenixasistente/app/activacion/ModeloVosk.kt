package com.fenixasistente.app.activacion

import com.fenixasistente.app.llm.ModeloInfo
import java.io.File
import java.util.zip.ZipInputStream

/** El modelo de Vosk que usa el detector de «Fénix, despierta» (Apache 2.0). Se descarga desde Ajustes. */
object ModeloVosk {
    val ES_PEQUENO = ModeloInfo(
        id = "vosk-es",
        nombre = "Detector «Fénix, despierta» (Vosk español)",
        archivo = "vosk-model-small-es-0.42.zip",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip",
        bytes = 39_817_833L,
        sha256 = "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f",
    )

    private const val MARCA = ".listo"

    /**
     * Descomprime el zip del modelo en [destino]. Primero en `destino.tmp` y solo al final lo cambia de nombre:
     * si algo falla (zip corrupto, falta el modelo, una ruta que intenta salirse de la carpeta) no queda nada a medias.
     */
    fun descomprimir(zip: File, destino: File): Boolean {
        val tmp = File(destino.parentFile, destino.name + ".tmp")
        tmp.deleteRecursively()
        return try {
            tmp.mkdirs()
            val raiz = tmp.canonicalPath + File.separator
            var entradas = 0
            ZipInputStream(zip.inputStream().buffered()).use { z ->
                generateSequence { z.nextEntry }.forEach { e ->
                    val salida = File(tmp, e.name)
                    require(salida.canonicalPath.startsWith(raiz)) { "ruta fuera de la carpeta: ${e.name}" }
                    if (e.isDirectory) salida.mkdirs() else {
                        salida.parentFile?.mkdirs()
                        salida.outputStream().use { z.copyTo(it) }
                    }
                    entradas++
                }
            }
            require(entradas > 0 && carpetaModelo(tmp) != null) { "el zip no trae el modelo" }
            File(tmp, MARCA).writeText("ok")
            destino.deleteRecursively()
            require(tmp.renameTo(destino)) { "no pude mover el modelo" }
            true
        } catch (e: Exception) {
            tmp.deleteRecursively()
            false
        }
    }

    /** La carpeta que contiene `am/final.mdl` (la que se le pasa a Vosk), o null. */
    fun carpetaModelo(dir: File): File? =
        dir.listFiles()?.firstOrNull { File(it, "am/final.mdl").isFile }

    fun listo(dir: File): Boolean = File(dir, MARCA).isFile && carpetaModelo(dir) != null
}

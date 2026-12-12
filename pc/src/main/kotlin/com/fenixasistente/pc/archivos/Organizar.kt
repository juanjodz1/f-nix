package com.fenixasistente.pc.archivos

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.elegir
import java.io.File
import java.nio.file.Files

private val TIPOS: List<Pair<String, Set<String>>> = listOf(
    "Imágenes" to setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif", "tif", "tiff", "avif", "ico", "raw"),
    "Documentos" to setOf("pdf", "doc", "docx", "odt", "txt", "md", "rtf", "xls", "xlsx", "ods", "csv", "ppt", "pptx",
        "odp", "epub", "json", "xml", "html"),
    "Vídeos" to setOf("mp4", "mkv", "avi", "mov", "webm", "wmv", "flv", "m4v", "mpg", "mpeg", "3gp"),
    "Música" to setOf("mp3", "flac", "wav", "ogg", "oga", "m4a", "aac", "opus", "wma"),
    "Comprimidos" to setOf("zip", "rar", "7z", "tar", "gz", "tgz", "xz", "bz2", "zst"),
    "Instaladores" to setOf("exe", "msi", "appimage", "deb", "rpm", "flatpakref"),
)

/** La subcarpeta por tipo donde va [f] al organizar. */
fun tipoDe(f: File): String {
    val n = f.name.lowercase()
    if (n.endsWith(".pkg.tar.zst")) return "Instaladores"
    val ext = partirNombre(n).second.removePrefix(".").substringAfterLast('.')
    if (ext.isEmpty()) return "Otros"
    return TIPOS.firstOrNull { ext in it.second }?.first ?: "Otros"
}

/** Plan para ordenar los archivos sueltos de [carpeta] en subcarpetas por tipo (no entra en subcarpetas). */
fun planOrganizar(carpeta: File, zonas: Zonas, idioma: Idioma = Idioma.ES): Planeado {
    val n = carpeta.name
    if (!carpeta.isDirectory || !zonas.tocable(carpeta))
        return Planeado.Rechazado(idioma.elegir("No puedo ordenar $n.", "Non posso riordinare $n.", "Je ne peux pas ranger $n.", "I can't sort $n."))
    val sueltos = carpeta.listFiles().orEmpty()
        .filter { it.isFile && !it.name.startsWith(".") && !Files.isSymbolicLink(it.toPath()) }
        .sortedBy { it.name }
    if (sueltos.isEmpty()) return Planeado.Rechazado(idioma.elegir("No hay archivos sueltos en $n.", "Non ci sono file sparsi in $n.",
        "Il n'y a pas de fichiers en vrac dans $n.", "There are no loose files in $n."))
    val pasos = mutableListOf<Paso>()
    val carpetas = mutableMapOf<String, File>()
    val ocupados = mutableSetOf<File>()
    for (f in sueltos) {
        val tipo = tipoDe(f)
        val dir = carpetas.getOrPut(tipo) {
            val pedida = File(carpeta, tipo)
            // Una subcarpeta que es enlace o proyecto no se usa (llevaría tus archivos fuera o dentro de un programa).
            val usable = pedida.isDirectory && !Files.isSymbolicLink(pedida.toPath()) && zonas.tocable(pedida)
            val d = if (usable) pedida else destinoLibre(pedida, ocupados)
            if (!d.exists()) { pasos += Paso.CrearCarpeta(d.path); ocupados += d }
            d
        }
        val destino = destinoLibre(File(dir, f.name), ocupados)
        ocupados += destino
        pasos += Paso.Mover(f.path, destino.path, firma(f))
    }
    // Las carpetas primero: los movimientos las necesitan.
    return Planeado.Listo(pasos.filterIsInstance<Paso.CrearCarpeta>() + pasos.filterIsInstance<Paso.Mover>())
}

package com.fenixasistente.pc.archivos

import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.pc.sistema.Comandos
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Las carpetas de usuario de GNOME que Fénix revisa; [clave] es la de `xdg-user-dir`, [nombres] cómo se dicen. */
enum class CarpetaUsuario(val clave: String, val nombres: List<String>) {
    // Cómo se le dice a cada carpeta en español, italiano, francés e inglés (sin tildes, en minúscula).
    ESCRITORIO("DESKTOP", listOf("escritorio", "scrivania", "desktop", "bureau")),
    DESCARGAS("DOWNLOAD", listOf("descargas", "scaricati", "download", "downloads", "telechargements")),
    DOCUMENTOS("DOCUMENTS", listOf("documentos", "documenti", "documents")),
    IMAGENES("PICTURES", listOf("imagenes", "fotos", "immagini", "foto", "images", "photos", "pictures")),
    MUSICA("MUSIC", listOf("musica", "musique", "music")),
    VIDEOS("VIDEOS", listOf("videos", "video")),
}

/** Lee las carpetas de usuario con `xdg-user-dir`; omite las que faltan o apuntan a la carpeta personal misma. */
suspend fun leerCarpetasUsuario(comandos: Comandos, home: File): Map<CarpetaUsuario, File> {
    val casa = home.canonicalFile
    return CarpetaUsuario.entries.mapNotNull { c ->
        val s = runCatching { comandos.correr("xdg-user-dir", c.clave) }.getOrNull() ?: return@mapNotNull null
        val ruta = s.texto.trim()
        if (s.codigo != 0 || ruta.isEmpty()) return@mapNotNull null
        val f = File(ruta).canonicalFile
        if (!f.isDirectory || f == casa) null else c to f
    }.toMap()
}

/** Qué puede tocar Fénix: dentro de la carpeta personal, nada oculto, nada de proyectos (carpetas con `.git`). */
class Zonas(home: File, usuario: Map<CarpetaUsuario, File>) {
    val home: File = home.canonicalFile
    val usuario: Map<CarpetaUsuario, File> = usuario.mapValues { it.value.canonicalFile }

    /** Dentro de la carpeta personal (sin ser ella), sin partes ocultas y sin ser un enlace. */
    fun dentro(f: File): Boolean {
        val abs = f.absoluteFile.toPath().normalize()
        if (Files.isSymbolicLink(abs)) return false
        val c = runCatching { f.canonicalFile }.getOrNull() ?: return false
        if (c == home || !c.path.startsWith(home.path + File.separator)) return false
        return home.toPath().relativize(c.toPath()).none { it.toString().startsWith(".") }
    }

    /** Ella o una carpeta que la contiene (por debajo de la personal) es un proyecto con `.git`. */
    fun protegida(f: File): Boolean {
        var d: File? = runCatching { f.canonicalFile }.getOrNull() ?: return true
        while (d != null && d != home && d.path.startsWith(home.path)) {
            if (File(d, ".git").exists()) return true
            d = d.parentFile
        }
        return false
    }

    /** Alguna carpeta por debajo de [dir] es un proyecto con `.git`. */
    fun contieneProtegida(dir: File): Boolean {
        if (!dir.isDirectory) return false
        var hay = false
        Files.walkFileTree(dir.toPath(), object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(d: Path, a: BasicFileAttributes): FileVisitResult {
                if (Files.exists(d.resolve(".git"))) { hay = true; return FileVisitResult.TERMINATE }
                return if (d != dir.toPath() && d.fileName.toString().startsWith(".")) FileVisitResult.SKIP_SUBTREE
                else FileVisitResult.CONTINUE
            }
            override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
        })
        return hay
    }

    fun tocable(f: File): Boolean = dentro(f) && !protegida(f)
    fun movible(f: File): Boolean = tocable(f) && !(f.isDirectory && contieneProtegida(f))

    /** Las carpetas de usuario que se revisan buscando repetidos y basura. */
    fun zonaEscaneo(): List<File> = usuario.values.filter { it.isDirectory && tocable(it) }.distinct()

    /** La carpeta que Juan nombró («mis descargas», «la carpeta de fotos», «facturas»), o null. */
    fun carpetaPorNombre(dicho: String, exacta: Boolean = false): File? {
        fun norma(t: String) = simplificar(t).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()
        var q = norma(dicho)
        val prefijos = listOf(
            "mis ", "mi ", "la ", "el ", "los ", "las ", "carpeta ", "de ", "del ",
            "i miei ", "le mie ", "il mio ", "la mia ", "il ", "lo ", "i ", "gli ", "cartella ", "dei ", "delle ",
            "mes ", "mon ", "ma ", "le ", "les ", "l ", "dossier ", "des ", "du ",
            "my ", "the ", "folder ", "of ",
        )
        val sufijos = listOf(" folder", " carpeta", " cartella", " dossier")
        while (true) { val p = prefijos.firstOrNull { q.startsWith(it) } ?: break; q = q.removePrefix(p).trim() }
        sufijos.firstOrNull { q.endsWith(it) }?.let { q = q.removeSuffix(it).trim() }
        val candidatas by lazy {
            buildList {
                home.listFiles()?.filter { it.isDirectory }?.let(::addAll)
                zonaEscaneo().forEach { raiz -> raiz.walkTopDown().maxDepth(4).onEnter { !it.name.startsWith(".") }
                    .filter { it.isDirectory && it != raiz }.forEach(::add) }
            }.filter { tocable(it) }.distinct()
        }
        CarpetaUsuario.entries.firstOrNull { q in it.nombres }?.let { c -> usuario[c]?.let { return it } }
        // Una carpeta que se llama tal cual lo dicho («The Witcher», «Le Petit Prince») gana antes de quitar artículos.
        norma(dicho).let { entero -> candidatas.filter { norma(it.name) == entero }.minByOrNull { it.path.length }?.let { return it } }
        if (q.isEmpty()) return null
        return candidatas.filter { norma(it.name) == q }.minByOrNull { it.path.length }
            ?: if (exacta) null else candidatas.filter { norma(it.name).startsWith(q) }.minByOrNull { it.name.length }
    }

    /** Menor = mejor sitio para quedarse con una copia. */
    fun preferencia(f: File): Int {
        val c = runCatching { f.canonicalFile }.getOrDefault(f.absoluteFile)
        val en = usuario.entries.firstOrNull { (_, d) -> c.path.startsWith(d.path + File.separator) }?.key
        return when (en) {
            CarpetaUsuario.DOCUMENTOS -> 0
            CarpetaUsuario.IMAGENES, CarpetaUsuario.MUSICA, CarpetaUsuario.VIDEOS -> 1
            CarpetaUsuario.ESCRITORIO -> 2
            CarpetaUsuario.DESCARGAS -> 3
            null -> 4
        }
    }
}

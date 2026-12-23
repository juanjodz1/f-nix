package com.fenixasistente.pc.archivos

import com.fenixasistente.app.herramientas.simplificar
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

// Qué movimientos se pueden hacer sin el «sí»: solo archivos sueltos entre las carpetas de siempre. Ante la duda, no.

/** Las seis carpetas donde mover sueltos es libre: su clave XDG y, si no la declaran, sus nombres de siempre. */
private val SEIS = listOf(
    "DESKTOP" to listOf("Escritorio", "Desktop"),
    "DOWNLOAD" to listOf("Descargas", "Downloads"),
    "DOCUMENTS" to listOf("Documentos", "Documents"),
    "PICTURES" to listOf("Imágenes", "Pictures"),
    "MUSIC" to listOf("Música", "Music"),
    "VIDEOS" to listOf("Vídeos", "Videos"),
)
private val LINEA_XDG = Regex("""^\s*XDG_([A-Z]+)_DIR\s*=\s*"((?:\\.|[^"\\])*)"""")

/** Carpetas públicas y de plantillas, por nombre (sin tildes). */
private val PROHIBIDAS = setOf("publico", "public", "pubblico", "plantillas", "templates", "modelli", "modeles")
/** Carpetas sincronizadas, por cómo empieza el nombre (sin espacios ni signos). */
private val SINCRONIZADAS = listOf("dropbox", "nextcloud", "owncloud", "googledrive", "onedrive", "megasync", "meganz")

/**
 * Las carpetas que declara `user-dirs.dirs` (clave sin `XDG_` ni `_DIR`). Una declarada que no se entiende cuenta como
 * apagada (la carpeta personal), para no caer en el nombre de siempre.
 */
fun leerXdg(home: File, config: File = File(home, ".config")): Map<String, File> =
    runCatching { File(config, "user-dirs.dirs").readLines() }.getOrDefault(emptyList()).mapNotNull { linea ->
        val (clave, cruda) = LINEA_XDG.find(linea)?.destructured ?: return@mapNotNull null
        val v = cruda.replace(Regex("""\\(.)"""), "$1")
        val f = when {
            v == "\$HOME" -> home
            v.startsWith("\$HOME/") -> File(home, v.removePrefix("\$HOME/"))
            v.startsWith("/") -> File(v)
            else -> home
        }
        clave to f
    }.toMap()

private fun enOBajo(f: File, carpeta: File) = f == carpeta || f.path.startsWith(carpeta.path + File.separator)

/** Las seis carpetas XDG que existen dentro de la personal, menos las que son la de notas o están dentro de ella. */
fun carpetasLibres(home: File, xdg: Map<String, File>, vault: File): List<File> {
    val casa = home.canonicalFile
    val notas = vault.canonicalFile
    return SEIS.mapNotNull { (clave, nombres) ->
        val d = (xdg[clave] ?: nombres.map { File(casa, it) }.firstOrNull { it.isDirectory })?.canonicalFile
            ?: return@mapNotNull null
        d.takeIf {
            it.isDirectory && it != casa && enOBajo(it, casa) && !enOBajo(it, notas) &&
                casa.toPath().relativize(it.toPath()).none { parte -> parte.toString().startsWith(".") }
        }
    }.distinct()
}

/** Lo que hace falta para saber si un plan es libre. */
data class ZonaLibre(val home: File, val carpetas: List<File>, val vault: File, val prohibidas: List<File> = emptyList()) {
    /** Todo el plan es libre (uno que no lo sea, o ninguno, y se pregunta). */
    fun permite(pasos: List<Paso>): Boolean {
        val vistas = mutableMapOf<File, Boolean>()
        return pasos.isNotEmpty() && pasos.all { libre(it, carpetas, vault, prohibidas, home.canonicalFile, vistas) }
    }
}

/** La zona libre de ahora: se lee cada vez (las carpetas XDG y la de notas pueden cambiar). */
fun zonaLibre(home: File, vault: File, config: File = File(home, ".config")): ZonaLibre {
    val casa = home.canonicalFile
    val xdg = leerXdg(casa, config)
    val prohibidas = listOfNotNull(xdg["PUBLICSHARE"], xdg["TEMPLATES"]).map { it.canonicalFile }.filter { it != casa }
    return ZonaLibre(casa, carpetasLibres(casa, xdg, vault), vault, prohibidas)
}

/**
 * Si [p] se puede hacer sin el «sí»: mover un archivo normal (no carpeta ni enlace) entre carpetas [libres], sin tocar
 * la de notas, las públicas o de plantillas, ni nada sincronizado. [home]: hasta ahí se miran los nombres.
 */
fun pasoLibre(p: Paso, libres: List<File>, vault: File, prohibidas: List<File> = emptyList(), home: File? = null): Boolean =
    libre(p, libres, vault, prohibidas, home?.canonicalFile, mutableMapOf())

private fun libre(p: Paso, libres: List<File>, vault: File, prohibidas: List<File>, home: File?, vistas: MutableMap<File, Boolean>): Boolean {
    if (p !is Paso.Mover) return false
    val origen = File(p.origen)
    val destino = File(p.destino)
    if (!Files.isRegularFile(origen.toPath(), NOFOLLOW_LINKS) || destino.parentFile?.isDirectory != true) return false
    val raices = libres.map { it.canonicalFile }
    val vetadas = (prohibidas + vault).map { it.canonicalFile }
    return listOf(origen, destino).all { f ->
        val c = f.canonicalFile
        val raiz = raices.firstOrNull { c != it && enOBajo(c, it) } ?: return@all false
        vetadas.none { enOBajo(c, it) } &&
            raiz.toPath().relativize(c.toPath()).none { it.toString().startsWith(".") } &&
            // La ruta tal como se escribió y la real (con los enlaces resueltos).
            listOf(f.absoluteFile.toPath().normalize().toFile(), c).all { ruta ->
                generateSequence(ruta.parentFile) { it.parentFile }.none { dir -> vistas.getOrPut(dir) { vetada(dir, home) } }
            }
    }
}

/** Una carpeta que publica o sincroniza lo que le caiga (o es un proyecto). Por encima de [home] solo cuentan las marcas. */
private fun vetada(dir: File, home: File?): Boolean {
    if (File(dir, ".stfolder").exists() || File(dir, ".sync").exists()) return true
    if (home != null && enOBajo(home, dir)) return false
    val nombre = simplificar(dir.name).replace(Regex("[^a-z0-9]"), "")
    if (nombre in PROHIBIDAS || nombre == "mega" || SINCRONIZADAS.any { nombre.startsWith(it) }) return true
    return File(dir, ".git").exists() || File(dir, ".dropbox").exists() || dir.list().orEmpty().any {
        it.startsWith(".sync_") || it.startsWith("._sync_") || it.startsWith(".owncloudsync")
    }
}

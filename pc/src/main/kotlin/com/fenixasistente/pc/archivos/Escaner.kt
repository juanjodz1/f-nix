package com.fenixasistente.pc.archivos

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant

enum class Motivo(val texto: String, private val italiano: String, private val frances: String, private val ingles: String) {
    REPETIDO("repetido", "doppione", "doublon", "duplicate"),
    A_MEDIAS("descarga a medias", "download a metà", "téléchargement incomplet", "unfinished download"),
    VACIO("archivo vacío", "file vuoto", "fichier vide", "empty file"),
    CARPETA_VACIA("carpeta vacía", "cartella vuota", "dossier vide", "empty folder"),
    TEMPORAL("temporal", "temporaneo", "temporaire", "temporary"),
    YA_DESCOMPRIMIDO("ya descomprimido", "già estratto", "déjà décompressé", "already extracted"),
    INSTALADOR_VIEJO("instalador viejo", "installer vecchio", "vieil installateur", "old installer"),
    CAPTURA_VIEJA("captura vieja", "screenshot vecchio", "vieille capture", "old screenshot"),
    ;

    /** Cómo se llama el motivo en [idioma] (para la tarjeta del globo). */
    fun textoEn(idioma: com.fenixasistente.app.idioma.Idioma) = when (idioma) {
        com.fenixasistente.app.idioma.Idioma.ES -> texto
        com.fenixasistente.app.idioma.Idioma.IT -> italiano
        com.fenixasistente.app.idioma.Idioma.FR -> frances
        com.fenixasistente.app.idioma.Idioma.EN -> ingles
    }
}

/** Algo que se puede mandar a la papelera; [quedaCon] es la copia que se conserva si es un repetido. */
data class Hallazgo(val archivo: File, val motivo: Motivo, val bytes: Long, val quedaCon: File? = null)

data class Escaneo(val hallazgos: List<Hallazgo>, val incompleto: Boolean) {
    val bytes: Long get() = hallazgos.sumOf { it.bytes }
}

private val A_MEDIAS = listOf(".part", ".crdownload", ".download", ".partial")
private val TEMPORALES = listOf(".tmp", ".temp")
private val COMPRIMIDOS = listOf(".tar.gz", ".tar.xz", ".tar.bz2", ".tar.zst", ".tgz", ".zip", ".rar", ".7z", ".tar")
private val INSTALADORES = listOf(".pkg.tar.zst", ".exe", ".msi", ".appimage", ".deb", ".rpm")
private val CARPETAS_CAPTURAS = listOf("Capturas de pantalla", "Screenshots")
private val VIEJO: Duration = Duration.ofDays(30)

private fun dentroDe(f: File, carpeta: File?): Boolean =
    carpeta != null && f.canonicalFile.path.startsWith(carpeta.path + File.separator)

private fun viejo(f: File, ahora: Instant) = Duration.between(Instant.ofEpochMilli(f.lastModified()), ahora) > VIEJO

/** Por qué [f] es basura según las reglas acordadas con Juan, o null si no lo es. */
fun motivoBasura(f: File, zonas: Zonas, ahora: Instant): Motivo? {
    val n = f.name.lowercase()
    if (f.isDirectory) return if (f.list()?.isEmpty() == true) Motivo.CARPETA_VACIA else null
    if (!f.isFile) return null
    return when {
        A_MEDIAS.any { n.endsWith(it) } -> Motivo.A_MEDIAS
        f.length() == 0L -> Motivo.VACIO
        TEMPORALES.any { n.endsWith(it) } || n.endsWith("~") -> Motivo.TEMPORAL
        COMPRIMIDOS.firstOrNull { n.endsWith(it) }?.let { ext ->
            File(f.parentFile, f.name.dropLast(ext.length)).isDirectory
        } == true -> Motivo.YA_DESCOMPRIMIDO
        INSTALADORES.any { n.endsWith(it) } && dentroDe(f, zonas.usuario[CarpetaUsuario.DESCARGAS]) && viejo(f, ahora) ->
            Motivo.INSTALADOR_VIEJO
        zonas.usuario[CarpetaUsuario.IMAGENES]?.let { img -> CARPETAS_CAPTURAS.any { dentroDe(f, File(img, it)) } } == true &&
            viejo(f, ahora) -> Motivo.CAPTURA_VIEJA
        else -> null
    }
}

private val MARCA_COPIA = Regex("""(\(\d+\)|\s-\s*copia|\bcopia\b|\bcopy\b)\s*$""", RegexOption.IGNORE_CASE)

/** «foto (1).jpg», «carta - copia.txt», «informe copy.pdf». */
fun tieneMarcaDeCopia(nombre: String): Boolean {
    val base = if ('.' in nombre.drop(1)) nombre.substringBeforeLast('.') else nombre
    return MARCA_COPIA.containsMatchIn(base)
}

/** Recorre las carpetas buscando repetidos (mismo contenido) y basura, sin entrar en ocultas ni proyectos. */
class Escaner(
    private val zonas: Zonas,
    private val ahora: () -> Instant = Instant::now,
    private val maxArchivos: Int = 200_000,
    private val plazoMs: Long = 120_000,
    private val reloj: () -> Long = System::currentTimeMillis,
) {
    fun escanear(raices: List<File> = zonas.zonaEscaneo()): Escaneo {
        val inicio = reloj()
        val momento = ahora()
        val basura = mutableListOf<Hallazgo>()
        val candidatos = mutableListOf<File>()
        var vistos = 0
        var incompleto = false
        val raicesCanon = raices.map { it.canonicalFile }.distinct()
        for (raiz in raicesCanon) {
            if (incompleto) break
            if (!raiz.isDirectory || !zonas.tocable(raiz)) continue
            Files.walkFileTree(raiz.toPath(), object : SimpleFileVisitor<Path>() {
                fun pasado(): Boolean {
                    if (++vistos > maxArchivos || reloj() - inicio > plazoMs) incompleto = true
                    return incompleto
                }
                override fun preVisitDirectory(d: Path, a: BasicFileAttributes): FileVisitResult {
                    val f = d.toFile()
                    if (d == raiz.toPath()) return FileVisitResult.CONTINUE
                    if (f.name.startsWith(".") || File(f, ".git").exists()) return FileVisitResult.SKIP_SUBTREE
                    if (pasado()) return FileVisitResult.TERMINATE
                    motivoBasura(f, zonas, momento)?.let { basura += Hallazgo(f, it, 0) }
                    return FileVisitResult.CONTINUE
                }
                override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                    if (!a.isRegularFile || p.fileName.toString().startsWith(".")) return FileVisitResult.CONTINUE
                    if (pasado()) return FileVisitResult.TERMINATE
                    val f = p.toFile()
                    val m = motivoBasura(f, zonas, momento)
                    if (m != null) basura += Hallazgo(f, m, a.size()) else candidatos += f
                    return FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
            })
        }
        return Escaneo(basura + repetidos(candidatos), incompleto)
    }

    private fun repetidos(archivos: List<File>): List<Hallazgo> =
        archivos.groupBy { it.length() }.filter { (t, g) -> t > 0 && g.size > 1 }.values
            .flatMap { g -> g.groupBy { resumen(it, 64 * 1024) }.values }
            .filter { it.size > 1 }
            .flatMap { g -> g.groupBy { resumen(it, Long.MAX_VALUE) }.filterKeys { it != null }.values }
            .filter { it.size > 1 }
            .flatMap { g ->
                val queda = g.minWith(compareBy<File>({ zonas.preferencia(it) }, { tieneMarcaDeCopia(it.name) },
                    { it.lastModified() }, { it.path }))
                g.filter { it != queda }.map { Hallazgo(it, Motivo.REPETIDO, it.length(), queda) }
            }

    /** SHA-256 de los primeros [limite] bytes, o null si no se pudo leer. */
    private fun resumen(f: File, limite: Long): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ent ->
            val buf = ByteArray(64 * 1024)
            var resta = limite
            while (resta > 0) {
                val n = ent.read(buf, 0, minOf(buf.size.toLong(), resta).toInt())
                if (n < 0) break
                md.update(buf, 0, n); resta -= n
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}

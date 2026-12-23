package com.fenixasistente.pc.respaldo

import com.fenixasistente.pc.archivos.PapeleraSistema
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Lo que se copia: la carpeta del vault entera, los recordatorios, los ajustes y los contactos. */
data class Fuentes(
    val vault: File,
    val datos: File,
    val ajustes: File,
    val contactos: File = File(ajustes.absoluteFile.parentFile, CONTACTOS),
) {
    /** Los archivos sueltos de la copia: el nombre dentro del zip y dónde van. */
    internal fun sueltos() = listOf("datos.json" to datos, "ajustes.json" to ajustes, CONTACTOS to contactos)
}

private const val CONTACTOS = "contactos.json"

data class Copia(val fecha: LocalDate, val archivo: File)

private val NOMBRE_COPIA = Regex("""Fénix-(\d{4}-\d{2}-\d{2})\.zip""")
private const val DIARIAS = 7
private const val SEMANALES = 4
/** La carpeta temporal de [restaurar], junto al vault. */
internal const val PREFIJO_RESTAURAR = ".fenix-restaurar-"

fun nombreCopia(fecha: LocalDate): String = "Fénix-$fecha.zip"

/**
 * Escribe la copia del día en [carpeta] (que nunca se crea) y la devuelve. Se escribe aparte y solo
 * se renombra cuando está entera y abre: si algo falla, la copia que ya había queda como estaba.
 */
fun hacerCopia(fuentes: Fuentes, carpeta: File, fecha: LocalDate, nombre: String = nombreCopia(fecha)): File {
    // Sin vault saldría una copia vacía que taparía la buena del mismo día.
    if (!fuentes.vault.isDirectory) throw IOException("No existe la carpeta de notas: ${fuentes.vault}")
    val destino = File(carpeta, nombre)
    escribirYRenombrar(destino) { temporal ->
        ZipOutputStream(Files.newOutputStream(temporal)).use { zip ->
            // La carpeta elegida puede ser un enlace; los enlaces de dentro no se siguen.
            val vault = fuentes.vault.toPath().toRealPath()
            Files.walk(vault).use { rutas ->
                rutas.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                    .forEach { zip.meter("vault/" + vault.relativize(it).joinToString("/"), it) }
            }
            fuentes.sueltos()
                .map { (nombre, archivo) -> nombre to archivo.toPath() }
                .filter { (_, ruta) -> Files.isRegularFile(ruta, NOFOLLOW_LINKS) }
                .forEach { (nombre, ruta) -> zip.meter(nombre, ruta) }
        }
        comprobar(temporal.toFile())
    }
    return destino
}

/** Las copias de [carpeta], de la más nueva a la más vieja. */
fun copiasEn(carpeta: File): List<Copia> =
    carpeta.listFiles().orEmpty().mapNotNull { archivo ->
        val texto = NOMBRE_COPIA.matchEntire(archivo.name)?.groupValues?.get(1) ?: return@mapNotNull null
        if (!archivo.isFile) return@mapNotNull null
        try {
            Copia(LocalDate.parse(texto), archivo)
        } catch (e: DateTimeParseException) {
            null
        }
    }.sortedByDescending { it.fecha }

/**
 * Deja las 7 copias más nuevas y, de las demás, la más nueva de cada una de las 4 semanas más
 * recientes que tengan copia. Borra el resto y los temporales que quedaron a medias.
 */
@Suppress("UNUSED_PARAMETER") // Lo que se guarda depende de las copias que hay, no del día.
fun podar(carpeta: File, hoy: LocalDate) {
    val copias = copiasEn(carpeta)
    val guardadas = fechasGuardadas(copias.map { it.fecha })
        .let { fechas -> copias.filter { it.fecha in fechas } }.toSet()
    copias.filterNot { it in guardadas }.forEach { it.archivo.delete() }
    carpeta.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(".zip.tmp") }
        .forEach { it.delete() }
}

/** De [fechas] (de la más nueva a la más vieja, sin repetir), las que la retención conserva. */
private fun fechasGuardadas(fechas: List<LocalDate>): Set<LocalDate> {
    val semanales = fechas.drop(DIARIAS)
        .distinctBy { it.with(DayOfWeek.MONDAY) }
        .take(SEMANALES)
    return (fechas.take(DIARIAS) + semanales).toSet()
}

/**
 * Pasa a [hacia] (que nunca se crea) las copias de [desde] que le falten y que [podar] no quitaría
 * enseguida; devuelve cuántas pasó. Una copia rota o que no se puede escribir se salta, y se sigue
 * con las demás.
 */
fun sincronizar(desde: File, hacia: File): Int {
    val origen = copiasEn(desde)
    val guardadas = fechasGuardadas(
        (origen + copiasEn(hacia)).map { it.fecha }.distinct().sortedDescending(),
    )
    val faltan = origen.filter { it.fecha in guardadas }
        .map { it.archivo }.filterNot { File(hacia, it.name).exists() }
    if (faltan.isNotEmpty() && !hacia.isDirectory) throw IOException("No existe la carpeta de respaldo: $hacia")
    return faltan.count { origen ->
        try {
            escribirYRenombrar(File(hacia, origen.name)) { temporal ->
                Files.copy(origen.toPath(), temporal, REPLACE_EXISTING)
                comprobar(temporal.toFile())
            }
            true
        } catch (e: IOException) {
            System.err.println("Respaldo: no se pudo pasar ${origen.name}: $e")
            false
        }
    }
}

/** Una carpeta que ya existe y se puede escribir. Nunca crea nada: la USB puede no estar montada. */
fun carpetaUsable(c: File?): Boolean = c != null && c.isDirectory && Files.isWritable(c.toPath())

/**
 * Deja el vault, los recordatorios, los ajustes y los contactos como estaban en [zip]. Si alguna entrada no es de
 * una copia de Fénix, lanza [IllegalArgumentException] sin tocar nada. Todo se extrae y comprueba
 * aparte antes de tocar lo actual, y lo que sobra del vault va a la [papelera], no se borra.
 */
suspend fun restaurar(zip: File, destino: Fuentes, papelera: PapeleraSistema) {
    ZipFile(zip).use { z ->
        val entradas = z.entries().toList()
        entradas.forEach { require(esDeCopia(it.name)) { "Entrada no permitida en la copia: ${it.name}" } }

        Files.createDirectories(destino.vault.toPath())
        val vault = destino.vault.toPath().toRealPath()
        // Hermana del vault: en el mismo disco, así cada archivo entra con un renombrado.
        val temporal = Files.createTempDirectory(vault.parent, PREFIJO_RESTAURAR)
        try {
            entradas.forEach { extraer(z, it, temporal.resolve(it.name)) }
            val nombres = entradas.map { it.name }
            val enLaCopia = nombres.filter { it.startsWith("vault/") }.map { it.removePrefix("vault/") }

            // Primero lo que sobra: si la papelera falla, todavía no se ha escrito nada.
            val sobran = Files.walk(vault).use { rutas ->
                rutas.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                    .filter { vault.relativize(it).joinToString("/") !in enLaCopia }
                    .toList()
            }
            sobran.forEach { botar(it, papelera) }

            enLaCopia.forEach { ruta ->
                val final = prepararSitio(vault, ruta, papelera)
                reemplazar(temporal.resolve("vault/$ruta"), final)
            }
            // La lista de contactos vuelve como estaba: solo legible por el usuario.
            if (CONTACTOS in nombres) {
                Files.setPosixFilePermissions(temporal.resolve(CONTACTOS), PosixFilePermissions.fromString("rw-------"))
            }
            destino.sueltos()
                .filter { (nombre, _) -> nombre in nombres }
                .forEach { (nombre, archivo) ->
                    archivo.absoluteFile.parentFile.mkdirs()
                    reemplazar(temporal.resolve(nombre), archivo.toPath())
                }
        } finally {
            // Dentro solo hay archivos que extrajimos nosotros: no hay enlaces que seguir.
            temporal.toFile().deleteRecursively()
        }
    }
}

/** `datos.json`, `ajustes.json`, `contactos.json` o `vault/<ruta>` sin partes vacías, `.` ni `..`. */
private fun esDeCopia(nombre: String): Boolean {
    if (nombre == "datos.json" || nombre == "ajustes.json" || nombre == CONTACTOS) return true
    val partes = nombre.split('/')
    return partes.size > 1 && partes[0] == "vault" &&
        partes.none { it == "" || it == "." || it == ".." || '\u0000' in it }
}

/** Saca una entrada a [destino] y comprueba que sale tal como se guardó. */
private fun extraer(zip: ZipFile, entrada: ZipEntry, destino: Path) {
    Files.createDirectories(destino.parent)
    val crc = CRC32()
    CheckedInputStream(zip.getInputStream(entrada), crc).use { Files.copy(it, destino) }
    if (crc.value != entrada.crc) throw IOException("Copia dañada: ${entrada.name}")
}

/**
 * Deja libre el sitio de [ruta] dentro del vault: un enlace por el camino (que llevaría la escritura
 * fuera) o en el propio sitio, y una carpeta donde va un archivo, van a la papelera.
 */
private suspend fun prepararSitio(vault: Path, ruta: String, papelera: PapeleraSistema): Path {
    val partes = ruta.split('/')
    var actual = vault
    partes.dropLast(1).forEach {
        actual = actual.resolve(it)
        if (Files.isSymbolicLink(actual)) botar(actual, papelera)
        if (!Files.isDirectory(actual, NOFOLLOW_LINKS)) Files.createDirectory(actual)
    }
    val final = actual.resolve(partes.last())
    if (Files.isSymbolicLink(final) || Files.isDirectory(final, NOFOLLOW_LINKS)) botar(final, papelera)
    return final
}

private suspend fun botar(ruta: Path, papelera: PapeleraSistema) {
    if (!papelera.mandar(ruta.toFile())) throw IOException("No se pudo mandar a la papelera: $ruta")
}

/** Pone [origen] en [destino]; si ahí hay un enlace, se reemplaza el enlace, no a donde apunta. */
private fun reemplazar(origen: Path, destino: Path) {
    try {
        Files.move(origen, destino, ATOMIC_MOVE, REPLACE_EXISTING)
    } catch (e: AtomicMoveNotSupportedException) {
        // Los ajustes pueden estar en otro disco que las notas.
        Files.move(origen, destino, REPLACE_EXISTING)
    }
}

private fun escribirYRenombrar(destino: File, escribir: (Path) -> Unit) {
    val temporal = File(destino.path + ".tmp").toPath()
    try {
        escribir(temporal)
        // Que llegue al disco antes de renombrar: una USB se puede sacar en cualquier momento.
        FileChannel.open(temporal, WRITE).use { it.force(true) }
        Files.move(temporal, destino.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        // Si el renombrado fue bien ya no existe.
        temporal.toFile().delete()
    }
}

private fun ZipOutputStream.meter(nombre: String, origen: Path) {
    putNextEntry(ZipEntry(nombre).apply { time = Files.getLastModifiedTime(origen).toMillis() })
    Files.copy(origen, this)
    closeEntry()
}

/** Abre el zip y lee todas sus entradas; lanza si está roto o incompleto. */
private fun comprobar(zip: File) {
    ZipFile(zip).use { z ->
        for (entrada in z.entries()) {
            val leidos = z.getInputStream(entrada).use { it.transferTo(OutputStream.nullOutputStream()) }
            if (leidos != entrada.size) throw IOException("Copia dañada: ${entrada.name}")
        }
    }
}

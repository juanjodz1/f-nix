package com.fenixasistente.pc.respaldo

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Lo que se copia: la carpeta del vault entera, los recordatorios y los ajustes. */
data class Fuentes(val vault: File, val datos: File, val ajustes: File)

data class Copia(val fecha: LocalDate, val archivo: File)

private val NOMBRE_COPIA = Regex("""Fénix-(\d{4}-\d{2}-\d{2})\.zip""")
private const val DIARIAS = 7
private const val SEMANALES = 4

fun nombreCopia(fecha: LocalDate): String = "Fénix-$fecha.zip"

/**
 * Escribe la copia del día en [carpeta] (que nunca se crea) y la devuelve. Se escribe aparte y solo
 * se renombra cuando está entera y abre: si algo falla, la copia que ya había queda como estaba.
 */
fun hacerCopia(fuentes: Fuentes, carpeta: File, fecha: LocalDate): File {
    // Sin vault saldría una copia vacía que taparía la buena del mismo día.
    if (!fuentes.vault.isDirectory) throw IOException("No existe la carpeta de notas: ${fuentes.vault}")
    val destino = File(carpeta, nombreCopia(fecha))
    escribirYRenombrar(destino) { temporal ->
        ZipOutputStream(Files.newOutputStream(temporal)).use { zip ->
            // La carpeta elegida puede ser un enlace; los enlaces de dentro no se siguen.
            val vault = fuentes.vault.toPath().toRealPath()
            Files.walk(vault).use { rutas ->
                rutas.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }
                    .forEach { zip.meter("vault/" + vault.relativize(it).joinToString("/"), it) }
            }
            if (fuentes.datos.exists()) zip.meter("datos.json", fuentes.datos.toPath())
            if (fuentes.ajustes.exists()) zip.meter("ajustes.json", fuentes.ajustes.toPath())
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
    val semanales = copias.drop(DIARIAS)
        .distinctBy { it.fecha.with(DayOfWeek.MONDAY) }
        .take(SEMANALES)
    val guardadas = (copias.take(DIARIAS) + semanales).toSet()
    copias.filterNot { it in guardadas }.forEach { it.archivo.delete() }
    carpeta.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(".zip.tmp") }
        .forEach { it.delete() }
}

/** Pasa a [hacia] (que nunca se crea) las copias de [desde] que le falten; devuelve cuántas. */
fun sincronizar(desde: File, hacia: File): Int {
    val faltan = copiasEn(desde).map { it.archivo }.filterNot { File(hacia, it.name).exists() }
    faltan.forEach { origen ->
        escribirYRenombrar(File(hacia, origen.name)) { temporal ->
            Files.copy(origen.toPath(), temporal, REPLACE_EXISTING)
        }
    }
    return faltan.size
}

/** Una carpeta que ya existe y se puede escribir. Nunca crea nada: la USB puede no estar montada. */
fun carpetaUsable(c: File?): Boolean = c != null && c.isDirectory && Files.isWritable(c.toPath())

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

package com.fenixasistente.pc.archivos

import com.fenixasistente.app.herramientas.simplificar
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

private val RELLENO = setOf("el", "la", "los", "las", "un", "una", "mi", "mis", "de", "del", "archivo", "foto",
    "pdf", "documento", "carpeta")

/** Un nombre reducido a lo que se dice: sin tildes, signos, extensión ni palabras de relleno. */
internal fun claveNombre(t: String): String =
    simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").split(' ').filter { it.isNotBlank() && it !in RELLENO }
        .joinToString(" ")

private fun sinExtension(nombre: String) =
    if (nombre.startsWith(".") || '.' !in nombre) nombre else nombre.substringBeforeLast('.')

/**
 * Archivos o carpetas cuyo nombre encaja con lo dicho: exacto > empieza por > contiene (y, a igualdad, el más corto).
 * Solo dentro de [donde], sin ocultos ni proyectos.
 */
fun buscarPorNombre(dicho: String, donde: List<File>, zonas: Zonas, max: Int = 3, sueltos: List<File> = emptyList()): List<File> {
    val q = claveNombre(dicho)
    if (q.isEmpty()) return emptyList()
    val hallados = mutableListOf<Pair<Int, File>>()
    // [sueltos]: se miran solo ellos, sin entrar (p. ej. lo que está directo en la carpeta personal).
    for (f in sueltos) if (!f.name.startsWith(".") && zonas.tocable(f)) puntaje(q, f)?.let { hallados += it to f }
    for (raiz in donde.distinct()) {
        if (!raiz.isDirectory || !zonas.tocable(raiz)) continue
        Files.walkFileTree(raiz.toPath(), object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(d: Path, a: BasicFileAttributes): FileVisitResult {
                val f = d.toFile()
                if (d != raiz.toPath() && (f.name.startsWith(".") || File(f, ".git").exists())) return FileVisitResult.SKIP_SUBTREE
                if (d != raiz.toPath()) puntuar(f)
                return FileVisitResult.CONTINUE
            }
            override fun visitFile(p: Path, a: BasicFileAttributes): FileVisitResult {
                if (a.isRegularFile && !p.fileName.toString().startsWith(".")) puntuar(p.toFile())
                return FileVisitResult.CONTINUE
            }
            override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
            private fun puntuar(f: File) { puntaje(q, f)?.let { hallados += it to f } }
        })
    }
    return hallados.sortedWith(compareBy({ it.first }, { it.second.name.length })).map { it.second }.distinct().take(max)
}

/** 0 exacto, 1 empieza por, 2 contiene, null no encaja. Lo dicho puede traer la extensión («user1.dat») o no. */
private fun puntaje(q: String, f: File): Int? =
    listOf(claveNombre(sinExtension(f.name)), claveNombre(f.name)).minOf { k ->
        when { k == q -> 0; k.startsWith(q) -> 1; q in k -> 2; else -> 3 }
    }.takeIf { it < 3 }

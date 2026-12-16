package com.fenixasistente.pc.datos

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.DatoDao
import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.datos.NotaDao
import com.fenixasistente.pc.archivos.PapeleraSistema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.util.zip.CRC32

/** Carpeta del vault por defecto: ~/Obsidian/Fénix. */
fun carpetaVaultPorDefecto(casa: File) = File(casa, "Obsidian/Fénix")

private const val NOTAS = "Notas"
private const val SOBRE_MI = "Sobre mí.md"
private const val PREFIJO_DATO = "- "
private const val LARGO_NOMBRE = 60
private val PROHIBIDOS = Regex("[/\\\\:*?\"<>|#^\\[\\]\\p{Cntrl}]")

/** Id estable a partir de un texto (el nombre del archivo, o el dato y su número de aparición). */
private fun idDe(clave: String): Long = CRC32().apply { update(clave.toByteArray()) }.value

/**
 * Las notas y los datos de Fénix como archivos de un vault de Obsidian, para que Juan los vea y los corrija:
 * una nota por archivo en `Notas/`, y los datos en `Sobre mí.md` (una línea `- …` cada uno).
 * Todo se lee del disco en cada consulta: lo que Juan edite en Obsidian cuenta enseguida.
 * Borrar una nota la manda a la papelera; nunca se borra un archivo del todo.
 */
class VaultObsidian(
    private val carpeta: () -> File,
    private val papelera: PapeleraSistema,
) {
    private val candado = Mutex()

    private suspend fun <T> conCandado(bloque: suspend () -> T): T = candado.withLock { withContext(Dispatchers.IO) { bloque() } }

    private fun dirNotas() = File(carpeta(), NOTAS)
    private fun archivoSobreMi() = File(carpeta(), SOBRE_MI)
    private fun archivosNotas(): List<File> =
        dirNotas().listFiles { f -> f.isFile && f.name.endsWith(".md") && !f.name.startsWith(".") }.orEmpty().toList()

    /** Nada de Fénix todavía en el vault (para la migración). */
    fun vacio(): Boolean = archivosNotas().isEmpty() && !archivoSobreMi().exists()

    val notas: NotaDao = object : NotaDao {
        override suspend fun insertar(n: Nota): Long = conCandado {
            val dir = dirNotas().apply { mkdirs() }
            val base = nombreNota(n)
            var f = File(dir, "$base.md")
            var i = 2
            while (f.exists()) f = File(dir, "$base ${i++}.md")
            escribir(f, n.texto.trim() + "\n")
            f.setLastModified(n.creada)
            idDe(f.name)
        }

        override suspend fun todos(): List<Nota> = conCandado {
            archivosNotas()
                .map { f -> Nota(id = idDe(f.name), texto = f.readText().trim(), creada = f.lastModified()) }
                .filter { it.texto.isNotEmpty() }
                .sortedWith(compareByDescending<Nota> { it.creada }.thenByDescending { it.id })
        }

        override suspend fun borrar(id: Long) {
            conCandado { archivosNotas().firstOrNull { idDe(it.name) == id }?.let { papelera.mandar(it) } }
        }
    }

    val datos: DatoDao = object : DatoDao {
        override suspend fun insertar(d: Dato): Long = conCandado {
            val f = archivoSobreMi()
            val antes = if (f.exists()) f.readText() else ""
            val linea = PREFIJO_DATO + d.texto.replace(Regex("\\s+"), " ").trim()
            val sep = if (antes.isEmpty() || antes.endsWith("\n")) "" else "\n"
            carpeta().mkdirs()
            escribir(f, antes + sep + linea + "\n")
            leerDatos(antes + sep + linea + "\n").last().id
        }

        override suspend fun todos(): List<Dato> = conCandado {
            val f = archivoSobreMi()
            if (f.exists()) leerDatos(f.readText()).reversed() else emptyList()
        }

        override suspend fun borrar(id: Long) {
            conCandado {
                val f = archivoSobreMi()
                if (!f.exists()) return@conCandado
                val lineas = f.readText().split("\n")
                val vistos = mutableMapOf<String, Int>()
                val quedan = lineas.filter { l ->
                    if (!l.startsWith(PREFIJO_DATO)) return@filter true
                    val t = l.removePrefix(PREFIJO_DATO).trim()
                    val n = vistos.merge(t, 1, Int::plus)!!
                    idDe("$t#$n") != id
                }
                if (quedan.size != lineas.size) escribir(f, quedan.joinToString("\n"))
            }
        }
    }

    /** Datos en el orden del archivo (el más viejo primero); `creado` es su posición. */
    private fun leerDatos(texto: String): List<Dato> {
        val vistos = mutableMapOf<String, Int>()
        return texto.split("\n").filter { it.startsWith(PREFIJO_DATO) }
            .map { it.removePrefix(PREFIJO_DATO).trim() }.filter { it.isNotEmpty() }
            .mapIndexed { i, t ->
                val n = vistos.merge(t, 1, Int::plus)!!
                Dato(id = idDe("$t#$n"), texto = t, creado = i.toLong())
            }
    }

    /** «2026-12-16 comprar leche»: fecha y primeras palabras, sin caracteres que rompan el nombre, de 60 letras o menos. */
    private fun nombreNota(n: Nota): String {
        val fecha = Instant.ofEpochMilli(n.creada).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val limpio = n.texto.replace(PROHIBIDOS, " ").replace(Regex("\\s+"), " ").trim()
        val cabe = LARGO_NOMBRE - fecha.length - 1
        val palabras = StringBuilder()
        var i = 0
        while (i < limpio.length) {
            val cp = limpio.codePointAt(i)
            val c = String(Character.toChars(cp))
            if (palabras.length + c.length > cabe) break
            palabras.append(c)
            i += c.length
        }
        val resto = palabras.toString().trim().trimEnd('.').trim().ifEmpty { "nota" }
        return "$fecha $resto"
    }

    /** Escribe entero o nada: archivo temporal al lado y luego se cambia de nombre. */
    private fun escribir(f: File, contenido: String) {
        val tmp = File(f.parentFile, ".${f.name}.tmp")
        tmp.writeText(contenido)
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

package com.fenixasistente.pc.correo

import com.fenixasistente.app.herramientas.simplificar
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDate

/** Una dirección de correo: la única forma de una dirección que Fénix acepta. */
internal val DIRECCION = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")

/** Palabras que no ayudan a distinguir a alguien («mi jefe» → «jefe»). */
private val RELLENO = setOf(
    "mi", "mis", "el", "la", "los", "las", "de", "del", "a", "al", "my", "the", "to", "of",
    "mon", "ma", "mes", "le", "les", "du", "il", "lo", "gli", "di", "mio", "mia", "miei", "mie",
)

/** Las palabras que identifican un nombre; vacío si solo tiene relleno. */
internal fun palabrasDeNombre(nombre: String): Set<String> =
    simplificar(nombre).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet() - RELLENO

data class Contacto(val nombre: String, val correo: String, val desde: LocalDate)

/**
 * La lista de contactos (`contactos.json`, solo legible por el usuario). Es el único sitio, además de una dirección
 * dictada en la orden, de donde sale a quién se manda un correo: nunca de las notas libres.
 * Se lee del disco en cada consulta y se escribe entera o nada.
 */
class Contactos(private val archivo: File) {
    fun existe(): Boolean = archivo.exists()

    @Synchronized
    fun todos(): List<Contacto> = try {
        leer()
    } catch (e: Exception) {
        System.err.println("No pude leer ${archivo.name}: ${e.message}")
        emptyList()
    }

    /** Los contactos cuyo nombre lleva todas las palabras de [quien]; si alguno es exactamente [quien], solo esos. */
    fun buscar(quien: String): List<Contacto> {
        val claves = palabrasDeNombre(quien)
        if (claves.isEmpty()) return emptyList()
        val hallados = todos().filter { palabrasDeNombre(it.nombre).containsAll(claves) }
        return hallados.filter { palabrasDeNombre(it.nombre) == claves }.ifEmpty { hallados }
    }

    /** Agrega [c]; si ya había alguien con ese nombre, lo reemplaza. */
    @Synchronized
    fun agregar(c: Contacto) = guardar(leer().filterNot { mismoNombre(it.nombre, c.nombre) } + c)

    @Synchronized
    fun quitar(nombre: String) = guardar(leer().filterNot { mismoNombre(it.nombre, nombre) })

    private fun mismoNombre(a: String, b: String) = palabrasDeNombre(a) == palabrasDeNombre(b)

    /**
     * Sin archivo, vacío. Si está dañado se aparta como `.roto` y se lee vacío. Si no se puede leer del disco, lanza:
     * así [agregar] no escribe encima de una lista que no vio.
     */
    private fun leer(): List<Contacto> {
        if (!archivo.exists()) return emptyList()
        val texto = archivo.readText()
        return try {
            Json.parseToJsonElement(texto).jsonArray.map { e ->
                val o = e.jsonObject
                fun t(k: String) = o.getValue(k).jsonPrimitive.content
                // La fecha es solo informativa: si falta o está mal, no se pierde la lista por ella.
                val desde = runCatching { LocalDate.parse(t("desde")) }.getOrElse { LocalDate.now() }
                Contacto(t("nombre"), t("correo"), desde)
            }.filter { DIRECCION.matches(it.correo) }
        } catch (e: Exception) {
            val roto = File(archivo.path + ".roto")
            Files.move(archivo.toPath(), roto.toPath(), StandardCopyOption.REPLACE_EXISTING)
            System.err.println("${archivo.name} estaba dañado; lo aparté como ${roto.name} (${e.message})")
            emptyList()
        }
    }

    private fun guardar(lista: List<Contacto>) {
        val json = JsonArray(lista.map {
            buildJsonObject { put("nombre", it.nombre); put("correo", it.correo); put("desde", it.desde.toString()) }
        })
        val carpeta = archivo.absoluteFile.parentFile
        carpeta.mkdirs()
        val permisos = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
        val tmp = Files.createTempFile(carpeta.toPath(), ".contactos", ".tmp", permisos)
        try {
            Files.writeString(tmp, json.toString())
            Files.move(tmp, archivo.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }
}

/** Cómo se dicen los signos de una dirección en los cuatro idiomas. */
private val SIGNOS = mapOf(
    "arroba" to "@", "chiocciola" to "@", "arobase" to "@", "at" to "@",
    "punto" to ".", "dot" to ".", "point" to ".",
    "guion" to "-", "dash" to "-", "trattino" to "-", "tiret" to "-", "underscore" to "_",
)
private val GUION_BAJO = Regex("(?<!\\S)(?:gui[oó]n bajo|trattino basso|tiret bas)(?!\\S)", RegexOption.IGNORE_CASE)

/** Las palabras de [t] con los signos en su sitio: «mamá arroba gmail punto com» → «mamá @ gmail . com». */
private fun conSignos(t: String) = t.replace(GUION_BAJO, "underscore").split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
    .joinToString(" ") { SIGNOS[simplificar(it)] ?: it }

/** La dirección que se dictó o escribió en [t] (minúsculas, sin tildes); null si no queda una dirección válida. */
fun correoDictado(t: String): String? =
    simplificar(conSignos(t)).replace(" ", "").trimEnd('.').takeIf(DIRECCION::matches)

/**
 * Como [correoDictado], pero solo junta lo que rodea a los signos: «Ana a ana arroba x punto com» → «Ana a ana@x.com».
 * Las palabras sueltas no se pegan a la dirección.
 */
internal fun unirSignos(t: String): String {
    if ('@' in t) return t.trim()
    return conSignos(t).replace(Regex(" ?([@._-]) ?"), "$1").trimEnd('.')
        .split(" ").joinToString(" ") { if ('@' in it) simplificar(it) else it }
}

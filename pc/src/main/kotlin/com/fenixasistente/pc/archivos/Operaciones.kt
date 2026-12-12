package com.fenixasistente.pc.archivos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.time.Instant

/** Tamaño y fecha de un archivo: si cambian entre el plan y el «sí», ese paso no se hace. */
data class Firma(val bytes: Long, val modificado: Long)

fun firma(f: File) = Firma(f.length(), f.lastModified())

private fun coincide(f: File, firma: Firma) =
    if (f.isDirectory) true else f.isFile && firma(f) == firma

/** Un paso de una operación sobre archivos (rutas absolutas). */
sealed interface Paso {
    data class Mover(val origen: String, val destino: String, val firma: Firma) : Paso
    data class CrearCarpeta(val ruta: String) : Paso
    data class CrearArchivo(val ruta: String, val contenido: String) : Paso
    /** [carpetaEntera]: Juan pidió botar esa carpeta con lo que tenga; si no, solo se bota si sigue vacía. */
    data class Papelera(val ruta: String, val firma: Firma, val quedaCon: String? = null, val firmaQueda: Firma? = null,
                        val carpetaEntera: Boolean = false) : Paso
}

sealed interface Planeado {
    data class Listo(val pasos: List<Paso>) : Planeado
    data class Rechazado(val motivo: String) : Planeado
}

private val EXT_DOBLES = listOf(".tar.gz", ".tar.xz", ".tar.bz2", ".tar.zst", ".pkg.tar.zst")

/** Parte «foto (1).tar.gz» en («foto (1)», «.tar.gz»). */
internal fun partirNombre(nombre: String): Pair<String, String> {
    EXT_DOBLES.firstOrNull { nombre.lowercase().endsWith(it) && nombre.length > it.length }
        ?.let { return nombre.dropLast(it.length) to nombre.takeLast(it.length) }
    val i = nombre.lastIndexOf('.')
    return if (i <= 0) nombre to "" else nombre.substring(0, i) to nombre.substring(i)
}

/** [f] si está libre; si no, «nombre (2).ext», «(3)»… Nunca devuelve algo que exista o esté en [ocupados]. */
fun destinoLibre(f: File, ocupados: Set<File> = emptySet()): File {
    fun libre(x: File) = !x.exists() && !Files.isSymbolicLink(x.toPath()) && x !in ocupados
    if (libre(f)) return f
    val (base, ext) = partirNombre(f.name)
    var n = 2
    while (true) {
        val x = File(f.parentFile, "$base ($n)$ext")
        if (libre(x)) return x
        n++
    }
}

/** Plan para mover [origen] a [carpetaDestino] (con [nuevoNombre] si se renombra). */
fun planMover(origen: File, carpetaDestino: File, nuevoNombre: String? = null, zonas: Zonas): Planeado {
    if (!origen.exists()) return Planeado.Rechazado("No encontré ${origen.name}.")
    if (!zonas.movible(origen)) return Planeado.Rechazado("${origen.name} no lo puedo mover: es de un programa, está oculto o fuera de tu carpeta.")
    if (!zonas.tocable(carpetaDestino)) return Planeado.Rechazado("No puedo poner cosas en ${carpetaDestino.name}.")
    if (carpetaDestino.exists() && !carpetaDestino.isDirectory) return Planeado.Rechazado("${carpetaDestino.name} no es una carpeta.")
    val o = origen.canonicalFile
    val d = carpetaDestino.canonicalFile
    if (origen.isDirectory && (d == o || d.path.startsWith(o.path + File.separator)))
        return Planeado.Rechazado("No puedo meter una carpeta dentro de sí misma.")
    val nombre = nuevoNombre?.trim()?.takeIf { it.isNotEmpty() } ?: origen.name
    if (nombre.contains('/') || nombre.startsWith(".")) return Planeado.Rechazado("Ese nombre no sirve: $nombre.")
    val pretendido = File(d, nombre)
    if (pretendido.canonicalFile == o) return Planeado.Rechazado("${origen.name} ya está ahí con ese nombre.")
    val pasos = mutableListOf<Paso>()
    if (!d.exists()) pasos += Paso.CrearCarpeta(d.path)
    pasos += Paso.Mover(o.path, destinoLibre(pretendido).path, firma(o))
    return Planeado.Listo(pasos)
}

/** Lo que pasó al ejecutar: cuántos pasos se hicieron, cuáles se saltaron y qué tuvo que cambiar de nombre. */
data class Informe(val hechos: Int, val saltados: List<String>, val renombrados: List<Pair<String, String>>)

/** Hace los pasos con cuidado y guarda lo hecho en [registro] para poder deshacerlo. */
class Ejecutor(
    private val registro: File,
    private val papelera: PapeleraSistema,
    private val carpetaPapelera: File,
    private val ahora: () -> Instant = Instant::now,
) {
    suspend fun ejecutar(pasos: List<Paso>, descripcion: String): Informe {
        val inicio = ahora()
        val hechos = mutableListOf<Paso>()
        val saltados = mutableListOf<String>()
        val renombrados = mutableListOf<Pair<String, String>>()
        for (p in pasos) {
            when (p) {
                is Paso.CrearCarpeta -> {
                    val f = File(p.ruta)
                    if (!f.isDirectory) { if (f.mkdirs()) hechos += p else saltados += f.name }
                }
                is Paso.CrearArchivo -> {
                    val f = File(p.ruta)
                    if (f.exists() || runCatching { f.parentFile.mkdirs(); f.writeText(p.contenido) }.isFailure) saltados += f.name
                    else hechos += p
                }
                is Paso.Mover -> {
                    val o = File(p.origen)
                    if (!o.exists() || !coincide(o, p.firma)) { saltados += o.name; continue }
                    val pedido = File(p.destino)
                    val destino = destinoLibre(pedido)
                    if (destino != pedido) renombrados += pedido.name to destino.name
                    if (runCatching { Files.move(o.toPath(), destino.toPath()) }.isSuccess) {
                        hechos += p.copy(destino = destino.path)
                    } else saltados += o.name
                }
                is Paso.Papelera -> {
                    val f = File(p.ruta)
                    val quedaBien = p.quedaCon == null ||
                        (File(p.quedaCon).isFile && p.firmaQueda != null && coincide(File(p.quedaCon), p.firmaQueda))
                    // Una carpeta solo va a la papelera si sigue vacía (solo se botan carpetas vacías).
                    val carpetaConCosas = !p.carpetaEntera && f.isDirectory && f.list()?.isEmpty() != true
                    if (!f.exists() || carpetaConCosas || !coincide(f, p.firma) || !quedaBien || !papelera.mandar(f)) saltados += f.name
                    else hechos += p
                }
            }
        }
        if (hechos.isNotEmpty()) guardar(descripcion, inicio, ahora(), hechos)
        return Informe(hechos.size, saltados, renombrados)
    }

    /** Deshace la última operación guardada. */
    fun deshacer(): String {
        val datos = runCatching { Json.parseToJsonElement(registro.readText()).jsonObject }.getOrNull()
            ?: return "No hay nada que deshacer."
        val inicio = Instant.ofEpochMilli(datos["inicio"]!!.jsonPrimitive.long)
        val fin = datos["fin"]?.jsonPrimitive?.long?.let(Instant::ofEpochMilli) ?: Instant.now()
        val pasos = datos["pasos"]!!.jsonArray.map { leerPaso(it.jsonObject) }
        val indice = IndicePapelera(carpetaPapelera)
        var devueltos = 0
        var borrados = 0
        val fallos = mutableListOf<String>()
        for (p in pasos.asReversed()) {
            when (p) {
                is Paso.Mover -> {
                    val o = File(p.origen)
                    val d = File(p.destino)
                    if (!o.exists() && d.exists() &&
                        runCatching { o.parentFile.mkdirs(); Files.move(d.toPath(), o.toPath()) }.isSuccess) devueltos++
                    else fallos += o.name
                }
                is Paso.CrearCarpeta -> File(p.ruta).let { if (it.isDirectory && it.list()?.isEmpty() == true && it.delete()) borrados++ }
                is Paso.CrearArchivo -> {
                    val f = File(p.ruta)
                    if (f.isFile && runCatching { f.readText() }.getOrNull() == p.contenido && f.delete()) borrados++
                    else if (f.exists()) fallos += f.name
                }
                is Paso.Papelera -> if (indice.restaurar(File(p.ruta), inicio, fin)) devueltos++ else fallos += File(p.ruta).name
            }
        }
        registro.delete()
        val partes = mutableListOf<String>()
        if (devueltos > 0) partes += if (devueltos == 1) "volvió 1 archivo a su sitio" else "volvieron $devueltos archivos a su sitio"
        if (borrados > 0 && devueltos == 0) partes += "quité lo que había creado"
        val base = if (partes.isEmpty()) "" else "Deshice: ${partes.joinToString(" y ")}."
        val fallo = if (fallos.isEmpty()) "" else "No pude devolver: ${fallos.distinct().joinToString(", ")}."
        return listOf(base, fallo).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "No había nada que deshacer." }
    }

    private fun guardar(descripcion: String, inicio: Instant, fin: Instant, pasos: List<Paso>) {
        registro.parentFile?.mkdirs()
        val json = buildJsonObject {
            put("descripcion", descripcion)
            put("inicio", inicio.toEpochMilli())
            put("fin", fin.toEpochMilli())
            put("pasos", buildJsonArray { pasos.forEach { add(escribirPaso(it)) } })
        }
        val tmp = File(registro.path + ".tmp")
        tmp.writeText(json.toString())
        Files.move(tmp.toPath(), registro.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun escribirPaso(p: Paso): JsonObject = buildJsonObject {
    when (p) {
        is Paso.Mover -> { put("tipo", "mover"); put("origen", p.origen); put("destino", p.destino); firma(p.firma) }
        is Paso.CrearCarpeta -> { put("tipo", "carpeta"); put("ruta", p.ruta) }
        is Paso.CrearArchivo -> { put("tipo", "archivo"); put("ruta", p.ruta); put("contenido", p.contenido) }
        is Paso.Papelera -> { put("tipo", "papelera"); put("ruta", p.ruta); firma(p.firma) }
    }
}

private fun kotlinx.serialization.json.JsonObjectBuilder.firma(f: Firma) {
    put("bytes", f.bytes); put("modificado", f.modificado)
}

private fun leerPaso(o: JsonObject): Paso {
    fun t(k: String) = o[k]!!.jsonPrimitive.content
    fun f() = Firma(o["bytes"]!!.jsonPrimitive.long, o["modificado"]!!.jsonPrimitive.long)
    return when (t("tipo")) {
        "mover" -> Paso.Mover(t("origen"), t("destino"), f())
        "carpeta" -> Paso.CrearCarpeta(t("ruta"))
        "archivo" -> Paso.CrearArchivo(t("ruta"), t("contenido"))
        else -> Paso.Papelera(t("ruta"), f())
    }
}

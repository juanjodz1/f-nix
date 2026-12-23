package com.fenixasistente.pc.archivos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.elegir
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
fun planMover(origen: File, carpetaDestino: File, nuevoNombre: String? = null, zonas: Zonas, idioma: Idioma = Idioma.ES): Planeado {
    fun no(es: String, it: String, fr: String, en: String) = Planeado.Rechazado(idioma.elegir(es, it, fr, en))
    val n = origen.name
    if (!origen.exists()) return no("No encontré $n.", "Non ho trovato $n.", "Je n'ai pas trouvé $n.", "I couldn't find $n.")
    if (!zonas.movible(origen)) return no(
        "$n no lo puedo mover: es de un programa, está oculto o fuera de tu carpeta.",
        "$n non posso spostarlo: è di un programma, è nascosto o fuori dalla tua cartella.",
        "Je ne peux pas déplacer $n : il appartient à un programme, il est caché ou hors de ton dossier.",
        "I can't move $n: it belongs to a program, it's hidden, or it's outside your folder.",
    )
    val dn = carpetaDestino.name
    if (!zonas.tocable(carpetaDestino)) return no("No puedo poner cosas en $dn.", "Non posso mettere cose in $dn.",
        "Je ne peux rien mettre dans $dn.", "I can't put things in $dn.")
    if (carpetaDestino.exists() && !carpetaDestino.isDirectory) return no("$dn no es una carpeta.", "$dn non è una cartella.",
        "$dn n'est pas un dossier.", "$dn isn't a folder.")
    val o = origen.canonicalFile
    val d = carpetaDestino.canonicalFile
    if (origen.isDirectory && (d == o || d.path.startsWith(o.path + File.separator)))
        return no("No puedo meter una carpeta dentro de sí misma.", "Non posso mettere una cartella dentro se stessa.",
            "Je ne peux pas mettre un dossier dans lui-même.", "I can't put a folder inside itself.")
    val nombre = nuevoNombre?.trim()?.takeIf { it.isNotEmpty() } ?: origen.name
    if (nombre.contains('/') || nombre.startsWith(".")) return no("Ese nombre no sirve: $nombre.", "Quel nome non va bene: $nombre.",
        "Ce nom ne marche pas : $nombre.", "That name won't work: $nombre.")
    val pretendido = File(d, nombre)
    if (pretendido.canonicalFile == o) return no("$n ya está ahí con ese nombre.", "$n è già lì con quel nome.",
        "$n est déjà là avec ce nom.", "$n is already there with that name.")
    val pasos = mutableListOf<Paso>()
    if (!d.exists()) pasos += Paso.CrearCarpeta(d.path)
    pasos += Paso.Mover(o.path, destinoLibre(pretendido).path, firma(o))
    return Planeado.Listo(pasos)
}

/** Lo que pasó al ejecutar: cuántos pasos se hicieron, cuáles se saltaron y qué tuvo que cambiar de nombre. */
data class Informe(val hechos: Int, val saltados: List<String>, val renombrados: List<Pair<String, String>>)

/** La operación que «deshaz» desharía ahora: sus pasos (null si se va a rechazar) y cuál es. */
class PorDeshacer(val pasos: List<Paso>?, internal val entrada: JsonObject)

/** Cuántas operaciones se pueden deshacer. */
private const val MAXIMO = 10

/**
 * Hace los pasos con cuidado y guarda en [registro] las últimas operaciones (la más nueva al final) para deshacerlas.
 * [anterior] es el registro de una sola operación de antes: se pasa a [registro] la primera vez.
 */
class Ejecutor(
    private val registro: File,
    private val papelera: PapeleraSistema,
    private val carpetaPapelera: File,
    private val ahora: () -> Instant = Instant::now,
    private val anterior: File = File(registro.parentFile, "ultima-operacion.json"),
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

    /** La operación más nueva, sin tocar nada; null si no hay ninguna. */
    @Synchronized
    fun porDeshacer(zonas: Zonas): PorDeshacer? {
        val datos = leerDiario().lastOrNull() ?: return null
        return PorDeshacer(leerEntrada(datos, zonas)?.third, datos)
    }

    /** Fechas y pasos de una entrada; null si no se entiende o toca algo fuera de [zonas]. */
    private fun leerEntrada(datos: JsonObject, zonas: Zonas): Triple<Instant, Instant, List<Paso>>? = runCatching {
        val inicio = Instant.ofEpochMilli(datos["inicio"]!!.jsonPrimitive.long)
        val fin = datos["fin"]?.jsonPrimitive?.long?.let(Instant::ofEpochMilli) ?: Instant.now()
        Triple(inicio, fin, datos["pasos"]!!.jsonArray.map { leerPaso(it.jsonObject) })
    }.getOrNull()?.takeIf { leida -> leida.third.all { p -> rutas(p).all { zonas.tocable(File(it)) } } }

    /**
     * Deshace la operación más nueva y la quita de la lista. Si algún paso toca algo fuera de [zonas] (el registro es un
     * archivo: no se le cree sin mirar), no hace nada de ella. [esperada]: si la más nueva ya es otra, no hace nada.
     */
    @Synchronized
    fun deshacer(zonas: Zonas, idioma: Idioma = Idioma.ES, esperada: PorDeshacer? = null): String {
        val diario = leerDiario()
        val datos = diario.lastOrNull()
            ?: return idioma.elegir("No hay nada que deshacer.", "Non c'è niente da annullare.", "Il n'y a rien à annuler.", "There's nothing to undo.")
        if (esperada != null && esperada.entrada != datos) return idioma.elegir(
            "No deshice nada: desde que te pregunté hice otra cosa. Dímelo otra vez.",
            "Non ho annullato niente: da quando te l'ho chiesto ho fatto altro. Dimmelo di nuovo.",
            "Je n'ai rien annulé : j'ai fait autre chose depuis ma question. Redis-le-moi.",
            "I didn't undo anything: I did something else since I asked. Tell me again.",
        )
        val resto = diario.dropLast(1)
        val leida = leerEntrada(datos, zonas)
        if (leida == null) {
            escribirDiario(resto)
            return idioma.elegir(
                "No deshice lo último: toca algo que no puedo cambiar. Lo quité de la lista.",
                "Non ho annullato l'ultima operazione: tocca qualcosa che non posso cambiare. L'ho tolta dall'elenco.",
                "Je n'ai pas annulé la dernière opération : elle touche quelque chose que je ne peux pas modifier. Je l'ai retirée de la liste.",
                "I didn't undo the last one: it touches something I can't change. I removed it from the list.",
            )
        }
        val (inicio, fin, pasos) = leida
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
        escribirDiario(resto)
        val partes = mutableListOf<String>()
        if (devueltos > 0) partes += if (devueltos == 1) idioma.elegir("volvió 1 archivo a su sitio", "1 file è tornato al suo posto",
            "1 fichier est revenu à sa place", "1 file went back to where it was")
        else idioma.elegir("volvieron $devueltos archivos a su sitio", "$devueltos file sono tornati al loro posto",
            "$devueltos fichiers sont revenus à leur place", "$devueltos files went back to where they were")
        if (borrados > 0 && devueltos == 0) partes += idioma.elegir("quité lo que había creado", "ho tolto quello che avevo creato",
            "j'ai enlevé ce que j'avais créé", "I removed what I had created")
        val base = if (partes.isEmpty()) "" else
            idioma.elegir("Deshice: ", "Annullato: ", "Annulé : ", "Undone: ") + partes.joinToString(idioma.elegir(" y ", " e ", " et ", " and ")) + "."
        val fallo = if (fallos.isEmpty()) "" else idioma.elegir("No pude devolver: ", "Non sono riuscito a rimettere: ",
            "Je n'ai pas pu remettre : ", "I couldn't put back: ") + fallos.distinct().joinToString(", ") + "."
        return listOf(base, fallo).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty {
            idioma.elegir("No había nada que deshacer.", "Non c'era niente da annullare.", "Il n'y avait rien à annuler.", "There was nothing to undo.")
        }
    }

    @Synchronized
    private fun guardar(descripcion: String, inicio: Instant, fin: Instant, pasos: List<Paso>) {
        val nueva = buildJsonObject {
            put("descripcion", descripcion)
            put("inicio", inicio.toEpochMilli())
            put("fin", fin.toEpochMilli())
            put("pasos", buildJsonArray { pasos.forEach { add(escribirPaso(it)) } })
        }
        escribirDiario((leerDiario() + nueva).takeLast(MAXIMO))
    }

    private fun leerDiario(): List<JsonObject> {
        if (anterior.isFile) {
            val vieja = runCatching { Json.parseToJsonElement(anterior.readText()).jsonObject }.getOrNull()
            // Dañado: se aparta, no se borra.
            if (vieja == null) anterior.renameTo(File(anterior.path + ".roto"))
            else {
                if (!registro.exists()) escribirDiario(listOf(vieja))
                anterior.delete()
            }
        }
        if (!registro.exists()) return emptyList()
        return runCatching { Json.parseToJsonElement(registro.readText()).jsonArray.map { it.jsonObject } }.getOrElse {
            // Dañado: se aparta para no escribirle encima.
            registro.renameTo(File(registro.path + ".roto"))
            System.err.println("${registro.name} estaba dañado; lo aparté (${it.message})")
            emptyList()
        }
    }

    private fun escribirDiario(operaciones: List<JsonObject>) {
        registro.parentFile?.mkdirs()
        val tmp = File(registro.path + ".tmp")
        tmp.writeText(JsonArray(operaciones).toString())
        Files.move(tmp.toPath(), registro.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun rutas(p: Paso): List<String> = when (p) {
    is Paso.Mover -> listOf(p.origen, p.destino)
    is Paso.CrearCarpeta -> listOf(p.ruta)
    is Paso.CrearArchivo -> listOf(p.ruta)
    is Paso.Papelera -> listOf(p.ruta)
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

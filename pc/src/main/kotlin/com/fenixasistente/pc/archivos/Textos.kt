package com.fenixasistente.pc.archivos

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.elegir
import java.io.File

private const val MAX_LINEAS = 15

/** «0 B», «1,5 KB», «2,3 GB» (base 1024, una cifra decimal). En inglés con punto; en francés con coma y «o/Ko/Mo». */
fun tamanoLegible(bytes: Long, idioma: Idioma = Idioma.ES): String {
    val unidades = if (idioma == Idioma.FR) listOf("o", "Ko", "Mo", "Go", "To") else listOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < unidades.lastIndex) { v /= 1024; i++ }
    if (i == 0) return "$bytes ${unidades[0]}"
    val redondo = Math.round(v * 10) / 10.0
    val punto = "%.1f".format(java.util.Locale.ROOT, redondo)
    val texto = if (redondo == Math.floor(redondo)) redondo.toLong().toString()
    else if (idioma == Idioma.EN) punto else punto.replace('.', ',')
    return "$texto ${unidades[i]}"
}

/** Lo que Fénix dice tras escanear. */
fun lecturaEscaneo(e: Escaneo, idioma: Idioma = Idioma.ES): String {
    val previo = if (e.incompleto) idioma.elegir("Revisé hasta donde alcancé. ", "Ho controllato fin dove ho potuto. ",
        "J'ai vérifié autant que j'ai pu. ", "I checked as far as I could. ") else ""
    if (e.hallazgos.isEmpty()) return previo + idioma.elegir("Todo limpio.", "Tutto pulito.", "Tout est propre.", "All clean.")
    val r = e.hallazgos.count { it.motivo == Motivo.REPETIDO }
    val b = e.hallazgos.size - r
    val partes = buildList {
        if (r > 0) add(if (r == 1) idioma.elegir("1 repetido", "1 doppione", "1 doublon", "1 duplicate")
            else idioma.elegir("$r repetidos", "$r doppioni", "$r doublons", "$r duplicates"))
        if (b > 0) add(if (b == 1) idioma.elegir("1 de basura", "1 di spazzatura", "1 fichier inutile", "1 junk file")
            else idioma.elegir("$b de basura", "$b di spazzatura", "$b fichiers inutiles", "$b junk files"))
    }
    val y = idioma.elegir(" y ", " e ", " et ", " and ")
    val pregunta = if (e.hallazgos.size == 1) idioma.elegir("¿Lo mando a la papelera?", "Lo sposto nel cestino?",
        "Je le mets à la corbeille ?", "Should I move it to the trash?")
    else idioma.elegir("¿Los mando a la papelera?", "Li sposto nel cestino?", "Je les mets à la corbeille ?", "Should I move them to the trash?")
    val encontre = idioma.elegir("Encontré", "Ho trovato", "J'ai trouvé", "I found")
    return "$previo$encontre ${partes.joinToString(y)}, ${tamanoLegible(e.bytes, idioma)}. $pregunta"
}

private fun relativa(f: File, home: File): String =
    runCatching { home.toPath().relativize(f.toPath()).toString() }.getOrDefault(f.path).ifEmpty { f.path }

private fun cortar(lineas: List<String>, idioma: Idioma): String {
    if (lineas.size <= MAX_LINEAS) return lineas.joinToString("\n")
    val n = lineas.size - MAX_LINEAS
    return (lineas.take(MAX_LINEAS) + idioma.elegir("…y $n más", "…e altri $n", "…et $n de plus", "…and $n more")).joinToString("\n")
}

/** El detalle del escaneo para la tarjeta del globo: lo más pesado primero. */
fun tarjetaEscaneo(e: Escaneo, home: File, idioma: Idioma = Idioma.ES): String = cortar(
    e.hallazgos.sortedByDescending { it.bytes }.map { h ->
        val queda = h.quedaCon?.let { idioma.elegir(" (queda ", " (resta ", " (reste ", " (keeps ") + relativa(it, home) + ")" } ?: ""
        "${relativa(h.archivo, home)} · ${h.motivo.textoEn(idioma)} · ${tamanoLegible(h.bytes, idioma)}$queda"
    },
    idioma,
)

/** El detalle de un plan para la tarjeta; con varios movimientos, primero un resumen por carpeta destino. */
fun tarjetaPasos(pasos: List<Paso>, home: File, idioma: Idioma = Idioma.ES): String {
    val movidos = pasos.filterIsInstance<Paso.Mover>()
    val resumen = if (movidos.size < 2) emptyList() else listOf(
        idioma.elegir("${movidos.size} archivos: ", "${movidos.size} file: ", "${movidos.size} fichiers : ", "${movidos.size} files: ") + movidos.groupBy { File(it.destino).parentFile.name }
            .entries.sortedByDescending { it.value.size }.joinToString(", ") { "${it.value.size} → ${it.key}" }
    )
    val lineas = pasos.map { p ->
        when (p) {
            is Paso.Mover -> idioma.elegir("mover ", "sposta ", "déplacer ", "move ") +
                "${relativa(File(p.origen), home)} → ${relativa(File(p.destino), home)}"
            is Paso.CrearCarpeta -> idioma.elegir("crear carpeta ", "crea cartella ", "créer le dossier ", "create folder ") +
                relativa(File(p.ruta), home)
            is Paso.CrearArchivo -> idioma.elegir("crear archivo ", "crea file ", "créer le fichier ", "create file ") +
                relativa(File(p.ruta), home)
            is Paso.Papelera -> idioma.elegir("a la papelera ", "nel cestino ", "à la corbeille ", "to the trash ") +
                relativa(File(p.ruta), home)
        }
    }
    return cortar(resumen + lineas, idioma)
}

/** Cada hallazgo a la papelera; las carpetas vacías al final. */
fun pasosLimpieza(e: Escaneo): List<Paso> = e.hallazgos.sortedBy { it.motivo == Motivo.CARPETA_VACIA }.map { h ->
    Paso.Papelera(h.archivo.path, firma(h.archivo), h.quedaCon?.path, h.quedaCon?.let(::firma))
}

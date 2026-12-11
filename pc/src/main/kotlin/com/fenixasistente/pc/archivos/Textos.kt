package com.fenixasistente.pc.archivos

import java.io.File

private const val MAX_LINEAS = 15

/** «0 B», «1,5 KB», «2,3 GB» (base 1024, una cifra decimal con coma). */
fun tamanoLegible(bytes: Long): String {
    val unidades = listOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < unidades.lastIndex) { v /= 1024; i++ }
    if (i == 0) return "$bytes B"
    val redondo = Math.round(v * 10) / 10.0
    val texto = if (redondo == Math.floor(redondo)) redondo.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, redondo).replace('.', ',')
    return "$texto ${unidades[i]}"
}

/** Lo que Fénix dice tras escanear. */
fun lecturaEscaneo(e: Escaneo): String {
    val previo = if (e.incompleto) "Revisé hasta donde alcancé. " else ""
    if (e.hallazgos.isEmpty()) return "${previo}Todo limpio."
    val r = e.hallazgos.count { it.motivo == Motivo.REPETIDO }
    val b = e.hallazgos.size - r
    val partes = buildList {
        if (r > 0) add(if (r == 1) "1 repetido" else "$r repetidos")
        if (b > 0) add("$b de basura")
    }
    val pregunta = if (e.hallazgos.size == 1) "¿Lo mando a la papelera?" else "¿Los mando a la papelera?"
    return "${previo}Encontré ${partes.joinToString(" y ")}, ${tamanoLegible(e.bytes)}. $pregunta"
}

private fun relativa(f: File, home: File): String =
    runCatching { home.toPath().relativize(f.toPath()).toString() }.getOrDefault(f.path).ifEmpty { f.path }

private fun cortar(lineas: List<String>): String =
    if (lineas.size <= MAX_LINEAS) lineas.joinToString("\n")
    else (lineas.take(MAX_LINEAS) + "…y ${lineas.size - MAX_LINEAS} más").joinToString("\n")

/** El detalle del escaneo para la tarjeta del globo: lo más pesado primero. */
fun tarjetaEscaneo(e: Escaneo, home: File): String = cortar(
    e.hallazgos.sortedByDescending { it.bytes }.map { h ->
        val queda = h.quedaCon?.let { " (queda ${relativa(it, home)})" } ?: ""
        "${relativa(h.archivo, home)} · ${h.motivo.texto} · ${tamanoLegible(h.bytes)}$queda"
    }
)

/** El detalle de un plan para la tarjeta; con varios movimientos, primero un resumen por carpeta destino. */
fun tarjetaPasos(pasos: List<Paso>, home: File): String {
    val movidos = pasos.filterIsInstance<Paso.Mover>()
    val resumen = if (movidos.size < 2) emptyList() else listOf(
        "${movidos.size} archivos: " + movidos.groupBy { File(it.destino).parentFile.name }
            .entries.sortedByDescending { it.value.size }.joinToString(", ") { "${it.value.size} → ${it.key}" }
    )
    val lineas = pasos.map { p ->
        when (p) {
            is Paso.Mover -> "mover ${relativa(File(p.origen), home)} → ${relativa(File(p.destino), home)}"
            is Paso.CrearCarpeta -> "crear carpeta ${relativa(File(p.ruta), home)}"
            is Paso.CrearArchivo -> "crear archivo ${relativa(File(p.ruta), home)}"
            is Paso.Papelera -> "a la papelera ${relativa(File(p.ruta), home)}"
        }
    }
    return cortar(resumen + lineas)
}

/** Cada hallazgo a la papelera; las carpetas vacías al final. */
fun pasosLimpieza(e: Escaneo): List<Paso> = e.hallazgos.sortedBy { it.motivo == Motivo.CARPETA_VACIA }.map { h ->
    Paso.Papelera(h.archivo.path, firma(h.archivo), h.quedaCon?.path, h.quedaCon?.let(::firma))
}

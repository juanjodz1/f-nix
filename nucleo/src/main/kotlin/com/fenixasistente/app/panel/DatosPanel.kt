package com.fenixasistente.app.panel

import com.fenixasistente.app.herramientas.simplificar

/** De qué trata una sección de DATOS; la pantalla las ordena y nombra según esto. */
enum class TipoSeccion { DECISIONES, AVISOS, PUBLICACIONES, PROYECTOS, IDEAS, FALLOS, OTRA }

/** Una sección de DATOS con su título tal como venía («Decisiones pendientes») y sus elementos. */
data class Seccion(val titulo: String, val tipo: TipoSeccion, val elementos: List<String>)

/** DATOS ya ordenado para la pantalla: el resumen (si lo hay) y las secciones con algo dentro. */
data class DatosPanel(val resumen: String?, val secciones: List<Seccion>)

private val VIÑETA = Regex("^[-•*–]\\s+")
private val CAMPO = Regex("^([^:]{1,40}):\\s+(.+)$")

/** La sección se reconoce por palabras. «Ideas … (Proyecto A)» va antes que «proyecto» para no confundirse. */
fun tipoSeccion(titulo: String): TipoSeccion = simplificar(titulo).let { t ->
    when {
        "decisi" in t -> TipoSeccion.DECISIONES
        "aviso" in t || "alerta" in t -> TipoSeccion.AVISOS
        "publicaci" in t -> TipoSeccion.PUBLICACIONES
        "idea" in t -> TipoSeccion.IDEAS
        "fall" in t || "fuente" in t -> TipoSeccion.FALLOS
        "proyecto" in t -> TipoSeccion.PROYECTOS
        else -> TipoSeccion.OTRA
    }
}

/**
 * Lee DATOS sin exigir un formato fijo (la tarea lo escribe tomando como modelo el borrador anterior):
 * - una línea sin viñeta que termina en «:» abre una sección (si va tras una línea en blanco o su título se reconoce);
 * - «Resumen: …» es el resumen; otra «Clave: texto» suelta es un elemento (o una sección de un solo elemento);
 * - las líneas con «- » (o «•», «*») son elementos;
 * - una línea sin viñeta justo debajo de otra la continúa: Gmail parte las líneas largas.
 */
fun leerDatos(datos: String): DatosPanel {
    var resumen: String? = null
    val secciones = mutableListOf<Pair<String, MutableList<String>>>()
    // Dónde va una línea que continúa: el resumen o el último elemento. null tras una línea en blanco o un título.
    var continua: ((String) -> Unit)? = null
    var anteriorEnBlanco = true

    fun actual(): MutableList<String> {
        if (secciones.isEmpty()) secciones += "" to mutableListOf()
        return secciones.last().second
    }
    fun nuevoElemento(texto: String) {
        val lista = actual()
        lista += texto
        val i = lista.lastIndex
        continua = { mas -> lista[i] = lista[i] + " " + mas }
    }

    for (cruda in datos.replace("\r", "").replace('\u00a0', ' ').lines()) {
        val l = cruda.trim()
        if (l.isEmpty()) { continua = null; anteriorEnBlanco = true; continue }
        val viñeta = VIÑETA.find(l)
        val campo = CAMPO.matchEntire(l)
        when {
            viñeta != null -> nuevoElemento(l.substring(viñeta.range.last + 1).trim())
            l.endsWith(":") && (anteriorEnBlanco || continua == null || tipoSeccion(l) != TipoSeccion.OTRA) -> {
                secciones += l.dropLast(1).trim() to mutableListOf()
                continua = null
            }
            continua != null -> continua!!(l)
            campo != null && simplificar(campo.groupValues[1]).let { it == "resumen" || it == "summary" } -> {
                resumen = campo.groupValues[2].trim()
                continua = { mas -> resumen = resumen + " " + mas }
            }
            campo != null && secciones.isEmpty() -> {
                secciones += campo.groupValues[1].trim() to mutableListOf()
                nuevoElemento(campo.groupValues[2].trim())
            }
            secciones.isEmpty() && resumen != null -> {
                resumen = resumen + " " + l
                continua = { mas -> resumen = resumen + " " + mas }
            }
            else -> nuevoElemento(l)
        }
        anteriorEnBlanco = false
    }
    return DatosPanel(
        resumen?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null },
        secciones.filter { it.second.isNotEmpty() }.map { (t, e) ->
            Seccion(t, tipoSeccion(t), e.map { it.replace(Regex("\\s+"), " ").trim() })
        },
    )
}

package com.fenixasistente.app.ui

import com.fenixasistente.app.panel.EstadoPanel
import com.fenixasistente.app.panel.Motivo
import com.fenixasistente.app.panel.Panel
import com.fenixasistente.app.panel.Seccion
import com.fenixasistente.app.panel.TipoSeccion
import com.fenixasistente.app.panel.leerDatos
import java.time.LocalDate

private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre",
    "noviembre", "diciembre")

/** «martes 23 de diciembre». */
fun fechaLarga(f: LocalDate) = "${DIAS[f.dayOfWeek.value - 1]} ${f.dayOfMonth} de ${MESES[f.monthValue - 1]}"

/** «Proyecto A: texto» → («Proyecto A», «texto») para resaltar de qué trata; sin encabezado corto → (null, todo). */
fun partirElemento(e: String): Pair<String?, String> {
    val i = e.indexOf(": ")
    if (i !in 1..60) return null to e
    return e.substring(0, i).trim() to e.substring(i + 2).trim().replaceFirstChar { it.uppercaseChar() }
}

private val ORDEN = listOf(TipoSeccion.DECISIONES, TipoSeccion.AVISOS, TipoSeccion.PUBLICACIONES, TipoSeccion.PROYECTOS,
    TipoSeccion.IDEAS, TipoSeccion.OTRA, TipoSeccion.FALLOS)

/** Como en el panel completo: decisiones, avisos, publicaciones, proyectos, ideas; lo demás al final. */
fun ordenar(s: List<Seccion>): List<Seccion> = s.sortedBy { ORDEN.indexOf(it.tipo) }

/** Un nombre corto y claro; si el título trae entre paréntesis de qué proyecto es, se conserva. */
fun nombreSeccion(s: Seccion): String {
    val de = Regex("\\(([^)]+)\\)").find(s.titulo)?.groupValues?.get(1)?.trim()
    val base = when (s.tipo) {
        TipoSeccion.DECISIONES -> "Decisiones"
        TipoSeccion.AVISOS -> "Avisos"
        TipoSeccion.PUBLICACIONES -> return "Publicaciones de la semana"
        TipoSeccion.PROYECTOS -> "Proyectos"
        TipoSeccion.IDEAS -> "Ideas"
        TipoSeccion.FALLOS -> return "Fuentes que fallaron"
        TipoSeccion.OTRA -> return s.titulo
    }
    return if (de != null) "$base · $de" else base
}

/** El recuadro negro de arriba: solo cuando lo que se ve no es el panel de hoy. */
fun avisoPanel(e: EstadoPanel): String? {
    if (e !is EstadoPanel.Viejo) return null
    val copia = "No es de hoy: es la copia del ${fechaLarga(e.panel.fecha)}."
    return copia + " " + when (e.motivo) {
        Motivo.DE_OTRO_DIA -> "El panel de hoy todavía no ha llegado a tu Gmail."
        Motivo.SIN_RED -> "No hay internet; cuando vuelva, toca Actualizar."
        Motivo.CLAVE_RECHAZADA -> "Gmail no aceptó la contraseña de aplicación. Revísala en Ajustes."
        Motivo.SIN_BORRADOR -> "No encontré el borrador de hoy en tu Gmail."
    }
}

/** Lo que muestra la pantalla de un panel. Si DATOS no trae resumen, el resumen es lo que Fénix lee en voz alta. */
data class VistaPanel(val resumen: String, val secciones: List<Seccion>)

fun vistaDe(p: Panel): VistaPanel {
    val d = runCatching { leerDatos(p.datos) }.getOrNull()
    return VistaPanel(d?.resumen ?: p.leer, ordenar(d?.secciones.orEmpty()))
}

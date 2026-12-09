package com.fenixasistente.app.reporte

import java.net.URLEncoder

/**
 * Reportar una respuesta de Fénix (lo exige la política de Google Play para apps con IA generativa).
 * Fénix no tiene servidor: el reporte abre un issue de GitHub ya rellenado, que el usuario revisa y envía.
 */
enum class MotivoReporte(val texto: String) {
    OFENSIVA("ofensiva"),
    PELIGROSA("peligrosa"),
    FALSA("falsa o engañosa"),
    OTRA("otra"),
}

const val MAX_REPORTE = 1500
private const val URL_ISSUES = "https://github.com/juanjodz1/fenix-web/issues/new"

/** Solo lleva la respuesta de Fénix, nunca lo que dijo el usuario: el issue es público. */
fun urlReporte(respuesta: String, motivo: MotivoReporte, version: String): String {
    val puntos = respuesta.codePointCount(0, respuesta.length)
    val recortada = if (puntos <= MAX_REPORTE) respuesta
    else respuesta.substring(0, respuesta.offsetByCodePoints(0, MAX_REPORTE)) + "…"
    val cuerpo = buildString {
        appendLine("Motivo: ${motivo.texto}")
        appendLine("Versión: $version")
        appendLine()
        appendLine("Respuesta de Fénix:")
        appendLine("```")
        appendLine(recortada)
        appendLine("```")
        appendLine()
        append("Qué le habías preguntado (opcional, no pongas datos personales):")
    }
    fun cod(s: String) = URLEncoder.encode(s, "UTF-8")
    return "$URL_ISSUES?title=${cod("Reporte de respuesta: ${motivo.texto}")}&body=${cod(cuerpo)}"
}

package com.fenixasistente.app.bolita

import com.fenixasistente.app.conversacion.EstadoChat

/** Cómo se mueve la bolita: igual que los estados del boceto aprobado. */
enum class EstadoBolita { REPOSO, ESCUCHANDO, PENSANDO, HABLANDO }

fun estadoBolita(e: EstadoChat): EstadoBolita = when {
    e.escuchando -> EstadoBolita.ESCUCHANDO
    e.estado.startsWith("hablando") -> EstadoBolita.HABLANDO
    e.estado.startsWith("pensando") || e.estado.startsWith("cargando") ||
        e.estado.startsWith("usando ") || e.estado.startsWith("haciéndolo") -> EstadoBolita.PENSANDO
    else -> EstadoBolita.REPOSO
}

/** Texto bajo la bolita. Durante una confirmación, qué se va a hacer («Borrar la nota 2: …»). */
fun etiquetaBolita(e: EstadoChat): String = e.confirmacion?.resumen ?: when (estadoBolita(e)) {
    EstadoBolita.ESCUCHANDO -> "escuchando…"
    EstadoBolita.PENSANDO -> "pensando…"
    EstadoBolita.HABLANDO -> "hablando…"
    EstadoBolita.REPOSO -> ""
}

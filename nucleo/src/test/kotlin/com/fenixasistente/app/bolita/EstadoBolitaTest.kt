package com.fenixasistente.app.bolita

import com.fenixasistente.app.conversacion.EstadoChat
import com.fenixasistente.app.herramientas.AccionPendiente
import org.junit.Assert.assertEquals
import org.junit.Test

class EstadoBolitaTest {
    @Test fun escuchando() {
        val e = EstadoChat(estado = "escuchando…", escuchando = true)
        assertEquals(EstadoBolita.ESCUCHANDO, estadoBolita(e))
        assertEquals("escuchando…", etiquetaBolita(e))
    }
    @Test fun pensandoCargandoYUsandoHerramienta() {
        listOf("pensando…", "cargando…", "usando linterna…", "haciéndolo…").forEach {
            assertEquals(it, EstadoBolita.PENSANDO, estadoBolita(EstadoChat(estado = it)))
            assertEquals("pensando…", etiquetaBolita(EstadoChat(estado = it)))
        }
    }
    @Test fun hablando() {
        assertEquals(EstadoBolita.HABLANDO, estadoBolita(EstadoChat(estado = "hablando…")))
        assertEquals("hablando…", etiquetaBolita(EstadoChat(estado = "hablando…")))
    }
    @Test fun reposo() {
        assertEquals(EstadoBolita.REPOSO, estadoBolita(EstadoChat(estado = "listo")))
        assertEquals("", etiquetaBolita(EstadoChat(estado = "listo")))
    }
    @Test fun confirmacionMuestraElResumen() {
        val e = EstadoChat(estado = "¿confirmas?", escuchando = true,
            confirmacion = AccionPendiente("Borrar la nota 2: pan", "¿Borro la nota 2: pan?") { "ok" })
        assertEquals(EstadoBolita.ESCUCHANDO, estadoBolita(e))
        assertEquals("Borrar la nota 2: pan", etiquetaBolita(e))
    }
}

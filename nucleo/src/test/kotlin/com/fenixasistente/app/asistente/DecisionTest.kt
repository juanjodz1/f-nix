package com.fenixasistente.app.asistente

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionTest {
    private val conocidas = setOf("hora", "calcular")

    @Test
    fun llamadaValida() {
        assertEquals(Decision.Usar("hora", JsonObject(emptyMap())), Decisiones.parsear("""{"herramienta":"hora","args":{}}""", conocidas))
        assertEquals(
            Decision.Usar("calcular", JsonObject(mapOf("expresion" to JsonPrimitive("2+2")))),
            Decisiones.parsear("""{"herramienta": "calcular", "args": {"expresion": "2+2"}}""", conocidas),
        )
    }

    @Test
    fun herramientaDesconocidaEsInvalida() {
        assertTrue(Decisiones.parsear("""{"herramienta":"volar","args":{}}""", conocidas) is Decision.Invalida)
    }

    @Test
    fun jsonCortadoEsInvalido() {
        assertTrue(Decisiones.parsear("""{"herramienta":"hora","ar""", conocidas) is Decision.Invalida)
    }

    @Test
    fun textoEsRespuesta() {
        assertEquals(Decision.Responder("Son las tres."), Decisiones.parsear("Son las tres.", conocidas))
    }
}

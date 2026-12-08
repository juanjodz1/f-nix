package com.fenixasistente.app.activacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AceptadorFraseTest {
    private val a = AceptadorFrase(FRASE, Sensibilidad.MEDIA.umbral)

    private fun json(vararg p: Pair<String, Double>) =
        """{"result":[${p.joinToString(",") { """{"word":"${it.first}","conf":${it.second},"start":0.0,"end":0.1}""" }}],"text":"${p.joinToString(" ") { it.first }}"}"""

    @Test fun laFraseEsFenixDespierta() = assertEquals(listOf("fénix", "despierta"), FRASE)
    @Test fun aceptaFenixDespierta() = assertTrue(a.acepta(json("fénix" to 0.96, "despierta" to 1.0)))
    @Test fun aceptaConRuidoAntes() = assertTrue(a.acepta(json("[unk]" to 1.0, "fénix" to 0.95, "despierta" to 1.0)))
    @Test fun aceptaSeguidaDeOtraCosa() = assertTrue(a.acepta(json("fénix" to 1.0, "despierta" to 1.0, "hoy" to 0.4)))
    @Test fun rechazaOyeFenix() = assertFalse(a.acepta(json("oye" to 1.0, "fénix" to 1.0)))
    @Test fun rechazaDespiertaSola() = assertFalse(a.acepta(json("despierta" to 1.0)))
    @Test fun rechazaFenixDespierto() = assertFalse(a.acepta(json("fénix" to 1.0, "despierto" to 1.0)))
    @Test fun rechazaPalabraInsegura() = assertFalse(a.acepta(json("fénix" to 0.55, "despierta" to 0.95)))
    @Test fun rechazaPalabrasSeparadas() = assertFalse(a.acepta(json("fénix" to 1.0, "hoy" to 1.0, "despierta" to 1.0)))
    @Test fun jsonVacioOMalo() {
        assertFalse(a.acepta(""))
        assertFalse(a.acepta("{"))
        assertFalse(a.acepta("""{"text":""}"""))
    }
    @Test fun sensibilidadAltaAceptaMenosSegura() {
        val alta = AceptadorFrase(FRASE, Sensibilidad.ALTA.umbral)
        assertTrue(alta.acepta(json("fénix" to 0.8, "despierta" to 0.8)))
        assertFalse(a.acepta(json("fénix" to 0.8, "despierta" to 0.8)))
    }
    @Test fun gramaticaTraeLaFraseYPalabrasQueCompiten() {
        assertTrue(GRAMATICA.contains("\"fénix despierta\""))
        assertTrue(GRAMATICA.contains("\"despierto\""))
        assertTrue(GRAMATICA.contains("\"[unk]\""))
    }
    // Con «félix» en la gramática, el modelo pequeño deja de reconocer «fénix» (medido en el PC con voz sintética).
    @Test fun gramaticaNoTieneFelix() = assertFalse(GRAMATICA.contains("félix"))
}

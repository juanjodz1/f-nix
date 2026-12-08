package com.fenixasistente.app.activacion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AceptadorFraseTest {
    private val a = AceptadorFrase(listOf("oye", "jarvis"), Sensibilidad.MEDIA.umbral)

    private fun json(vararg p: Pair<String, Double>) =
        """{"result":[${p.joinToString(",") { """{"word":"${it.first}","conf":${it.second},"start":0.0,"end":0.1}""" }}],"text":"${p.joinToString(" ") { it.first }}"}"""

    @Test fun fraseConConfianzaAlta() = assertTrue(a.acepta(json("oye" to 0.9, "jarvis" to 0.95)))
    @Test fun confianzaBajaEnUnaPalabra() = assertFalse(a.acepta(json("oye" to 1.0, "jarvis" to 0.6)))
    @Test fun soloJarvisNo() = assertFalse(a.acepta(json("jarvis" to 1.0)))
    @Test fun soloOyeNo() = assertFalse(a.acepta(json("oye" to 1.0)))
    @Test fun fraseDetrasDeRuido() = assertTrue(a.acepta(json("[unk]" to 0.5, "oye" to 1.0, "jarvis" to 1.0)))
    @Test fun fraseSeguidaDeOtraCosa() = assertTrue(a.acepta(json("oye" to 1.0, "jarvis" to 1.0, "hoy" to 0.4)))
    @Test fun palabrasSeparadasNo() = assertFalse(a.acepta(json("oye" to 1.0, "carlos" to 1.0, "jarvis" to 1.0)))
    @Test fun oyeJavierNo() = assertFalse(a.acepta(json("oye" to 1.0, "javier" to 1.0)))
    @Test fun jsonVacioOMalo() {
        assertFalse(a.acepta(""))
        assertFalse(a.acepta("{"))
        assertFalse(a.acepta("""{"text":""}"""))
    }
    @Test fun sensibilidadAltaAceptaMenosSegura() {
        val alta = AceptadorFrase(listOf("oye", "jarvis"), Sensibilidad.ALTA.umbral)
        assertTrue(alta.acepta(json("oye" to 0.8, "jarvis" to 0.8)))
        assertFalse(a.acepta(json("oye" to 0.8, "jarvis" to 0.8)))
    }
    @Test fun gramaticaTraeLaFraseYPalabrasQueCompiten() {
        assertTrue(GRAMATICA.contains("\"oye jarvis\""))
        assertTrue(GRAMATICA.contains("\"javier\""))
        assertTrue(GRAMATICA.contains("\"[unk]\""))
    }
}

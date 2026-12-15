package com.fenixasistente.pc.ventanas

import com.fenixasistente.app.conversacion.Mensaje
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VentanasTest {
    private var hablo = 0
    private val v = ControlVentanas(hablar = { hablo++ })

    @Test fun soloLaBolitaAbreElGlobo() {
        v.orden("hablar")
        assertFalse("Super+F no abre el globo", v.globo.value)
        assertEquals(1, hablo)
        v.despertado()
        assertFalse("«Fénix, despierta» no abre el globo", v.globo.value)
        v.tocarBolita()
        assertTrue(v.globo.value)
        v.tocarBolita()
        assertFalse(v.globo.value)
    }

    @Test fun superJAbreYCierraLaPantallaGrande() {
        v.orden("grande")
        assertTrue(v.grande.value)
        v.orden("grande")
        assertFalse(v.grande.value)
        assertEquals(0, hablo)
    }

    @Test fun laPantallaGrandeCierraElGlobo() {
        v.tocarBolita()
        v.orden("grande")
        assertFalse(v.globo.value)
        v.cerrarGrande()
        assertFalse(v.grande.value)
    }

    @Test fun ordenDesconocidaNoHaceNada() {
        v.orden("otra")
        assertFalse(v.globo.value); assertFalse(v.grande.value); assertEquals(0, hablo)
    }

    private fun m(u: Boolean, t: String) = Mensaje(u, t, "10:00")

    @Test fun ultimoIntercambio() {
        assertEquals(null to null, ultimoIntercambio(emptyList()))
        val msgs = listOf(m(true, "hola"), m(false, "Hola, Juan"), m(true, "qué hora es"), m(false, "Son las 3."), m(false, "Algo más."))
        assertEquals("qué hora es" to "Son las 3. Algo más.", ultimoIntercambio(msgs).let { it.first?.texto to it.second })
        val (yo, fenix) = ultimoIntercambio(listOf(m(false, "Recordatorio: pan")))
        assertNull(yo); assertEquals("Recordatorio: pan", fenix)
        val (yo2, fenix2) = ultimoIntercambio(listOf(m(false, "x"), m(true, "abre firefox")))
        assertEquals("abre firefox", yo2?.texto); assertNull("aún no responde", fenix2)
    }
}

package com.fenixasistente.app.voz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrasesTest {
    @Test
    fun separaFrasesCompletas() {
        val d = DivisorFrases()
        assertEquals(listOf("Hola.", "¿Qué tal?"), d.agregar("Hola. ¿Qué tal?") + listOfNotNull(d.terminar()))
    }

    @Test
    fun noCortaEnDecimales() {
        val d = DivisorFrases()
        assertEquals(listOf("Hace 25.5 grados."), d.agregar("Hace 25.5 grados. Bien"))
        assertEquals("Bien", d.terminar())
    }

    @Test
    fun noCortaEnAbreviaturas() {
        val d = DivisorFrases()
        assertEquals(emptyList<String>(), d.agregar("El Sr. López llegó"))
        assertEquals("El Sr. López llegó", d.terminar())
    }

    @Test
    fun uneFragmentosSueltos() {
        val d = DivisorFrases()
        assertEquals(emptyList<String>(), d.agregar("Ho"))
        assertEquals(listOf("Hola."), d.agregar("la. "))
        assertNull(d.terminar())
    }

    @Test
    fun cortaEnSaltoDeLineaYPuntosSuspensivos() {
        val d = DivisorFrases()
        assertEquals(listOf("Uno…", "Dos"), d.agregar("Uno… Dos\nTres"))
        assertEquals("Tres", d.terminar())
    }
}

package com.fenixasistente.app.idioma

import com.fenixasistente.app.idioma.Idioma.EN
import com.fenixasistente.app.idioma.Idioma.ES
import com.fenixasistente.app.idioma.Idioma.FR
import com.fenixasistente.app.idioma.Idioma.IT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectorTextoTest {
    private val todos = Idioma.entries.toSet()

    @Test
    fun detectaCadaIdioma() {
        assertEquals(EN, DetectorTexto.detectar("what is the weather like in paris today", todos))
        assertEquals(FR, DetectorTexto.detectar("quel temps fait il à paris aujourd'hui", todos))
        assertEquals(IT, DetectorTexto.detectar("che tempo fa oggi a roma", todos))
        assertEquals(ES, DetectorTexto.detectar("qué tiempo hace hoy en la ciudad", todos))
    }

    @Test
    fun fraseCortaNoDecide() {
        assertNull(DetectorTexto.detectar("hello there", todos))
    }

    @Test
    fun nombresEnInglesNoCambianElIdioma() {
        assertTrue(DetectorTexto.detectar("abre visual studio code", todos) in setOf(null, ES))
        assertTrue(DetectorTexto.detectar("pon the beatles en la sala", todos) in setOf(null, ES))
    }

    @Test
    fun soloEntreAceptados() {
        assertNull(DetectorTexto.detectar("what is the weather like today", setOf(ES)))
    }

    @Test
    fun espanolConLeYQueNoEsFrances() {
        val todos = Idioma.entries.toSet()
        assertNotEquals(Idioma.FR, DetectorTexto.detectar("le dije a la vecina que le traiga la ropa", todos))
        assertNotEquals(Idioma.FR, DetectorTexto.detectar("se lo dije a mi mamá pero no le importa", todos))
        assertEquals(Idioma.FR, DetectorTexto.detectar("je ne sais pas ce que tu fais", todos))
        assertEquals(Idioma.IT, DetectorTexto.detectar("che tempo fa oggi a Roma", todos))
    }
}

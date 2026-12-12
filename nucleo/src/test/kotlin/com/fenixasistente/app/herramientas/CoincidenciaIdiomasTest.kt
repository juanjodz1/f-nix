package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoincidenciaIdiomasTest {
    @Test
    fun abrirAppEnCuatroIdiomas() {
        assertEquals("firefox", atajoAbrirApp("open firefox", Idioma.EN))
        assertEquals("calculator", atajoAbrirApp("Open the calculator app", Idioma.EN))
        assertEquals("firefox", atajoAbrirApp("ouvre firefox", Idioma.FR))
        assertEquals("calculatrice", atajoAbrirApp("lance la calculatrice", Idioma.FR))
        assertEquals("firefox", atajoAbrirApp("apri firefox", Idioma.IT))
        assertEquals("calcolatrice", atajoAbrirApp("apri la calcolatrice per favore", Idioma.IT))
        assertEquals("firefox", atajoAbrirApp("abre firefox"))
    }

    @Test
    fun abrirAppNoRobaFrasesNormales() {
        assertNull(atajoAbrirApp("can you open firefox?", Idioma.EN))
        assertNull(atajoAbrirApp("open firefox and spotify", Idioma.EN))
        assertNull(atajoAbrirApp("I opened firefox yesterday", Idioma.EN))
        assertNull(atajoAbrirApp("ouvre firefox et spotify", Idioma.FR))
        assertNull(atajoAbrirApp("apri firefox e spotify", Idioma.IT))
        assertNull(atajoAbrirApp("open firefox", Idioma.ES))
        assertNull(atajoAbrirApp("start over", Idioma.EN))
        assertNull(atajoAbrirApp("run the tests", Idioma.EN))
        assertNull(atajoAbrirApp("start the music", Idioma.EN))
    }
}

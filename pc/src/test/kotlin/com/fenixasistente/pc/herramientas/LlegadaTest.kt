package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LlegadaTest {
    private val vacio = JsonObject(emptyMap())

    @Test fun atajosDeLlegada() {
        assertEquals(vacio, atajoLlegada("Fénix, llegué"))
        assertEquals(vacio, atajoLlegada("Ya llegué a casa."))
        assertEquals(vacio, atajoLlegada("estoy en casa"))
        assertEquals("counter strike", atajoLlegada("Llegué, vamos a jugar Counter Strike")?.texto("juego"))
        assertEquals("hades", atajoLlegada("ya llegué y abre Hades")?.texto("juego"))
        assertEquals("hades", atajoLlegada("Sono a casa, giochiamo a Hades", Idioma.IT)?.texto("juego"))
        assertEquals("hades", atajoLlegada("Je suis rentrée, on joue à Hades", Idioma.FR)?.texto("juego"))
        assertEquals("hades", atajoLlegada("I'm home, let's play Hades", Idioma.EN)?.texto("juego"))
        assertEquals(vacio, atajoLlegada("I'm back", Idioma.EN))
    }

    @Test fun noSaltaConFrasesParecidas() {
        assertNull(atajoLlegada("¿Llegó el paquete?"))
        assertNull(atajoLlegada("llega a casa a las 5"))
        assertNull(atajoLlegada("cuando llegue a casa recuérdame sacar la basura"))
        assertNull(atajoLlegada("¿ya llegué?"))
        assertNull(atajoLlegada("I'm back", Idioma.ES))
        assertNull(atajoLlegada("llegué, vamos a jugar uno dos tres cuatro cinco seis"))
    }
}

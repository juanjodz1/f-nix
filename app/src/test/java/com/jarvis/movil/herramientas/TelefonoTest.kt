package com.jarvis.movil.herramientas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelefonoTest {
    private val apps = listOf("WhatsApp" to "com.whatsapp", "WhatsApp Business" to "com.whatsapp.w4b", "Cámara" to "cam", "Google Maps" to "maps")

    @Test fun exactaGanaAContiene() = assertEquals("com.whatsapp", mejorCoincidencia("whatsapp", apps))
    @Test fun ignoraTildesYMayusculas() = assertEquals("cam", mejorCoincidencia("CAMARA", apps))
    @Test fun empiezaPor() = assertEquals("maps", mejorCoincidencia("google", apps))
    @Test fun contiene() = assertEquals("maps", mejorCoincidencia("maps", apps))
    @Test fun nadaEsNull() = assertNull(mejorCoincidencia("zzz", apps))
    @Test fun quitaLaPalabraApp() = assertEquals("cam", mejorCoincidencia("la app de cámara", apps))
    @Test fun encenderSiNo() {
        assertEquals(true, interpretarSiNo("sí"))
        assertEquals(true, interpretarSiNo("si"))
        assertEquals(true, interpretarSiNo("encender"))
        assertEquals(false, interpretarSiNo("no"))
        assertEquals(false, interpretarSiNo("apagar"))
        assertNull(interpretarSiNo("tal vez"))
    }
}

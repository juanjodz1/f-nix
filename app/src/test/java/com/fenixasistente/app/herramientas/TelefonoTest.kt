package com.fenixasistente.app.herramientas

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

    @Test
    fun atajoDeLinterna() {
        assertEquals(true, atajoLinterna("Enciende la linterna"))
        assertEquals(true, atajoLinterna("Fénix, prende la linterna."))
        assertEquals(false, atajoLinterna("Apaga la linterna"))
        assertEquals(false, atajoLinterna("apágame la linterna por favor"))
        assertEquals(null, atajoLinterna("¿La linterna está encendida?"))
        assertEquals(null, atajoLinterna("Abre la cámara"))
        assertEquals(null, atajoLinterna("Apaga la linterna y abre WhatsApp y luego llama a mamá por favor ya"))
    }

    @Test
    fun atajoDeAbrirApp() {
        assertEquals("camara", atajoAbrirApp("Abre la cámara"))
        assertEquals("whatsapp", atajoAbrirApp("Fénix, abre WhatsApp."))
        assertEquals("google maps", atajoAbrirApp("ábreme la app de Google Maps"))
        assertEquals("youtube", atajoAbrirApp("abrir youtube por favor"))
        assertNull(atajoAbrirApp("¿Puedes abrir la cámara?"))
        assertNull(atajoAbrirApp("Recuérdame abrir la tienda a las 8"))
        assertNull(atajoAbrirApp("Abre"))
        assertNull(atajoAbrirApp("abre whatsapp y mándale un mensaje a mi mamá que llego tarde"))
    }

    @Test
    fun reconoceLaCamara() {
        assertEquals(true, esCamara("Cámara"))
        assertEquals(true, esCamara("la camara"))
        assertEquals(true, esCamara("camera"))
        assertEquals(false, esCamara("Google Maps"))
    }

    @Test
    fun abrirConPantallaBloqueada() =
        assertEquals("Desbloquea el celular para abrir WhatsApp.", mensajeBloqueado("WhatsApp"))
}

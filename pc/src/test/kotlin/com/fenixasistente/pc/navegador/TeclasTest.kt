package com.fenixasistente.pc.navegador

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeclasTest {
    @Test
    fun teclasSueltasAcordesYSecuencias() {
        assertEquals(listOf("Enter"), teclasPlaywright("Enter"))
        assertEquals(listOf("Control+a"), teclasPlaywright("ctrl+a"))
        assertEquals(listOf("Backspace", "Backspace"), teclasPlaywright("Backspace Backspace"))
        assertEquals(listOf("Control+Shift+t"), teclasPlaywright("ctrl+shift+t"))
        assertEquals(listOf("Escape"), teclasPlaywright("esc"))
        assertEquals(listOf("Enter"), teclasPlaywright("Return"))
        assertEquals(listOf("Meta+l"), teclasPlaywright("cmd+l"))
        assertEquals(listOf("PageDown"), teclasPlaywright("page_down"))
        assertEquals(listOf("ArrowDown"), teclasPlaywright("Down"))
    }

    @Test
    fun urlsPermitidasYRechazadas() {
        assertEquals("https://example.com", urlParaNavegar("example.com"))
        assertEquals("http://a.co/x", urlParaNavegar("http://a.co/x"))
        assertNull(urlParaNavegar("javascript:alert(1)"))
        assertNull(urlParaNavegar("file:///etc/passwd"))
        assertNull(urlParaNavegar("data:text/html,hi"))
        assertNull(urlParaNavegar("ftp://x"))
    }

    private fun e(texto: String) = kotlinx.serialization.json.JsonObject(mapOf("text" to kotlinx.serialization.json.JsonPrimitive(texto)))

    @Test
    fun enterSeReconoceSoloOConModificadores() {
        for (t in listOf("Return", "enter", "KP_Enter", "shift+Return", "ctrl+Enter", "Backspace Return", "ctrl+m", "ctrl+j", "control+M", "NumpadEnter", "ISO_Enter")) {
            assertEquals(t, true, pulsaEnter("key", e(t)))
            assertEquals(t, true, pulsaEnter("hold_key", e(t)))
        }
        for (t in listOf("ctrl+a", "Tab", "m", "j", "shift+m", "Escape", "")) assertEquals(t, false, pulsaEnter("key", e(t)))
        // Los clics y la rueda del escritorio aceptan teclas apretadas en «text».
        assertEquals(true, pulsaEnter("left_click", e("Return")))
        assertEquals(false, pulsaEnter("left_click", e("shift")))
    }

    @Test
    fun escribirConSaltoDeLineaEsEnter() {
        assertEquals(true, pulsaEnter("type", e("ls -la\n")))
        assertEquals(true, pulsaEnter("type", e("hola\rchao")))
        assertEquals(false, pulsaEnter("type", e("Return")))
        assertEquals(false, pulsaEnter("type", e("hola mundo")))
        assertEquals(false, pulsaEnter("screenshot", kotlinx.serialization.json.JsonObject(emptyMap())))
    }

    @Test
    fun ultimasPalabrasDeLoEscrito() {
        assertEquals("rm -rf carpeta", ultimasPalabras("rm -rf carpeta\n"))
        assertEquals("cinco seis siete ocho nueve diez", ultimasPalabras("uno dos tres cuatro cinco seis siete ocho nueve diez"))
        assertEquals("", ultimasPalabras("  \n "))
    }
}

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
}

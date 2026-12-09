package com.fenixasistente.pc.motor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SseTest {
    @Test fun sseDevuelveTextoYFin() {
        assertEquals(FragmentoSse("Hola", false), parsearSse("""data: {"content":"Hola","stop":false}"""))
        assertEquals(FragmentoSse("", true), parsearSse("""data: {"content":"","stop":true}"""))
        assertNull(parsearSse(""))
        assertNull(parsearSse(": comentario"))
    }

    @Test fun tildesYSaltosDeLinea() {
        assertEquals(FragmentoSse("Sí,\nclaro", false), parsearSse("""data: {"content":"Sí,\nclaro","stop":false}"""))
    }
}

package com.fenixasistente.app.conversacion

import org.junit.Assert.assertEquals
import org.junit.Test

class EstadoChatTest {
    @Test
    fun conMensaje_conservaMaximo60() {
        var estado = EstadoChat()
        for (i in 1..61) estado = estado.conMensaje(Mensaje(delUsuario = true, texto = "m$i", hora = "12:00"))
        assertEquals(60, estado.mensajes.size)
        assertEquals("m2", estado.mensajes.first().texto)
        assertEquals("m61", estado.mensajes.last().texto)
    }
}

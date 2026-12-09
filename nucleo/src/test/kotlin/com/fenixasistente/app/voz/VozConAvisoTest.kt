package com.fenixasistente.app.voz

import com.fenixasistente.app.conversacion.VozFalsa
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VozConAvisoTest {
    @Test
    fun volumenCeroVibraUnaVezPorTurnoYNoHabla() = runTest {
        val base = VozFalsa(); var vibraciones = 0
        val v = VozConAviso(base, volumenMultimedia = { 0 }, vibrar = { vibraciones++ })
        v.decir("Hola."); v.decir("¿Qué tal?"); v.esperarFin()
        assertTrue(base.dicho.isEmpty())
        assertEquals(1, vibraciones)
        v.decir("Otra respuesta.")
        assertEquals(2, vibraciones)
    }

    @Test
    fun volumenNormalHabla() = runTest {
        val base = VozFalsa(); var vibraciones = 0
        val v = VozConAviso(base, volumenMultimedia = { 7 }, vibrar = { vibraciones++ })
        v.decir("Hola.")
        assertEquals(listOf("Hola."), base.dicho)
        assertEquals(0, vibraciones)
    }

    @Test
    fun velocidadPasaALaVozDeVerdad() {
        val base = VozFalsa()
        VozConAviso(base, { 7 }, {}).velocidad = 1.4f
        assertEquals(1.4f, base.velocidad)
    }
}

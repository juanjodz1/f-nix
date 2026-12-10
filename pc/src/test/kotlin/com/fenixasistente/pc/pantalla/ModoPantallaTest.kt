package com.fenixasistente.pc.pantalla

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModoPantallaTest {
    @Test fun activarLoEnciende() = runTest {
        val m = ModoPantalla(backgroundScope)
        assertFalse(m.activo.value)
        m.activar()
        assertTrue(m.activo.value)
    }

    @Test fun seApagaALosDosMinutos() = runTest {
        val m = ModoPantalla(backgroundScope)
        m.activar()
        advanceTimeBy(119_000); runCurrent()
        assertTrue(m.activo.value)
        advanceTimeBy(1_001); runCurrent()
        assertFalse(m.activo.value)
    }

    @Test fun activarDeNuevoReiniciaElPlazo() = runTest {
        val m = ModoPantalla(backgroundScope)
        m.activar()
        advanceTimeBy(100_000); runCurrent()
        m.activar()
        advanceTimeBy(100_000); runCurrent()
        assertTrue(m.activo.value)
        advanceTimeBy(20_001); runCurrent()
        assertFalse(m.activo.value)
    }

    @Test fun apagarLoApaga() = runTest {
        val m = ModoPantalla(backgroundScope)
        m.activar()
        m.apagar()
        assertFalse(m.activo.value)
    }
}

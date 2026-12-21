package com.fenixasistente.pc.sistema

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EsperarLibreTest {
    @Test
    fun noVuelveMientrasEstaOcupado() = runTest {
        var libre = false
        var listo = false
        launch { esperarLibre({ libre }, primeraEsperaMs = 1_500, pausaMs = 500); listo = true }
        advanceTimeBy(10_000); runCurrent()
        assertFalse(listo)
        libre = true
        advanceTimeBy(500); runCurrent()
        assertTrue(listo)
    }

    @Test
    fun esperaAntesDeMirarAunqueEsteLibre() = runTest {
        var listo = false
        launch { esperarLibre({ true }, primeraEsperaMs = 1_500, pausaMs = 500); listo = true }
        advanceTimeBy(1_000); runCurrent()
        assertFalse(listo)
        advanceTimeBy(600); runCurrent()
        assertTrue(listo)
    }
}

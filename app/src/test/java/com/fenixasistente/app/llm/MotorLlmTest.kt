package com.fenixasistente.app.llm

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Nativo falso: no carga nada real, solo apunta lo que se le pide. */
class NativoFalso(private val puntero: Long = 42L, private val piezas: List<String> = listOf("Ho", "la")) : Nativo {
    var cargas = 0
    var liberaciones = 0
    var ultimaGramatica: String? = "sin llamar"
    override fun cargar(ruta: String, hilos: Int, contexto: Int): Long { cargas++; return puntero }
    override fun generar(ptr: Long, prompt: String, gramatica: String?, maxTokens: Int, receptor: ReceptorToken): Int {
        ultimaGramatica = gramatica
        piezas.forEach { receptor.recibir(it.toByteArray()) }
        return piezas.size
    }
    override fun liberar(ptr: Long) { liberaciones++ }
}

private val MODELO = ModeloInfo("prueba", "Prueba", "prueba.gguf", "https://x", 1, "abc")

@OptIn(ExperimentalCoroutinesApi::class)
class MotorLlmTest {
    private fun TestScope.motor(nativo: Nativo, ruta: File? = File("/m.gguf")) = MotorLlama(
        nativo = nativo, rutaModelo = { ruta }, modelo = { MODELO },
        alcance = backgroundScope, despacho = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun liberaTrasCincoMinutos() = runTest {
        val nativo = NativoFalso()
        val m = motor(nativo)
        assertTrue(m.asegurarCargado())
        advanceTimeBy(299_999); runCurrent()
        assertEquals(0, nativo.liberaciones)
        advanceTimeBy(2); runCurrent()
        assertEquals(1, nativo.liberaciones)
        assertEquals(EstadoMotor.SinModelo, m.estado.value)
    }

    @Test
    fun generarReiniciaElPlazo() = runTest {
        val nativo = NativoFalso()
        val m = motor(nativo)
        m.asegurarCargado()
        advanceTimeBy(299_000); runCurrent()
        assertEquals("Hola", m.generar("p", null).toList().joinToString(""))
        advanceTimeBy(299_000); runCurrent()
        assertEquals(0, nativo.liberaciones)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(1, nativo.liberaciones)
    }

    @Test
    fun falloAlCargarQuedaEnFalloSinExcepcion() = runTest {
        val m = motor(NativoFalso(puntero = 0L))
        assertFalse(m.asegurarCargado())
        assertTrue(m.estado.value is EstadoMotor.Fallo)
    }

    @Test
    fun sinArchivoDeModeloPideDescargarlo() = runTest {
        val m = motor(NativoFalso(), ruta = null)
        assertFalse(m.asegurarCargado())
        assertEquals(EstadoMotor.Fallo("falta descargar el modelo"), m.estado.value)
    }

    @Test
    fun generarPasaLaGramaticaYCargaUnaSolaVez() = runTest {
        val nativo = NativoFalso()
        val m = motor(nativo)
        m.generar("p", "root ::= \"x\"").toList()
        m.generar("p", null).toList()
        assertEquals(1, nativo.cargas)
        assertEquals(null, nativo.ultimaGramatica)
    }

    @Test(expected = MotorNoDisponible::class)
    fun generarSinModeloLanzaMotorNoDisponible() = runTest {
        motor(NativoFalso(), ruta = null).generar("p", null).toList()
    }
}

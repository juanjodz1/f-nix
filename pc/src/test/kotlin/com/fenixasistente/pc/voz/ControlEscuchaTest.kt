package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.DetectorFrase
import com.fenixasistente.pc.ajustes.AjustesPc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ControlEscuchaTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun fin() = alcance.cancel()

    /** Detector falso: anota si está escuchando y cuántas veces empezó. Como el de verdad, se para solo al detectar. */
    private class DetectorFalso : DetectorFrase {
        @Volatile var escuchando = false
        val empezadas = AtomicInteger()
        val paradas = AtomicInteger()
        override val detecciones = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override fun empezar() { if (!escuchando) { escuchando = true; empezadas.incrementAndGet() } }
        override fun parar() { escuchando = false; paradas.incrementAndGet() }
        fun oir() { escuchando = false; detecciones.tryEmit(Unit) }
    }

    private suspend fun hasta(cond: () -> Boolean) = withTimeout(2000) { while (!cond()) delay(5) }

    @Test fun detectorParaMientrasConversa() = runBlocking {
        val d = DetectorFalso()
        val ocupado = MutableStateFlow(false)
        ControlEscucha(d, MutableStateFlow(AjustesPc()), { true }, ocupado, alcance) {}
        hasta { d.escuchando }
        ocupado.value = true
        hasta { !d.escuchando }
        assertTrue(d.paradas.get() >= 1)
        ocupado.value = false
        hasta { d.escuchando }
        assertEquals(2, d.empezadas.get())
    }

    @Test fun apagadoEnAjustesNoEscucha() = runBlocking {
        val d = DetectorFalso()
        val ajustes = MutableStateFlow(AjustesPc(escucharFrase = false))
        ControlEscucha(d, ajustes, { true }, MutableStateFlow(false), alcance) {}
        delay(200)
        assertEquals(0, d.empezadas.get())
        ajustes.value = AjustesPc(escucharFrase = true)
        hasta { d.escuchando }
        ajustes.value = AjustesPc(escucharFrase = false)
        hasta { !d.escuchando }
    }

    @Test fun despertarLlamaAlDespertar() = runBlocking {
        val d = DetectorFalso()
        val ocupado = MutableStateFlow(false)
        val veces = AtomicInteger()
        ControlEscucha(d, MutableStateFlow(AjustesPc()), { true }, ocupado, alcance) {
            veces.incrementAndGet()
            ocupado.value = true // como conversador.activadoPorVoz()
        }
        hasta { d.escuchando }
        d.oir()
        hasta { veces.get() == 1 }
        delay(100)
        assertEquals(1, veces.get())
        assertFalse("no vuelve a escuchar mientras conversa", d.escuchando)
        ocupado.value = false
        hasta { d.escuchando }
    }

    @Test fun despertarSinConversacionVuelveAEscuchar() = runBlocking {
        val d = DetectorFalso()
        ControlEscucha(d, MutableStateFlow(AjustesPc()), { true }, MutableStateFlow(false), alcance) {}
        hasta { d.escuchando }
        d.oir()
        hasta { d.empezadas.get() == 2 }
        assertTrue(d.escuchando)
    }

    @Test fun sinVoskNoEscucha() = runBlocking {
        val d = DetectorFalso()
        ControlEscucha(d, MutableStateFlow(AjustesPc()), { false }, MutableStateFlow(false), alcance) {}
        delay(200)
        assertEquals(0, d.empezadas.get())
    }
}

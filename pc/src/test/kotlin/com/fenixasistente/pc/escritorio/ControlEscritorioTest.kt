package com.fenixasistente.pc.escritorio

import com.fenixasistente.pc.navegador.Paso
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EscenaFalsa : Escena {
    val eventos = mutableListOf<String>()
    override fun mostrarBarra(paso: Int) { eventos += "barra($paso)" }
    override fun ocultarBarra() { eventos += "sinBarra" }
    override fun esconderFenix(si: Boolean) { eventos += "esconder($si)" }
    override fun escucharPara(si: Boolean) { eventos += "escuchar($si)" }
}

class ControlEscritorioTest {
    private val escena = EscenaFalsa()
    private val control = ControlFalso()
    private val ce = ControlEscritorio(escena)

    @Test fun abrirMuestraYEscucha() = runBlocking {
        assertEquals(AperturaControl.Lista, ce.abrir(control))
        assertEquals(listOf("esconder(true)", "barra(0)", "escuchar(true)"), escena.eventos)
    }

    @Test fun cadaAccionSubeElPaso() = runBlocking {
        ce.abrir(control)
        ce.accion(); ce.accion()
        assertEquals("barra(2)", escena.eventos.last())
    }

    @Test fun pararCancelaYCierra() = runBlocking {
        ce.abrir(control)
        launch { delay(50); ce.parar() }
        val inicio = System.currentTimeMillis()
        val p = ce.correr { delay(10_000); Paso.Fin("no", 0.0) }
        assertNull(p)
        assertTrue(System.currentTimeMillis() - inicio < 1000)
        var soltado = false
        ce.cerrar { soltado = true }
        assertTrue(soltado)
        assertTrue(control.cerrado)
        assertTrue(escena.eventos.containsAll(listOf("sinBarra", "esconder(false)", "escuchar(false)")))
    }

    @Test fun cerrarDosVecesNoRepite() = runBlocking {
        ce.abrir(control)
        ce.cerrar {}; escena.eventos.clear(); ce.cerrar {}
        assertTrue(escena.eventos.isEmpty())
    }

    @Test fun pararSinTrabajoCortaElSiguiente() = runBlocking {
        ce.abrir(control)
        ce.parar()
        assertNull(ce.correr { Paso.Fin("no", 0.0) })
    }

    @Test fun cancelarDesdeFueraSePropaga() = runBlocking {
        ce.abrir(control)
        val padre = async { ce.correr { delay(10_000); Paso.Fin("no", 0.0) } }
        delay(50)
        padre.cancel()
        try {
            withTimeout(1000) { padre.await() }
            fail("debía cancelarse")
        } catch (_: CancellationException) {
        }
    }

    @Test fun pausarYReanudarEscucha() = runBlocking {
        ce.abrir(control)
        ce.pausarEscucha(); ce.reanudarEscucha()
        assertEquals(listOf("escuchar(false)", "escuchar(true)"), escena.eventos.takeLast(2))
    }

    @Test fun negadaNoMuestraNada() = runBlocking {
        val negado = object : Control by control { override suspend fun abrir() = AperturaControl.Negada }
        assertEquals(AperturaControl.Negada, ce.abrir(negado))
        assertTrue(escena.eventos.isEmpty())
    }
}

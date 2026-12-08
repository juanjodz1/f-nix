package com.fenixasistente.app.activacion

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hallazgos de la revisión final de «Oye Jarvis». */
class CorreccionesRevisionTest {
    @Test fun timbreCuentaComoLlamada() = assertTrue(esLlamada(AudioManager.MODE_RINGTONE))
    @Test fun llamadaYComunicacionCuentan() {
        assertTrue(esLlamada(AudioManager.MODE_IN_CALL))
        assertTrue(esLlamada(AudioManager.MODE_IN_COMMUNICATION))
    }
    @Test fun modoNormalNoEsLlamada() = assertFalse(esLlamada(AudioManager.MODE_NORMAL))

    @Test fun soloSeCallaCuandoEntraLaLlamada() {
        assertTrue(debeCallar(llamadaAntes = false, llamadaAhora = true, ocupado = true))
        // Durante una llamada que ya estaba, escribir en el chat no se cancela.
        assertFalse(debeCallar(llamadaAntes = true, llamadaAhora = true, ocupado = true))
        assertFalse(debeCallar(llamadaAntes = false, llamadaAhora = true, ocupado = false))
        assertFalse(debeCallar(llamadaAntes = true, llamadaAhora = false, ocupado = true))
    }

    @Test fun lecturaNegativaEsFallo() {
        assertEquals(Lectura.FALLO, clasificarLectura(AudioRecordErrores.ERROR_DEAD_OBJECT))
        assertEquals(Lectura.FALLO, clasificarLectura(-3))
        assertEquals(Lectura.NADA, clasificarLectura(0))
        assertEquals(Lectura.DATOS, clasificarLectura(480))
    }

    @Test fun reintentosCadaVezMasEspaciados() {
        assertEquals(1_000L, esperaReintento(0))
        assertEquals(5_000L, esperaReintento(1))
        assertEquals(30_000L, esperaReintento(2))
        assertEquals(30_000L, esperaReintento(50))
    }

    @Test fun crearSeguroDevuelveNullSiFalla() {
        assertNull(crearSeguro<Any> { throw RuntimeException("Init failed") })
        assertEquals("ok", crearSeguro { "ok" })
    }
}

private object AudioRecordErrores { const val ERROR_DEAD_OBJECT = -6 }

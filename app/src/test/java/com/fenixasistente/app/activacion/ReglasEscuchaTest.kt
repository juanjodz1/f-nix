package com.fenixasistente.app.activacion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasEscuchaTest {
    private val bien = Situacion(interruptor = true, modeloListo = true, enLlamada = false, conversando = false)

    @Test fun todoBienEscucha() = assertTrue(debeEscuchar(bien))
    @Test fun enLlamadaNo() = assertFalse(debeEscuchar(bien.copy(enLlamada = true)))
    @Test fun conversandoNo() = assertFalse(debeEscuchar(bien.copy(conversando = true)))
    @Test fun sinInterruptorNo() = assertFalse(debeEscuchar(bien.copy(interruptor = false)))
    @Test fun sinModeloNo() = assertFalse(debeEscuchar(bien.copy(modeloListo = false)))

    @Test fun bolitaSoloConPantallaLibreSinAppYConPermiso() {
        assertTrue(mostrarBolita(Pantalla.LIBRE, appVisible = false, permisoOverlay = true))
        assertFalse(mostrarBolita(Pantalla.APAGADA_O_BLOQUEADA, appVisible = false, permisoOverlay = true))
        assertFalse(mostrarBolita(Pantalla.LIBRE, appVisible = true, permisoOverlay = true))
        assertFalse(mostrarBolita(Pantalla.LIBRE, appVisible = false, permisoOverlay = false))
    }
}

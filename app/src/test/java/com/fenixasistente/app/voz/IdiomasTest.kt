package com.fenixasistente.app.voz

import org.junit.Assert.assertEquals
import org.junit.Test

class IdiomasTest {
    @Test
    fun sinInformacionDevuelvePreferidosEnOrden() {
        assertEquals(listOf("es-CO", "es-US", "es-419", "es-MX", "es-ES"), candidatosIdioma(null))
    }

    @Test
    fun soloDevuelveLosInstaladosEnOrdenDePreferencia() {
        assertEquals(listOf("es-US", "es-ES"), candidatosIdioma(listOf("en-US", "es-ES", "es-US")))
    }

    @Test
    fun aceptaOtrosEspanolesInstaladosAlFinal() {
        assertEquals(listOf("es-US", "es-AR"), candidatosIdioma(listOf("es-AR", "es-us")))
    }

    @Test
    fun sinEspanolInstaladoDevuelvePreferidos() {
        assertEquals(listOf("es-CO", "es-US", "es-419", "es-MX", "es-ES"), candidatosIdioma(listOf("en-US")))
    }
}

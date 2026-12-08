package com.fenixasistente.app.asistente

import org.junit.Assert.assertEquals
import org.junit.Test

class NombreUsuarioTest {
    @Test fun recortaYUneLineas() = assertEquals("Ana María", limpiarNombre("  Ana\nMaría  "))
    @Test fun cortaA30() = assertEquals(30, limpiarNombre("x".repeat(80)).length)
    @Test fun vacioQuedaVacio() = assertEquals("", limpiarNombre("   \n "))
    @Test fun quitaControles() = assertEquals("Ana", limpiarNombre("A\u0000n\u0007a"))
    @Test fun respetaEmojis() = assertEquals("Ana 🔥", limpiarNombre("Ana 🔥"))
}

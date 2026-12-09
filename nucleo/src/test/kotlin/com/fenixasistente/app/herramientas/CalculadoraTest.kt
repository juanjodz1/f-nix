package com.fenixasistente.app.herramientas

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculadoraTest {
    private fun err(expr: String) = runCatching { Calculadora.evaluar(expr) }.exceptionOrNull() is IllegalArgumentException

    @Test fun precedencia() = assertEquals(14.0, Calculadora.evaluar("2+3*4"), 1e-9)
    @Test fun parentesis() = assertEquals(20.0, Calculadora.evaluar("(2+3)*4"), 1e-9)
    @Test fun potencia() = assertEquals(1024.0, Calculadora.evaluar("2^10"), 1e-9)
    @Test fun palabrasEntre() = assertEquals(2.5, Calculadora.evaluar("10 entre 4"), 1e-9)
    @Test fun comaDecimalYPor() = assertEquals(7.0, Calculadora.evaluar("3,5 por 2"), 1e-9)
    @Test fun masMenosElevado() = assertEquals(10.0, Calculadora.evaluar("2 elevado a 3 más 4 menos 2"), 1e-9)
    @Test fun porcentaje() = assertEquals(30.0, Calculadora.evaluar("20 por ciento de 150"), 1e-9)
    @Test fun negativo() = assertEquals(-3.0, Calculadora.evaluar("-5+2"), 1e-9)
    @Test fun divisionEntreCeroFalla() = assertTrue(err("1/0"))
    @Test fun basuraFalla() = assertTrue(err("rm -rf"))
    @Test fun vacioFalla() = assertTrue(err(""))

    @Test
    fun formatea() {
        assertEquals("345", Calculadora.formatear(345.0))
        assertEquals("2,5", Calculadora.formatear(2.5))
        assertEquals("0,333333", Calculadora.formatear(1.0 / 3))
    }

    @Test
    fun herramientaDiceElResultadoEnPalabras() = runTest {
        val r = HerramientaCalcular().ejecutar(JsonObject(mapOf("expresion" to JsonPrimitive("15*23"))))
        assertEquals(ResultadoHerramienta.Ok("15 por 23 es 345."), r)
    }

    @Test
    fun herramientaConExpresionInvalida() = runTest {
        val r = HerramientaCalcular().ejecutar(JsonObject(mapOf("expresion" to JsonPrimitive("1/0"))))
        assertEquals(ResultadoHerramienta.Error("No se puede dividir entre cero."), r)
    }
}

class EnPalabrasTest {
    @Test fun porcentajeEnPalabras() = assertEquals("20 por ciento de 150", Calculadora.enPalabras("20% de 150"))
    @Test fun negativoInicialNoEsMenos() = assertEquals("-5 más 2", Calculadora.enPalabras("-5+2"))
}

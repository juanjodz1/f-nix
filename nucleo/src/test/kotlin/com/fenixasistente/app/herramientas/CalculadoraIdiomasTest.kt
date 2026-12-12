package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class CalculadoraIdiomasTest {
    private fun en(i: Idioma) = IdiomaActual(Idioma.entries.toSet()).apply { valor = i }
    private fun expr(e: String) = JsonObject(mapOf("expresion" to JsonPrimitive(e)))

    @Test
    fun calcularPorIdioma() = runTest {
        assertEquals(ResultadoHerramienta.Ok("5 divided by 2 is 2.5."), HerramientaCalcular(en(Idioma.EN)).ejecutar(expr("5/2")))
        assertEquals(ResultadoHerramienta.Ok("15 fois 23 font 345."), HerramientaCalcular(en(Idioma.FR)).ejecutar(expr("15*23")))
        assertEquals(ResultadoHerramienta.Ok("5 diviso 2 fa 2,5."), HerramientaCalcular(en(Idioma.IT)).ejecutar(expr("5/2")))
        assertEquals(ResultadoHerramienta.Ok("5 entre 2 es 2,5."), HerramientaCalcular().ejecutar(expr("5/2")))
    }

    @Test
    fun erroresDeCalculoPorIdioma() = runTest {
        assertEquals(ResultadoHerramienta.Error("You can't divide by zero."), HerramientaCalcular(en(Idioma.EN)).ejecutar(expr("5/0")))
        assertEquals(ResultadoHerramienta.Error("I couldn't calculate that."), HerramientaCalcular(en(Idioma.EN)).ejecutar(expr("5+")))
        assertEquals(ResultadoHerramienta.Error("Quel calcul veux-tu que je fasse ?"), HerramientaCalcular(en(Idioma.FR)).ejecutar(JsonObject(emptyMap())))
    }
}

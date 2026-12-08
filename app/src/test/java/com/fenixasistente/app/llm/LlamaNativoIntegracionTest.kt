package com.fenixasistente.app.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * Prueba llama.cpp de verdad en el PC (no en el teléfono). Solo corre si defines:
 *   FENIX_MODELO   = ruta a un .gguf de Qwen2.5
 *   FENIX_LIB_HOST = carpeta con libfenix_llama.so compilada para el PC
 * Sin esas variables, se salta.
 */
class LlamaNativoIntegracionTest {
    companion object {
        private val modelo: String? = System.getenv("FENIX_MODELO")
        private var ptr = 0L

        @BeforeClass @JvmStatic
        fun cargar() {
            if (modelo.isNullOrEmpty() || System.getProperty("fenix.libHost") == null) return
            ptr = LlamaNativo.cargar(modelo, 4, 2048)
        }
    }

    private fun prompt(usuario: String) = Plantilla.chatml(
        listOf(Turno(Rol.SISTEMA, "Eres Fénix, un asistente que responde en español, muy breve."), Turno(Rol.USUARIO, usuario))
    )

    private fun generar(p: String, gramatica: String? = null, max: Int = 48): Pair<String, Int> {
        val salida = StringBuilder()
        val n = LlamaNativo.generar(ptr, p, gramatica, max) { b -> salida.append(String(b, Charsets.UTF_8)); true }
        return salida.toString() to n
    }

    @Test
    fun generaTextoEnEspanol() {
        assumeTrue(ptr != 0L)
        val (texto, n) = generar(prompt("Saluda en una frase."))
        println("Respuesta: $texto ($n tokens)")
        assertTrue(n > 0)
        assertTrue(texto.isNotBlank())
    }

    @Test
    fun respetaLaGramaticaConTildes() {
        assumeTrue(ptr != 0L)
        val (texto, _) = generar(prompt("¿El agua moja? Responde sí o no."), "root ::= \"sí\" | \"no\"")
        println("Con gramática: $texto")
        assertTrue(texto == "sí" || texto == "no")
    }

    @Test
    fun reutilizaLaCacheEntrePreguntas() {
        assumeTrue(ptr != 0L)
        generar(prompt("Di el número 1."), max = 8)
        val (texto, n) = generar(prompt("¿Cuánto es 2 más 2? Solo el número."), max = 8)
        println("Segunda pregunta: $texto")
        assertTrue(n > 0)
        assertTrue(texto.contains("4"))
    }

    @Test
    fun receptorPuedeCortar() {
        assumeTrue(ptr != 0L)
        var veces = 0
        val n = LlamaNativo.generar(ptr, prompt("Cuenta del 1 al 20."), null, 64) { veces++; false }
        assertEquals(1, veces)
        assertEquals(1, n)
    }
}

package com.fenixasistente.app.asistente

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.idioma.Idioma

import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HerramientaFalsa(
    override val nombre: String,
    override val parametros: Map<String, String> = emptyMap(),
    override val opcionales: Set<String> = emptySet(),
    override val necesitaInternet: Boolean = false,
    private val resultado: ResultadoHerramienta = ResultadoHerramienta.Ok("ok"),
    override val ejemplos: List<Pair<String, String>> = emptyList(),
    private val conAtajo: (String) -> JsonObject? = { null },
    private val avisar: String? = null,
    private val conAtajoEn: ((String, Set<Idioma>) -> Atajo?)? = null,
) : Herramienta {
    override fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? =
        conAtajoEn?.invoke(texto, idiomas) ?: super.atajoEn(texto, idiomas)
    override fun aviso(args: JsonObject): String? = avisar
    override fun atajo(texto: String): JsonObject? = conAtajo(texto)
    override val descripcion = "herramienta $nombre"
    var llamadas = 0
    var ultimosArgs: JsonObject? = null
    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        llamadas++; ultimosArgs = args
        return resultado
    }
}

class GramaticaTest {
    @Test
    fun sinHerramientasSoloTexto() {
        val g = Gramatica.decision(emptyList())
        assertFalse(g.contains("herramienta"))
        assertTrue(g.startsWith("root ::="))
    }

    @Test
    fun incluyeCadaHerramientaConSusParametros() {
        val g = Gramatica.decision(
            listOf(HerramientaFalsa("hora"), HerramientaFalsa("recordatorio", mapOf("mensaje" to "qué", "minutos" to "cuándo"), setOf("minutos")))
        )
        assertTrue(g.contains("\\\"hora\\\""))
        assertTrue(g.contains("\\\"recordatorio\\\""))
        assertTrue(g.contains("\\\"mensaje\\\""))
        assertTrue(g.contains("\\\"minutos\\\""))
    }
}

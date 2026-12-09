package com.fenixasistente.app.asistente

import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import kotlinx.serialization.json.JsonObject

/** Copia de la de :nucleo (los tests de un módulo no ven los del otro). */
class HerramientaFalsa(
    override val nombre: String,
    override val parametros: Map<String, String> = emptyMap(),
    override val opcionales: Set<String> = emptySet(),
    override val necesitaInternet: Boolean = false,
    private val resultado: ResultadoHerramienta = ResultadoHerramienta.Ok("ok"),
    override val ejemplos: List<Pair<String, String>> = emptyList(),
    private val conAtajo: (String) -> JsonObject? = { null },
) : Herramienta {
    override fun atajo(texto: String): JsonObject? = conAtajo(texto)
    override val descripcion = "herramienta $nombre"
    var llamadas = 0
    var ultimosArgs: JsonObject? = null
    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        llamadas++; ultimosArgs = args
        return resultado
    }
}

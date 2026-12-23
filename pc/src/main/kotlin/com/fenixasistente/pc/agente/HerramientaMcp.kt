package com.fenixasistente.pc.agente

import kotlinx.serialization.json.JsonObject

/** Un trozo de lo que una herramienta le devuelve a Claude. */
sealed interface ContenidoMcp {
    data class Texto(val texto: String) : ContenidoMcp
    data class Imagen(val png: ByteArray) : ContenidoMcp
}

data class RespuestaMcp(val contenido: List<ContenidoMcp>, val error: Boolean = false)

/** Una herramienta que [ServidorMcp] ofrece a Claude. [esquema] es el JSON Schema de los argumentos. */
class HerramientaMcp(
    val nombre: String,
    val descripcion: String,
    val esquema: JsonObject,
    val hacer: suspend (JsonObject) -> RespuestaMcp,
)

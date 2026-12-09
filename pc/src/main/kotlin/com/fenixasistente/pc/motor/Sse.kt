package com.fenixasistente.pc.motor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Un trozo de la respuesta en streaming de llama-server. */
data class FragmentoSse(val texto: String, val fin: Boolean)

/** «data: {"content":"…","stop":false}» → fragmento; líneas vacías, comentarios u otra cosa → null. */
fun parsearSse(linea: String): FragmentoSse? {
    if (!linea.startsWith("data:")) return null
    return runCatching {
        val o = Json.parseToJsonElement(linea.removePrefix("data:").trim()).jsonObject
        FragmentoSse(o["content"]?.jsonPrimitive?.content.orEmpty(), o["stop"]?.jsonPrimitive?.booleanOrNull ?: false)
    }.getOrNull()
}

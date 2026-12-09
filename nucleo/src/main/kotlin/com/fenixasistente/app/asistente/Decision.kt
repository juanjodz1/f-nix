package com.fenixasistente.app.asistente

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Lo que decidió el modelo en el primer paso. */
sealed interface Decision {
    data class Usar(val herramienta: String, val args: JsonObject) : Decision
    data class Responder(val texto: String) : Decision
    data class Invalida(val crudo: String) : Decision
}

object Decisiones {
    fun parsear(salida: String, conocidas: Set<String>): Decision {
        val s = salida.trim()
        if (!s.startsWith("{")) return Decision.Responder(s)
        return runCatching {
            val obj = Json.parseToJsonElement(s).jsonObject
            val nombre = obj.getValue("herramienta").jsonPrimitive.content
            val args = obj["args"]?.jsonObject ?: JsonObject(emptyMap())
            if (nombre in conocidas) Decision.Usar(nombre, args) else Decision.Invalida(s)
        }.getOrElse { Decision.Invalida(s) }
    }
}

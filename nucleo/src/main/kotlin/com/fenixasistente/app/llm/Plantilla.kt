package com.fenixasistente.app.llm

enum class Rol { SISTEMA, USUARIO, ASISTENTE, HERRAMIENTA }

data class Turno(val rol: Rol, val texto: String)

/** Convierte la conversación al formato de chat que entienden los modelos Qwen (ChatML). */
object Plantilla {
    fun chatml(turnos: List<Turno>): String = buildString {
        for (t in turnos) {
            val (rol, texto) = when (t.rol) {
                Rol.SISTEMA -> "system" to t.texto
                Rol.USUARIO -> "user" to t.texto
                Rol.ASISTENTE -> "assistant" to t.texto
                // Qwen no tiene un rol propio para herramientas en este formato simple: va como mensaje del usuario.
                Rol.HERRAMIENTA -> "user" to "Resultado de la herramienta:\n${t.texto}"
            }
            append("<|im_start|>").append(rol).append('\n').append(texto).append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
    }
}

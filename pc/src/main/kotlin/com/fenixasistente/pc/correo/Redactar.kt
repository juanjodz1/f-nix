package com.fenixasistente.pc.correo

import com.fenixasistente.app.asistente.Gramatica
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.llm.MotorLlm
import com.fenixasistente.app.llm.Plantilla
import com.fenixasistente.app.llm.Rol
import com.fenixasistente.app.llm.Turno
import kotlinx.coroutines.flow.toList

/** Pide al modelo un correo corto a partir de la idea del usuario. Responde «Asunto: …», línea vacía y el texto. */
suspend fun redactarCorreo(motor: MotorLlm, idea: String, idioma: Idioma, nombre: String): String {
    val firma = if (nombre.isBlank()) "No firmes con ningún nombre." else "Firma solo con «${nombre.trim()}»."
    val sistema = """
        Escribes correos en nombre del usuario, en primera persona, en ${idioma.nombre}.
        A partir de su idea, escribe un correo corto, natural y amable: saludo, la idea dicha con claridad y una despedida.
        No inventes datos que el usuario no dio. $firma
        Responde exactamente así: una primera línea «Asunto: …», una línea vacía y el texto del correo. Nada más.
    """.trimIndent()
    val prompt = Plantilla.chatml(listOf(Turno(Rol.SISTEMA, sistema), Turno(Rol.USUARIO, idea)))
    return motor.generar(prompt, Gramatica.SOLO_TEXTO, 300).toList().joinToString("")
}

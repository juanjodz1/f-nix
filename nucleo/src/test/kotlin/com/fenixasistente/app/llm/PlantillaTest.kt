package com.fenixasistente.app.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class PlantillaTest {
    @Test
    fun chatml_formatoQwen() {
        val p = Plantilla.chatml(listOf(Turno(Rol.SISTEMA, "S"), Turno(Rol.USUARIO, "hola")))
        assertEquals(
            "<|im_start|>system\nS<|im_end|>\n<|im_start|>user\nhola<|im_end|>\n<|im_start|>assistant\n",
            p,
        )
    }

    @Test
    fun chatml_resultadoDeHerramientaVaComoUsuario() {
        val p = Plantilla.chatml(
            listOf(Turno(Rol.SISTEMA, "S"), Turno(Rol.ASISTENTE, "{}"), Turno(Rol.HERRAMIENTA, "x"))
        )
        assertEquals(
            "<|im_start|>system\nS<|im_end|>\n<|im_start|>assistant\n{}<|im_end|>\n" +
                "<|im_start|>user\nResultado de la herramienta:\nx<|im_end|>\n<|im_start|>assistant\n",
            p,
        )
    }
}

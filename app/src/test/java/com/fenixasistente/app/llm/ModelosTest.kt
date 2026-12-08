package com.fenixasistente.app.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelosTest {
    @Test
    fun elPredeterminadoEsEl1_5B() {
        assertEquals(CatalogoModelos.QWEN_1_5B, CatalogoModelos.predeterminado)
    }

    @Test
    fun porIdDesconocidoEsNull() {
        assertNull(CatalogoModelos.porId("nada"))
        assertEquals(CatalogoModelos.QWEN_1_5B, CatalogoModelos.porId("qwen2.5-1.5b"))
    }

    // El 3B tiene una licencia que no permite uso comercial; Fénix tiene compras de apoyo.
    @Test fun catalogoSoloTiene1_5B() = assertEquals(listOf("qwen2.5-1.5b"), CatalogoModelos.todos.map { it.id })
    @Test fun idDelTresBYaNoSeEncuentra() = assertNull(CatalogoModelos.porId("qwen2.5-3b"))

    @Test
    fun todasLasUrlsSonDelRepoOficialDeQwen() {
        CatalogoModelos.todos.forEach {
            assertTrue(it.url, it.url.startsWith("https://huggingface.co/Qwen/"))
            assertEquals(64, it.sha256.length)
        }
    }
}

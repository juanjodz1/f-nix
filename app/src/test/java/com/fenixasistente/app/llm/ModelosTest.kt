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
        assertEquals(CatalogoModelos.QWEN_3B, CatalogoModelos.porId(CatalogoModelos.QWEN_3B.id))
    }

    @Test
    fun todasLasUrlsSonDelRepoOficialDeQwen() {
        assertEquals(2, CatalogoModelos.todos.size)
        CatalogoModelos.todos.forEach {
            assertTrue(it.url, it.url.startsWith("https://huggingface.co/Qwen/"))
            assertEquals(64, it.sha256.length)
        }
    }
}

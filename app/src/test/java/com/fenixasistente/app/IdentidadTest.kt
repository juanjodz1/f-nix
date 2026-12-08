package com.fenixasistente.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** La app se llama Fénix: ningún rastro del nombre anterior (marca ajena) en el código ni en los recursos. */
class IdentidadTest {
    private val raiz = File("src/main")
    private fun fuentes() = raiz.walkTopDown()
        .filter { it.isFile && it.extension in setOf("kt", "xml", "txt") && "cpp/llama.cpp" !in it.path }

    @Test fun ningunaFuenteDiceJarvis() {
        val conJarvis = fuentes().filter { it.readText().contains("jarvis", ignoreCase = true) }.map { it.path }.toList()
        assertEquals(emptyList<String>(), conJarvis)
    }

    @Test fun manifiestoSeLlamaFenix() {
        assertTrue(File(raiz, "AndroidManifest.xml").readText().contains("android:label=\"Fénix\""))
    }
}

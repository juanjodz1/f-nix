package com.fenixasistente.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** La app se llama Fénix: ningún rastro del nombre anterior (marca ajena) en el código ni en los recursos. */
class IdentidadTest {
    private val raiz = File("src/main")
    // La gramática vieja del detector (en minúscula) se cambia en la Tarea 3 del plan, que quita esta excepción.
    private val pendientesTarea3 = setOf("DetectorFrase.kt", "DetectorVosk.kt")
    private fun fuentes() = raiz.walkTopDown()
        .filter { it.isFile && it.extension in setOf("kt", "xml", "txt") && "cpp/llama.cpp" !in it.path }
        .filter { it.name !in pendientesTarea3 }

    @Test fun ningunaFuenteDiceJarvis() {
        val conJarvis = fuentes().filter { it.readText().contains("jarvis", ignoreCase = true) }.map { it.path }.toList()
        assertEquals(emptyList<String>(), conJarvis)
    }

    @Test fun manifiestoSeLlamaFenix() {
        assertTrue(File(raiz, "AndroidManifest.xml").readText().contains("android:label=\"Fénix\""))
    }
}

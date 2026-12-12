package com.fenixasistente.app.herramientas

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Toda frase que se dice tiene que pasar por el idioma: ninguna herramienta devuelve una cadena fija en español. */
class SinFrasesSueltasNucleoTest {
    @Test
    fun ningunaFraseSuelta() {
        val carpeta = listOf("src/main/kotlin/com/fenixasistente/app/herramientas", "nucleo/src/main/kotlin/com/fenixasistente/app/herramientas")
            .map(::File).first { it.isDirectory }
        val suelta = Regex("""(?:Ok|Error|AccionPendiente)\(\s*"(?!\$\{)|override fun aviso\([^)]*\)[^=]*=\s*"""")
        val malas = carpeta.listFiles()!!.filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { n, l -> if (suelta.containsMatchIn(l)) "${f.name}:${n + 1}: ${l.trim()}" else null }
        }
        assertTrue("Frases sin traducir:\n" + malas.joinToString("\n"), malas.isEmpty())
    }
}

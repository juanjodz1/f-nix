package com.fenixasistente.pc.herramientas

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Toda frase que se dice tiene que pasar por el idioma: ninguna herramienta del PC devuelve una cadena fija en español. */
class SinFrasesSueltasPcTest {
    @Test
    fun ningunaFraseSuelta() {
        val carpeta = listOf("src/main/kotlin/com/fenixasistente/pc/herramientas", "pc/src/main/kotlin/com/fenixasistente/pc/herramientas")
            .map(::File).first { it.isDirectory }
        val suelta = Regex("""(?:Ok|Error|AccionPendiente)\(\s*"(?!\$\{)|override fun aviso\([^)]*\)[^=]*=\s*"""")
        val malas = carpeta.listFiles()!!.filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { n, l -> if (suelta.containsMatchIn(l)) "${f.name}:${n + 1}: ${l.trim()}" else null }
        }
        assertTrue("Frases sin traducir:\n" + malas.joinToString("\n"), malas.isEmpty())
    }
}

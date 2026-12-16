package com.fenixasistente.pc.escritorio

import com.fenixasistente.app.idioma.Idioma
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AtajoEscritorioTest {
    private fun tarea(t: String, i: Idioma) = atajoEscritorio(t, i)?.get("tarea")?.jsonPrimitive?.content

    @Test fun coincidenEnCuatroIdiomas() {
        val si = mapOf(
            Idioma.ES to listOf("usa el escritorio para abrir la calculadora", "Fénix, usa el PC para cambiar el fondo",
                "usa el computador para abrir LibreOffice y escribir hola", "hazlo en el PC: abre los ajustes de sonido"),
            Idioma.IT to listOf("usa il desktop per aprire la calcolatrice", "usa il computer per aprire i file"),
            Idioma.FR to listOf("utilise le bureau pour ouvrir la calculatrice", "utilise l'ordinateur pour ouvrir les fichiers"),
            Idioma.EN to listOf("use the desktop to open the calculator", "use the computer to open files"),
        )
        for ((i, frases) in si) for (f in frases) assertEquals(f, f.removePrefix("Fénix, "), tarea(f, i))
    }

    @Test fun conPosesivoOComa() {
        mapOf(
            Idioma.ES to listOf("Usa mi escritorio para abrir la calculadora.", "usa mi PC para abrir los ajustes",
                "usa el escritorio, para abrir la calculadora"),
            Idioma.IT to listOf("usa il mio computer per aprire la calcolatrice"),
            Idioma.FR to listOf("utilise mon ordinateur pour ouvrir la calculatrice"),
            Idioma.EN to listOf("use my computer to open the calculator", "use my desktop to open files"),
        ).forEach { (i, frases) -> frases.forEach { assertEquals(it, it, tarea(it, i)) } }
    }

    @Test fun utilizaYConectores() {
        for (f in listOf("Fénix utiliza mi escritorio para instalar el juego 2048", "utilizar el PC para abrir los ajustes",
                "usa mi escritorio e instala el juego 2048", "usa el computador y abre la calculadora"))
            assertEquals(f, f.removePrefix("Fénix "), tarea(f, Idioma.ES))
    }

    @Test fun noRobaOtrasOrdenes() {
        val no = mapOf(
            Idioma.ES to listOf("abre el escritorio", "muestra el escritorio", "apaga el PC", "reinicia el computador",
                "usa el escritorio para qué?", "usa el navegador para ver el dólar", "usa el escritorio"),
            Idioma.EN to listOf("go to the desktop", "show the desktop", "use the computer?"),
            Idioma.IT to listOf("mostra il desktop"),
            Idioma.FR to listOf("montre le bureau"),
        )
        for ((i, frases) in no) for (f in frases) assertNull(f, tarea(f, i))
    }
}

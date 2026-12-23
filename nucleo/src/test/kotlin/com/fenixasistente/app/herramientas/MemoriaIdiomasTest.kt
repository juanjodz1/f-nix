package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MemoriaIdiomasTest {
    private val todos = Idioma.entries.toSet()
    private fun en(i: Idioma) = IdiomaActual(todos).apply { valor = i }
    private val datos = DatoDaoFalso()
    private fun Herramienta.arg(t: String, clave: String) = atajoEn(t, todos)?.args?.get(clave)?.jsonPrimitive?.content
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test
    fun recordarDatoEnCuatroIdiomas() {
        val h = HerramientaRecordarDato(datos)
        assertEquals("my dog is called Toby", h.arg("Remember that my dog is called Toby", "dato"))
        assertEquals("mon chien s'appelle Toby", h.arg("souviens-toi que mon chien s'appelle Toby", "dato"))
        assertEquals("il mio cane si chiama Toby", h.arg("ricorda che il mio cane si chiama Toby", "dato"))
        assertEquals(setOf(Idioma.FR), h.atajoEn("rappelle-toi que j'aime le café", todos)!!.idiomas)
    }

    @Test
    fun recordarDatoNoRobaFrasesNormales() {
        val h = HerramientaRecordarDato(datos)
        listOf("remind me to call mom", "I remember that song", "rappelle-moi d'appeler maman", "je me souviens de toi",
            "ricordami di chiamare la mamma", "mi ricordo di lei").forEach { assertNull(it, h.atajoEn(it, todos)) }
        assertNull(HerramientaRecordarDato(datos).atajoEn("Remember that my dog is Toby", setOf(Idioma.ES)))
    }

    @Test
    fun queSabesEnCuatroIdiomas() {
        val h = HerramientaQueSabes(datos)
        assertEquals("my dog", h.arg("What do you know about my dog?", "tema"))
        assertEquals("mon chien", h.arg("Qu'est-ce que tu sais sur mon chien ?", "tema"))
        assertEquals("mio cane", h.arg("Cosa sai del mio cane?", "tema"))
        assertEquals("What is my favorite color", h.arg("What is my favorite color?", "tema"))
        assertEquals("Quel est mon film préféré", h.arg("Quel est mon film préféré ?", "tema"))
    }

    @Test
    fun queSabesNoRobaFrasesNormales() {
        val h = HerramientaQueSabes(datos)
        listOf("What is the capital of France?", "What's the weather in my city?", "What are my reminders?",
            "Quelle est la capitale de l'Italie ?", "Qual è la capitale della Francia?", "Quali sono le notizie del mio paese?")
            .forEach { assertNull(it, h.atajoEn(it, todos)) }
    }

    @Test
    fun frasesDeMemoriaEnIngles() = runTest {
        val i = en(Idioma.EN)
        assertEquals(ResultadoHerramienta.Ok("I'll remember it."), HerramientaRecordarDato(datos, i).ejecutar(args("dato" to "my dog is Toby")))
        assertEquals(ResultadoHerramienta.Error("What do you want me to remember?"), HerramientaRecordarDato(datos, i).ejecutar(JsonObject(emptyMap())))
        val q = HerramientaQueSabes(datos, i)
        assertEquals(ResultadoHerramienta.Ok("I know that your dog is Toby.", ajeno = true), q.ejecutar(args("tema" to "my dog")))
        assertEquals(ResultadoHerramienta.Ok("I don't have anything saved about that."), q.ejecutar(args("tema" to "my car")))
    }

    @Test
    fun frasesDeMemoriaEnFrancesEItaliano() = runTest {
        datos.insertar(Dato(texto = "mon chien s'appelle Toby", creado = 0))
        assertEquals(ResultadoHerramienta.Ok("Je sais que ton chien s'appelle Toby.", ajeno = true),
            HerramientaQueSabes(datos, en(Idioma.FR)).ejecutar(args("tema" to "mon chien")))
        assertEquals(ResultadoHerramienta.Ok("Me lo ricorderò."), HerramientaRecordarDato(datos, en(Idioma.IT)).ejecutar(args("dato" to "x")))
    }
}

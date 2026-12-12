package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotasIdiomasTest {
    private val todos = Idioma.entries.toSet()
    private fun en(i: Idioma) = IdiomaActual(todos).apply { valor = i }
    private val notas = NotaDaoFalso()

    private fun Herramienta.arg(t: String, clave: String) = atajoEn(t, todos)?.args?.get(clave)?.jsonPrimitive?.content

    @Test
    fun anotarEnCuatroIdiomas() {
        val h = HerramientaAnotar(notas)
        assertEquals("buy milk", h.arg("take a note buy milk", "texto"))
        assertEquals("call mom tomorrow", h.arg("Make a note that call mom tomorrow", "texto"))
        assertEquals("je dois appeler maman", h.arg("note que je dois appeler maman", "texto"))
        assertEquals("il faut du pain", h.arg("prends note qu'il faut du pain", "texto"))
        assertEquals("comprare il pane", h.arg("annota comprare il pane", "texto"))
        assertEquals("devo chiamare Luca", h.arg("prendi nota che devo chiamare Luca", "texto"))
        assertEquals(setOf(Idioma.EN), h.atajoEn("take a note buy milk", todos)!!.idiomas)
        assertEquals(setOf(Idioma.IT), h.atajoEn("annota comprare il pane", todos)!!.idiomas)
    }

    @Test
    fun anotarNoRobaFrasesNormales() {
        val h = HerramientaAnotar(notas)
        listOf("I wrote a note yesterday", "can you take a note?", "la note était bonne", "quelle note j'ai eu ?",
            "la nota era bella", "che nota ho preso?").forEach { assertNull(it, h.atajoEn(it, todos)) }
    }

    @Test
    fun anotarAndroidSoloEspanol() {
        assertNull(HerramientaAnotar(notas).atajoEn("take a note buy milk", setOf(Idioma.ES)))
        assertNull(HerramientaAnotar(notas).atajo("take a note buy milk"))
    }

    @Test
    fun leerNotasEnCuatroIdiomas() {
        val h = HerramientaLeerNotas(notas)
        listOf("read my notes", "What notes do I have?", "lis mes notes", "Quelles sont mes notes ?", "leggi le mie note",
            "che note ho?").forEach { assertEquals(it, JsonObject(emptyMap()), h.atajoEn(it, todos)?.args) }
        listOf("I like my notes app", "j'aime mes notes de musique", "le mie note di viaggio sono belle")
            .forEach { assertNull(it, h.atajoEn(it, todos)) }
    }

    @Test
    fun borrarNotaEnCuatroIdiomas() {
        val h = HerramientaBorrarNota(notas)
        assertEquals("2", h.arg("delete note 2", "numero"))
        assertEquals("two", h.arg("remove the note number two", "numero"))
        assertEquals("3", h.arg("efface la note 3", "numero"))
        assertEquals("1", h.arg("cancella la nota 1", "numero"))
        listOf("delete the notes app", "efface tout", "cancella la nota?").forEach { assertNull(it, h.atajoEn(it, todos)) }
        assertEquals(2, numeroDesdeTexto("two"))
        assertEquals(2, numeroDesdeTexto("deuxième"))
        assertEquals(3, numeroDesdeTexto("terza"))
    }

    @Test
    fun frasesDeNotasEnIngles() = runTest {
        val i = en(Idioma.EN)
        assertEquals(ResultadoHerramienta.Ok("Noted."), HerramientaAnotar(notas, idioma = i).ejecutar(args("texto" to "milk")))
        assertEquals(ResultadoHerramienta.Error("What should I note?"), HerramientaAnotar(notas, idioma = i).ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Ok("You don't have any notes."), HerramientaLeerNotas(NotaDaoFalso(), i).ejecutar(JsonObject(emptyMap())))
        val dao = NotaDaoFalso().apply { insertar(Nota(texto = "pan.", creada = 0)) }
        val r = HerramientaBorrarNota(dao, i).ejecutar(args("numero" to "1")) as ResultadoHerramienta.Confirmar
        assertEquals("Delete note 1: pan", r.accion.resumen)
        assertEquals("Should I delete note 1: pan?", r.accion.lectura)
        assertEquals("Note deleted.", r.accion.ejecutar())
        assertEquals(ResultadoHerramienta.Error("There's no note 5."), HerramientaBorrarNota(dao, i).ejecutar(args("numero" to "5")))
    }

    @Test
    fun frasesDeNotasEnFrancesEItaliano() = runTest {
        assertEquals(ResultadoHerramienta.Ok("C'est noté."), HerramientaAnotar(notas, idioma = en(Idioma.FR)).ejecutar(args("texto" to "pain")))
        assertEquals(ResultadoHerramienta.Ok("Annotato."), HerramientaAnotar(notas, idioma = en(Idioma.IT)).ejecutar(args("texto" to "pane")))
    }

    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
}

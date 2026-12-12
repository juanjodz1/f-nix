package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.app.datos.RecordatorioDao
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

private class RecordatorioDaoFalso : RecordatorioDao {
    val lista = mutableListOf<Recordatorio>()
    override suspend fun insertar(r: Recordatorio): Long { val id = lista.size + 1L; lista += r.copy(id = id); return id }
    override suspend fun todos() = lista.toList()
    override suspend fun borrar(id: Long) { lista.removeAll { it.id == id } }
    override suspend fun pendientes() = lista.filter { !it.hecho }.sortedBy { it.cuando }
    override suspend fun marcarHecho(id: Long) {}
}

class RecordatoriosIdiomasTest {
    private val todos = Idioma.entries.toSet()
    private fun en(i: Idioma) = IdiomaActual(todos).apply { valor = i }
    private val ahora = LocalDateTime.of(2026, 12, 12, 10, 0) // sábado
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test
    fun cuandoEnVozPorIdioma() {
        val hoy = ahora.withHour(15).withMinute(17)
        val manana = hoy.plusDays(1)
        val otro = LocalDateTime.of(2026, 12, 20, 9, 5)
        assertEquals("a las 3:17 de la tarde", cuandoEnVoz(hoy, ahora))
        assertEquals("at 3:17 PM", cuandoEnVoz(hoy, ahora, Idioma.EN))
        assertEquals("tomorrow at 3:17 PM", cuandoEnVoz(manana, ahora, Idioma.EN))
        assertEquals("on December 20 at 9:05 AM", cuandoEnVoz(otro, ahora, Idioma.EN))
        assertEquals("à 15 h 17", cuandoEnVoz(hoy, ahora, Idioma.FR))
        assertEquals("demain à 15 h 17", cuandoEnVoz(manana, ahora, Idioma.FR))
        assertEquals("le 20 décembre à 9 h 05", cuandoEnVoz(otro, ahora, Idioma.FR))
        assertEquals("alle 15:17", cuandoEnVoz(hoy, ahora, Idioma.IT))
        assertEquals("domani alle 15:17", cuandoEnVoz(manana, ahora, Idioma.IT))
        assertEquals("il 20 dicembre alle 9:05", cuandoEnVoz(otro, ahora, Idioma.IT))
    }

    @Test
    fun diasEnOtrosIdiomas() {
        assertEquals(ahora.plusDays(1).withHour(17).withMinute(0), calcularMomento(null, "17:00", ahora, "tomorrow"))
        assertEquals(ahora.plusDays(1).withHour(17).withMinute(0), calcularMomento(null, "17:00", ahora, "demain"))
        assertEquals(ahora.plusDays(2).withHour(17).withMinute(0), calcularMomento(null, "17:00", ahora, "dopodomani"))
        assertEquals(ahora.plusDays(2).withHour(17).withMinute(0), calcularMomento(null, "17:00", ahora, "Monday"))
        assertEquals(ahora.plusDays(6).withHour(17).withMinute(0), calcularMomento(null, "17:00", ahora, "vendredi"))
        assertEquals(ahora.plusDays(5).withHour(17).withMinute(0), calcularMomento(null, "17:00", ahora, "giovedì"))
    }

    @Test
    fun verRecordatoriosEnCuatroIdiomas() {
        val h = HerramientaVerRecordatorios(RecordatorioDaoFalso())
        listOf("What reminders do I have?", "show me my reminders", "Quels sont mes rappels ?", "lis-moi mes rappels",
            "Quali promemoria ho?", "leggimi i promemoria").forEach { assertNotNull(it, h.atajoEn(it, todos)) }
        listOf("remind me to call mom", "rappelle-moi d'appeler maman", "ricordami di comprare il pane", "I hate reminders")
            .forEach { assertNull(it, h.atajoEn(it, todos)) }
        assertNull(h.atajoEn("What reminders do I have?", setOf(Idioma.ES)))
        assertEquals(setOf(Idioma.IT), h.atajoEn("Quali promemoria ho?", todos)!!.idiomas)
    }

    @Test
    fun frasesDeRecordatoriosEnIngles() = runTest {
        val i = en(Idioma.EN)
        val dao = RecordatorioDaoFalso()
        val h = HerramientaRecordatorio(dao, { true }, i) { ahora }
        assertEquals(ResultadoHerramienta.Ok("I'll remind you at 3:17 PM."), h.ejecutar(args("mensaje" to "buy bread", "hora" to "15:17")))
        assertEquals(ResultadoHerramienta.Error("What do you want me to remind you about?"), h.ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Error("For when? Tell me in how many minutes, or what day and time."), h.ejecutar(args("mensaje" to "x")))
        val ver = HerramientaVerRecordatorios(dao, i) { ahora }
        assertEquals(ResultadoHerramienta.Ok("buy bread, at 3:17 PM."), ver.ejecutar(JsonObject(emptyMap())))
        assertEquals(ResultadoHerramienta.Ok("You don't have any pending reminders."),
            HerramientaVerRecordatorios(RecordatorioDaoFalso(), i) { ahora }.ejecutar(JsonObject(emptyMap())))
    }

    @Test
    fun frasesDeRecordatoriosEnFrancesEItaliano() = runTest {
        val fr = HerramientaRecordatorio(RecordatorioDaoFalso(), { true }, en(Idioma.FR)) { ahora }
        assertEquals(ResultadoHerramienta.Ok("Je te le rappellerai demain à 9 h 00."), fr.ejecutar(args("mensaje" to "x", "hora" to "9:00", "dia" to "demain")))
        val it = HerramientaRecordatorio(RecordatorioDaoFalso(), { true }, en(Idioma.IT)) { ahora }
        assertEquals(ResultadoHerramienta.Ok("Te lo ricorderò alle 15:17."), it.ejecutar(args("mensaje" to "x", "hora" to "15:17")))
    }
}

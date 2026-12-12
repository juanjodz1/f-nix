package com.fenixasistente.app.idioma

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.idioma.Idioma.EN
import com.fenixasistente.app.idioma.Idioma.ES
import com.fenixasistente.app.idioma.Idioma.FR
import com.fenixasistente.app.idioma.Idioma.IT
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class IdiomaTest {
    private val todos = Idioma.entries.toSet()

    @Test
    fun elegirDevuelveElDeCadaIdioma() {
        assertEquals("a", ES.elegir("a", "b", "c", "d"))
        assertEquals("b", IT.elegir("a", "b", "c", "d"))
        assertEquals("c", FR.elegir("a", "b", "c", "d"))
        assertEquals("d", EN.elegir("a", "b", "c", "d"))
    }

    @Test
    fun idiomaActualPorDefectoEsSoloEspanol() {
        val i = IdiomaActual()
        assertEquals(setOf(ES), i.aceptados)
        assertFalse(i.multilingue)
        assertEquals(ES, i.valor)
        assertEquals("hola", i.t("hola", "ciao", "salut", "hi"))
    }

    @Test
    fun reglaCambiaConFraseLarga() {
        assertEquals(EN, ReglaIdioma.deTurno(ES, EN, "turn on the lights please", todos))
    }

    @Test
    fun reglaNoCambiaConFraseCorta() {
        assertEquals(FR, ReglaIdioma.deTurno(FR, ES, "ok", todos))
        assertEquals(FR, ReglaIdioma.deTurno(FR, EN, "yes thanks", todos))
    }

    @Test
    fun reglaNoCambiaSiNoHayDetectado() {
        assertEquals(IT, ReglaIdioma.deTurno(IT, null, "una frase bastante larga", todos))
    }

    @Test
    fun reglaNoCambiaAIdiomaNoAceptado() {
        assertEquals(ES, ReglaIdioma.deTurno(ES, EN, "turn on the lights", setOf(ES)))
    }

    @Test
    fun coincidirDevuelveTodosLosIdiomas() {
        val m: Map<Idioma, (String) -> Int?> = mapOf(
            ES to { t -> if (t == "pausa") 1 else null },
            IT to { t -> if (t == "pausa") 2 else null },
        )
        assertEquals(1 to setOf(ES, IT), coincidir("pausa", todos, m))
        assertEquals(2 to setOf(IT), coincidir("pausa", setOf(IT), m))
        assertNull(coincidir("otra", todos, m))
    }

    @Test
    fun atajoEnPorDefectoEsEspanol() {
        val h = object : Herramienta {
            override val nombre = "falsa"
            override val descripcion = "x"
            override fun atajo(texto: String) = if (texto == "x") JsonObject(emptyMap()) else null
            override suspend fun ejecutar(args: JsonObject) = ResultadoHerramienta.Ok("")
        }
        assertEquals(Atajo(JsonObject(emptyMap()), setOf(ES)), h.atajoEn("x", todos))
        assertNull(h.atajoEn("y", todos))
    }
}

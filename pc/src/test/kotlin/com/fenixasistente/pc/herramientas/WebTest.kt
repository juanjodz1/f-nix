package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.ok
import com.fenixasistente.pc.web.Busqueda
import com.fenixasistente.pc.web.ResultadoWeb
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebTest {
    private fun consulta(t: String) = JsonObject(mapOf("consulta" to JsonPrimitive(t)))

    @Test fun atajoBusca() {
        assertEquals("requisitos de elden ring", atajoAbrirBusqueda("Busca requisitos de elden ring")?.texto("consulta"))
        assertEquals("trucos de minecraft", atajoAbrirBusqueda("búscame trucos de minecraft")?.texto("consulta"))
        assertEquals("el clima de cali", atajoAbrirBusqueda("Fénix, busca el clima de Cali en Google")?.texto("consulta"))
        assertEquals("hollow knight silksong", atajoAbrirBusqueda("busca hollow knight silksong en internet.")?.texto("consulta"))
        assertEquals("malenia", atajoAbrirBusqueda("buscar Malenia en Firefox")?.texto("consulta"))
    }

    @Test fun buscaSinNadaNoEsAtajo() {
        assertNull(atajoAbrirBusqueda("busca"))
        assertNull(atajoAbrirBusqueda("busca en google"))
        assertNull(atajoAbrirBusqueda("¿qué buscas?"))
        assertNull(atajoAbrirBusqueda("¿cuándo sale silksong?"))
    }

    @Test fun abreFirefoxConLaConsulta() = runBlocking {
        val c = ComandosFalsos(mapOf("sh -c command -v firefox" to ok("/usr/bin/firefox"), "setsid -f firefox --search malenia" to ok()))
        val r = HerramientaAbrirBusqueda(c).ejecutar(consulta("malenia"))
        assertTrue(r is ResultadoHerramienta.Ok)
        assertEquals(listOf("setsid", "-f", "firefox", "--search", "malenia"), c.llamadas.last())
    }

    @Test fun consultaConGuionNoEsOpcionDeFirefox() = runBlocking {
        val c = ComandosFalsos(mapOf("sh -c command -v firefox" to ok("/usr/bin/firefox"), "setsid -f firefox --search  --headless" to ok()))
        val r = HerramientaAbrirBusqueda(c).ejecutar(consulta("--headless"))
        assertTrue(r.toString(), r is ResultadoHerramienta.Ok)
        val args = c.llamadas.last()
        assertEquals(listOf("setsid", "-f", "firefox", "--search"), args.take(4))
        assertEquals(5, args.size)
        assertTrue(args[4], !args[4].startsWith("-") && "--headless" in args[4])
    }

    @Test fun argumentoDeBusquedaNuncaEmpiezaConGuion() {
        assertEquals("malenia", argumentoBusqueda("malenia"))
        assertEquals("precio -usado", argumentoBusqueda("precio -usado"))
        for (q in listOf("-P perfil", "--headless", "-", "—x", "-5 grados")) {
            val a = argumentoBusqueda(q)
            assertTrue(a, !a.startsWith("-") && a.trim() == q.trim())
        }
    }

    @Test fun sinFirefoxLoDice() = runBlocking {
        val r = HerramientaAbrirBusqueda(ComandosFalsos()).ejecutar(consulta("malenia"))
        assertTrue(r is ResultadoHerramienta.Error && "Firefox" in r.mensaje)
    }

    private val wiki = ResultadoWeb("Malenia | Elden Ring Wiki", "https://eldenring.wiki.fextralife.com/Malenia", "Malenia es un jefe opcional.")
    private val guia = ResultadoWeb("Guía", "https://www.ejemplo.com/g", "Usa sangrado.")

    @Test fun resultadoEsExternoYNombraLaPagina() = runBlocking {
        val r = HerramientaBuscarWeb { Busqueda.Ok(listOf(wiki, guia), wiki to "Malenia es débil al sangrado.") }
            .ejecutar(consulta("debilidad de malenia"))
        r as ResultadoHerramienta.Ok
        assertTrue(r.externo)
        assertTrue(r.texto, "eldenring.wiki.fextralife.com" in r.texto)
        assertTrue(r.texto, "Malenia es débil al sangrado." in r.texto)
        assertTrue(r.texto, "www.ejemplo.com" in r.texto)
    }

    @Test fun bloqueadoOfreceFirefox() = runBlocking {
        val r = HerramientaBuscarWeb { Busqueda.Bloqueado }.ejecutar(consulta("malenia"))
        assertTrue(r is ResultadoHerramienta.Error && "busca malenia" in r.mensaje)
    }

    @Test fun sinResultadosOfreceFirefox() = runBlocking {
        val r = HerramientaBuscarWeb { Busqueda.Ok(emptyList(), null) }.ejecutar(consulta("xyzzy"))
        assertTrue(r is ResultadoHerramienta.Error && "Firefox" in r.mensaje)
    }

    @Test fun resultadoNoPasaDelLimite() = runBlocking {
        val largo = ResultadoWeb("T".repeat(300), "https://a.com/", "R".repeat(2000))
        val r = HerramientaBuscarWeb { Busqueda.Ok(List(5) { largo }, largo to "X".repeat(5000)) }.ejecutar(consulta("x"))
        assertTrue((r as ResultadoHerramienta.Ok).texto.length <= LIMITE_BUSQUEDA)
    }

    @Test fun sinConsultaPideUna() = runBlocking {
        assertTrue(HerramientaBuscarWeb { error("no debía buscar") }.ejecutar(JsonObject(emptyMap())) is ResultadoHerramienta.Error)
    }
}

package com.fenixasistente.app.panel

import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.LocalDate

class HerramientaPanelMovilTest {
    @get:Rule val tmp = TemporaryFolder()
    private val cuenta = CuentaCorreo("alguien@example.com", "clave-de-prueba")
    private var abiertas = 0
    private var conexiones = 0

    private fun herramienta(
        conCuenta: Boolean = true, dia: Int = 23, idioma: IdiomaActual = IdiomaActual(), bloqueado: Boolean = false,
        buzon: BuzonPanel = BuzonPanel { BORRADOR_PRUEBA },
    ): HerramientaPanelMovil {
        val repo = RepositorioPanel({ if (conCuenta) cuenta else null }, BuzonPanel { conexiones++; buzon.leer(it) },
            CopiaPanelMovil(File(tmp.root, "panel/panel.txt")), hoy = { LocalDate.of(2026, 12, dia) })
        return HerramientaPanelMovil(repo, abrirPantalla = { abiertas++; !bloqueado }, idioma = idioma)
    }

    private fun texto(r: ResultadoHerramienta) = when (r) {
        is ResultadoHerramienta.Ok -> r.texto
        is ResultadoHerramienta.Error -> r.mensaje
        else -> error("inesperado: $r")
    }

    @Test fun atajos() {
        val h = herramienta()
        assertEquals("abrir", h.atajo("Abre mi panel")?.texto("accion"))
        assertEquals("hoy", h.atajo("¿Qué tengo hoy?")?.texto("accion"))
        assertNull(h.atajo("pregúntale a contenido qué subo"))
        assertNull(h.atajo("abre WhatsApp"))
    }

    @Test fun queTengoHoyLeeParaLeerComoTextoAjeno() = runTest {
        val r = herramienta().ejecutar(herramienta().atajo("¿qué tengo hoy?")!!)
        assertEquals(ResultadoHerramienta.Ok("Hoy sale «La cinta» a las 6. Nada urgente.", ajeno = true), r)
    }

    @Test fun avisaSiNoEsDeHoy() = runTest {
        val r = herramienta(dia = 24).ejecutar(herramienta().atajo("qué tengo hoy")!!) as ResultadoHerramienta.Ok
        assertTrue(r.ajeno)
        assertEquals("Ojo, esto es del 23/12. Hoy sale «La cinta» a las 6. Nada urgente.", r.texto)
    }

    @Test fun abreLaPantalla() = runTest {
        val r = herramienta().ejecutar(herramienta().atajo("abre mi panel")!!)
        assertTrue(r is ResultadoHerramienta.Ok)
        assertEquals(1, abiertas)
        assertEquals(0, conexiones)
    }

    @Test fun apagadaNoSeConectaYDiceComoActivarla() = runTest {
        val h = herramienta(conCuenta = false)
        val r = texto(h.ejecutar(h.atajo("qué tengo hoy")!!))
        assertTrue(r, "Ajustes" in r)
        assertEquals(0, conexiones)
        // Abrir la pantalla sí se puede: allí explica cómo activarla.
        val a = texto(h.ejecutar(h.atajo("abre mi panel")!!))
        assertTrue(a, "Ajustes" in a)
        assertEquals(1, abiertas)
    }

    @Test fun sinRedNiCopiaLoDiceClaro() = runTest {
        val h = herramienta(buzon = { throw IOException() })
        val r = h.ejecutar(h.atajo("qué tengo hoy")!!)
        assertTrue(r is ResultadoHerramienta.Error)
        assertTrue(texto(r), "internet" in texto(r))
    }

    @Test fun laClaveRechazadaNoSeRepite() = runTest {
        val h = herramienta(buzon = { throw ClaveRechazada() })
        val r = texto(h.ejecutar(h.atajo("qué tengo hoy")!!))
        assertTrue(r, "contraseña" in r)
        assertFalse(r, cuenta.clave in r)
    }

    @Test fun enOtroIdioma() = runTest {
        val i = IdiomaActual(Idioma.entries.toSet()).also { it.valor = Idioma.EN }
        val h = herramienta(dia = 24, idioma = i)
        val a = h.atajoEn("what do I have today", setOf(Idioma.EN))!!
        val r = h.ejecutar(a.args) as ResultadoHerramienta.Ok
        assertTrue(r.texto, r.texto.startsWith("Note, this is from December 23."))
    }

    @Test fun noPrometeAgentes() {
        val h = herramienta()
        assertFalse("agente" in h.descripcion.lowercase())
        assertEquals(setOf("accion"), h.parametros.keys)
    }
}

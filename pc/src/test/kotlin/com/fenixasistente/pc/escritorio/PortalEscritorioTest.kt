package com.fenixasistente.pc.escritorio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/** Bus de mentira: responde al instante cada pedido con lo que se le diga. */
class BusEscritorioFalso(
    private val codigoStart: Int = 0,
    private val resultadosStart: Map<String, Any?> = mapOf("streams" to listOf(42), "restore_token" to "abc"),
) : BusEscritorio {
    override val nombreUnico = ":1.7"
    val llamadas = mutableListOf<Pair<String, Any?>>()
    private val oyentes = mutableMapOf<String, (Int, Map<String, Any?>) -> Unit>()
    private var alCerrar: (() -> Unit)? = null
    var cerradas = 0

    override fun alResponder(ruta: String, cb: (Int, Map<String, Any?>) -> Unit): AutoCloseable {
        oyentes[ruta] = cb
        return AutoCloseable { oyentes.remove(ruta) }
    }
    override fun alCerrarSesion(sesion: String, cb: () -> Unit): AutoCloseable { alCerrar = cb; return AutoCloseable { alCerrar = null } }
    private fun responder(opciones: Map<String, Any>, codigo: Int, res: Map<String, Any?>) {
        val ruta = "/org/freedesktop/portal/desktop/request/1_7/${opciones["handle_token"]}"
        oyentes[ruta]!!(codigo, res)
    }
    override fun crearSesion(opciones: Map<String, Any>) {
        llamadas += "crear" to opciones
        responder(opciones, 0, mapOf("session_handle" to "/org/freedesktop/portal/desktop/session/1_7/s1"))
    }
    override fun elegirDispositivos(sesion: String, opciones: Map<String, Any>) { llamadas += "dispositivos" to opciones; responder(opciones, 0, emptyMap()) }
    override fun elegirFuentes(sesion: String, opciones: Map<String, Any>) { llamadas += "fuentes" to opciones; responder(opciones, 0, emptyMap()) }
    override fun empezar(sesion: String, opciones: Map<String, Any>) { llamadas += "empezar" to opciones; responder(opciones, codigoStart, resultadosStart) }
    override fun moverAbsoluto(sesion: String, stream: Int, x: Double, y: Double) { llamadas += "mover" to listOf(sesion, stream, x, y) }
    override fun boton(sesion: String, codigo: Int, estado: Int) { llamadas += "boton" to listOf(codigo, estado) }
    override fun rueda(sesion: String, eje: Int, pasos: Int) { llamadas += "rueda" to listOf(eje, pasos) }
    override fun keysym(sesion: String, keysym: Int, estado: Int) { llamadas += "tecla" to listOf(keysym, estado) }
    override fun cerrarSesion(sesion: String) { cerradas++ }
    fun gnomeCierra() = alCerrar!!()
    fun opciones(nombre: String) = llamadas.last { it.first == nombre }.second as Map<*, *>
}

class PortalEscritorioTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun archivo() = tmp.root.resolve("escritorio-permiso")

    @Test fun abrirPideTecladoYPunteroConPersistencia() = runBlocking {
        val bus = BusEscritorioFalso()
        assertEquals(AperturaControl.Lista, PortalEscritorio({ bus }, archivo()).abrir())
        assertEquals(3, bus.opciones("dispositivos")["types"])
        assertEquals(2, bus.opciones("dispositivos")["persist_mode"])
        assertFalse(bus.opciones("dispositivos").containsKey("restore_token"))
        assertEquals(1, bus.opciones("fuentes")["types"])
    }

    @Test fun guardaYUsaElToken() = runBlocking {
        PortalEscritorio({ BusEscritorioFalso() }, archivo()).abrir()
        assertEquals("abc", archivo().readText())
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(archivo().toPath())))
        val bus2 = BusEscritorioFalso()
        PortalEscritorio({ bus2 }, archivo()).abrir()
        assertEquals("abc", bus2.opciones("dispositivos")["restore_token"])
    }

    @Test fun negarEsNegada() = runBlocking {
        val bus = BusEscritorioFalso(codigoStart = 1)
        assertEquals(AperturaControl.Negada, PortalEscritorio({ bus }, archivo()).abrir())
        assertFalse(archivo().exists())
        assertEquals(1, bus.cerradas)
    }

    @Test fun moverUsaElStream() = runBlocking {
        val bus = BusEscritorioFalso()
        val p = PortalEscritorio({ bus }, archivo())
        p.abrir()
        p.mover(10.0, 20.0)
        assertEquals(listOf("/org/freedesktop/portal/desktop/session/1_7/s1", 42, 10.0, 20.0), bus.llamadas.last().second)
    }

    @Test fun sinAbrirNoHaceNada() = runBlocking {
        val bus = BusEscritorioFalso()
        PortalEscritorio({ bus }, archivo()).tecla(0x61, true)
        assertTrue(bus.llamadas.isEmpty())
    }

    @Test fun gnomeCierraLaSesion() = runBlocking {
        val bus = BusEscritorioFalso()
        val p = PortalEscritorio({ bus }, archivo())
        p.abrir()
        assertFalse(p.cortadoPorGnome)
        bus.gnomeCierra()
        assertTrue(p.cortadoPorGnome)
    }

    @Test fun cerrarUnaSolaVez() = runBlocking {
        val bus = BusEscritorioFalso()
        val p = PortalEscritorio({ bus }, archivo())
        p.abrir(); p.cerrar(); p.cerrar()
        assertEquals(1, bus.cerradas)
    }

    @Test fun teclasYBotonesConEstado() = runBlocking {
        val bus = BusEscritorioFalso()
        val p = PortalEscritorio({ bus }, archivo())
        p.abrir()
        p.boton(0x110, true); p.tecla(0x61, false); p.rueda(0, 3)
        assertEquals(listOf("boton" to listOf(0x110, 1), "tecla" to listOf(0x61, 0), "rueda" to listOf(0, 3)), bus.llamadas.takeLast(3))
    }
}

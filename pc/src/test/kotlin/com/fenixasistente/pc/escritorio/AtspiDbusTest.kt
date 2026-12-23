package com.fenixasistente.pc.escritorio

import kotlinx.coroutines.runBlocking
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Un objeto accesible exportado en un bus de prueba: así se prueban las firmas D-Bus de verdad (sin GNOME). */
private class ObjetoFalso(
    private val ruta: String,
    private val rol: String,
    private val nombre: String,
    private val bits: Long,
    var hijos: List<RefAtspi> = emptyList(),
) : AccesibleAtspi, AccionAtspi, ComponenteAtspi, Properties {
    var pulsado = 0
    var enfocado = 0
    override fun getObjectPath() = ruta
    override fun GetChildren() = hijos
    override fun GetRoleName() = rol
    override fun GetState() = listOf(UInt32(bits), UInt32(0))
    override fun DoAction(indice: Int): Boolean { pulsado++; return indice == 0 }
    override fun GrabFocus(): Boolean { enfocado++; return true }
    @Suppress("UNCHECKED_CAST")
    override fun <A : Any?> Get(iface: String, prop: String): A = (if (prop == "Name") nombre else "") as A
    override fun <A : Any?> Set(iface: String, prop: String, valor: A) {}
    override fun GetAll(iface: String): Map<String, Variant<*>> = mapOf("Name" to Variant(nombre))
}

private class BusFalso(private val direccion: String) : BusA11y {
    override fun getObjectPath() = "/org/a11y/bus"
    override fun GetAddress() = direccion
}

class AtspiDbusTest {
    private var demonio: Process? = null
    private var servidor: DBusConnection? = null
    private lateinit var direccion: String

    @Before
    fun arrancar() {
        val dbus = listOf("/usr/bin/dbus-daemon", "/bin/dbus-daemon").map(::File).firstOrNull { it.canExecute() }
        assumeTrue("sin dbus-daemon", dbus != null)
        val p = ProcessBuilder(dbus!!.path, "--session", "--nofork", "--print-address=1").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        demonio = p
        direccion = p.inputStream.bufferedReader().readLine().trim()
        servidor = DBusConnectionBuilder.forAddress(direccion).withShared(false).build()
    }

    @After
    fun parar() {
        runCatching { servidor?.close() }
        demonio?.destroy()
    }

    @Test
    fun recorreElArbolPorDbusYPulsa() = runBlocking {
        val s = servidor!!
        s.requestBusName(NodoAtspi.REGISTRO)
        s.requestBusName("org.a11y.Bus")
        val yo = NodoAtspi.REGISTRO
        fun ref(r: String) = RefAtspi(yo, DBusPath(r))
        val mostrado = (1L shl 25) or (1L shl 30) or (1L shl 8)
        val boton = ObjetoFalso("/a/boton", "push button", "Guardar", mostrado)
        val oculto = ObjetoFalso("/a/oculto", "push button", "Oculto", 1L shl 8)
        val ventana = ObjetoFalso("/a/ventana", "frame", "Documento", mostrado or (1L shl 1), listOf(ref("/a/boton"), ref("/a/oculto")))
        val app = ObjetoFalso("/a/app", "application", "Editor", 0, listOf(ref("/a/ventana")))
        val raiz = ObjetoFalso(NodoAtspi.RAIZ, "desktop frame", "main", 0, listOf(ref("/a/app")))
        listOf(boton, oculto, ventana, app, raiz).forEach { s.exportObject(it) }
        s.exportObject(BusFalso(direccion))

        // Dirección del bus de accesibilidad por org.a11y.Bus.GetAddress, como en GNOME.
        val conexion = ConexionAtspi.abrir { DBusConnectionBuilder.forAddress(direccion).withShared(false).build() }
        try {
            val arbol = ArbolAtspi(abrirRaiz = { NodoAtspi.raiz(conexion) })
            val e = arbol.leer()
            assertEquals(
                listOf("[1] application «Editor»", "  [2] frame «Documento» (active)", "    [3] push button «Guardar»"),
                textoDeArbol(e).lines(),
            )
            assertFalse(arbol.ultimaCortada)
            assertTrue(arbol.pulsar(3))
            assertEquals(1, boton.pulsado)
            assertTrue(arbol.enfocar(3))
            assertEquals(1, boton.enfocado)
            assertFalse(arbol.pulsar(4))
        } finally {
            conexion.close()
        }
    }
}

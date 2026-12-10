package com.fenixasistente.pc.pantalla

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Portal de mentiras: responde con [codigo] y [archivo] (o nunca, si [responde] es false). */
private class BusFalso(
    private val codigo: Int = 0,
    private val archivo: File? = null,
    private val responde: Boolean = true,
) : BusPortal {
    val pasos: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    private var oyente: ((Int, String?) -> Unit)? = null
    private var rutaOida: String? = null
    override val nombreUnico = ":1.7"

    override fun alResponder(ruta: String, cb: (Int, String?) -> Unit): AutoCloseable {
        pasos += "escuchar $ruta"; rutaOida = ruta; oyente = cb
        return AutoCloseable { pasos += "dejar de escuchar" }
    }

    override fun cerrarSolicitud(ruta: String) { pasos += "cerrar $ruta" }

    override fun pedirCaptura(token: String) {
        pasos += "pedir $token"
        if (rutaOida != rutaSolicitud(nombreUnico, token)) error("escuchó otra ruta: $rutaOida")
        if (responde) oyente?.invoke(codigo, archivo?.toURI()?.toString())
    }
}

class CapturaPortalTest {
    @Test fun okLeeYBorraElArchivo() = runBlocking {
        val f = File.createTempFile("Captura de pantalla", ".png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val r = CapturaPortal(BusFalso(0, f)).capturar()
        assertTrue(r is ResultadoCaptura.Ok)
        assertArrayEquals(byteArrayOf(1, 2, 3), (r as ResultadoCaptura.Ok).png)
        assertFalse("la foto debe borrarse", f.exists())
    }

    @Test fun negadaDaMensaje() = runBlocking {
        assertEquals(ResultadoCaptura.Negada, CapturaPortal(BusFalso(1)).capturar())
    }

    @Test fun sinRespuestaVenceElPlazo() = runBlocking {
        val bus = BusFalso(responde = false)
        val r = CapturaPortal(bus, plazoMs = 100).capturar()
        assertTrue(r is ResultadoCaptura.Fallo)
        assertEquals("dejar de escuchar", bus.pasos.last())
        // Si no, GNOME puede tomar la foto más tarde (al dar «Permitir») y dejarla en Imágenes.
        assertTrue(bus.pasos.any { it.startsWith("cerrar /org/freedesktop/portal/desktop/request/1_7/fenix") })
    }

    @Test fun cancelarCierraLaSolicitud() = runBlocking {
        val bus = BusFalso(responde = false)
        val trabajo = launch(kotlinx.coroutines.Dispatchers.Default) { CapturaPortal(bus).capturar() }
        withTimeout(5_000) { while (bus.pasos.none { it.startsWith("pedir") }) delay(10) }
        trabajo.cancelAndJoin()
        assertTrue(bus.pasos.toString(), bus.pasos.any { it.startsWith("cerrar ") })
    }

    @Test fun conRespuestaNoCierra() = runBlocking {
        val bus = BusFalso(1)
        CapturaPortal(bus).capturar()
        assertTrue(bus.pasos.none { it.startsWith("cerrar ") })
    }

    @Test fun seSuscribeAntesDePedir() = runBlocking {
        val bus = BusFalso(1)
        CapturaPortal(bus).capturar()
        assertTrue(bus.pasos[0].startsWith("escuchar /org/freedesktop/portal/desktop/request/1_7/fenix"))
        assertTrue(bus.pasos[1].startsWith("pedir fenix"))
    }

    @Test fun archivoQueNoExisteEsFallo() = runBlocking {
        val r = CapturaPortal(BusFalso(0, File("/no/existe/captura.png"))).capturar()
        assertTrue(r is ResultadoCaptura.Fallo)
    }

    @Test fun busQueNoAbreEsFallo() = runBlocking {
        val r = CapturaPortal(abrirBus = { error("sin D-Bus") }).capturar()
        assertTrue(r is ResultadoCaptura.Fallo)
    }
}

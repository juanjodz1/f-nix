package com.fenixasistente.pc.pantalla

import kotlinx.coroutines.runBlocking
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.connections.AbstractConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Habla D-Bus de verdad con un portal falso. Necesita un bus de sesión:
 * `dbus-run-session -- ./gradlew :pc:test --tests '*PortalDBus*'` (sin bus, se salta).
 */
class PortalDBusIntegracionTest {
    @Test fun pideLaFotoYLeeLaRespuesta() = runBlocking {
        assumeTrue("sin bus de sesión", System.getenv("DBUS_SESSION_BUS_ADDRESS") != null)
        val foto = File.createTempFile("Captura de pantalla ", ".png").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        val opciones = mutableListOf<Map<String, Variant<*>>>()
        DBusConnectionBuilder.forSessionBus().withShared(false).build().use { servidor ->
            servidor.requestBusName(BusPortalReal.DESTINO)
            servidor.exportObject(BusPortalReal.OBJETO, object : PortalScreenshot {
                override fun Screenshot(parentWindow: String, options: Map<String, Variant<*>>): DBusPath {
                    opciones += options
                    val quien = AbstractConnection.getCallInfo().source
                    val ruta = rutaSolicitud(quien, options["handle_token"]!!.value as String)
                    Thread {
                        Thread.sleep(200)
                        servidor.sendMessage(PortalRequest.Response(ruta, UInt32(0), mapOf("uri" to Variant(foto.toURI().toString()))))
                    }.start()
                    return DBusPath(ruta)
                }
                override fun getObjectPath() = BusPortalReal.OBJETO
            })
            val r = CapturaPortal(BusPortalReal::abrir, plazoMs = 10_000).capturar()
            assertEquals(ResultadoCaptura.Ok::class, r::class)
            assertArrayEquals(byteArrayOf(9, 8, 7), (r as ResultadoCaptura.Ok).png)
            assertFalse(foto.exists())
            assertEquals(false, opciones.single()["interactive"]!!.value)
        }
    }

    @Test fun sinRespuestaCierraElPedidoEnElPortal() = runBlocking {
        assumeTrue("sin bus de sesión", System.getenv("DBUS_SESSION_BUS_ADDRESS") != null)
        val cerrados = java.util.Collections.synchronizedList(mutableListOf<String>())
        DBusConnectionBuilder.forSessionBus().withShared(false).build().use { servidor ->
            servidor.requestBusName(BusPortalReal.DESTINO)
            servidor.exportObject(BusPortalReal.OBJETO, object : PortalScreenshot {
                override fun Screenshot(parentWindow: String, options: Map<String, Variant<*>>): DBusPath {
                    val ruta = rutaSolicitud(AbstractConnection.getCallInfo().source, options["handle_token"]!!.value as String)
                    servidor.exportObject(ruta, object : PortalRequest {
                        override fun Close() { cerrados += ruta }
                        override fun getObjectPath() = ruta
                    })
                    return DBusPath(ruta) // y nunca responde
                }
                override fun getObjectPath() = BusPortalReal.OBJETO
            })
            val r = CapturaPortal(BusPortalReal::abrir, plazoMs = 500).capturar()
            assertEquals(ResultadoCaptura.Fallo::class, r::class)
            assertEquals(1, cerrados.size)
        }
    }
}

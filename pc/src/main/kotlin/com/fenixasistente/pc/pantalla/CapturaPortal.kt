package com.fenixasistente.pc.pantalla

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.DBusSigHandler
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import kotlin.random.Random

/** Toma una foto de la pantalla. */
fun interface Captura {
    suspend fun capturar(): ResultadoCaptura
}

/** Lo mínimo del portal de escritorio que usa [CapturaPortal]; en pruebas se reemplaza por uno falso. */
interface BusPortal {
    /** Nombre de esta conexión en el bus (p. ej. ":1.42"); el portal lo usa en la ruta de la respuesta. */
    val nombreUnico: String
    /** Llama a [cb] (código, uri) cuando llegue la señal `Response` en [ruta]. Cerrar lo devuelto deja de escuchar. */
    fun alResponder(ruta: String, cb: (Int, String?) -> Unit): AutoCloseable
    fun pedirCaptura(token: String)
    /** Cancela un pedido que no recibió respuesta (`Request.Close`), para que GNOME no tome la foto más tarde. */
    fun cerrarSolicitud(ruta: String)
}

/**
 * Foto de la pantalla por `org.freedesktop.portal.Screenshot`, sin diálogo de recorte (`interactive=false`).
 * GNOME puede pedirle permiso a Juan; por eso el plazo es largo. La foto que GNOME deja en el disco se borra apenas
 * se lee: es privada y Juan no pidió guardarla.
 */
class CapturaPortal(private val abrirBus: () -> BusPortal, private val plazoMs: Long = 60_000) : Captura {
    constructor(bus: BusPortal, plazoMs: Long = 60_000) : this({ bus }, plazoMs)

    override suspend fun capturar(): ResultadoCaptura = withContext(Dispatchers.IO) {
        val bus = try {
            abrirBus()
        } catch (e: Exception) {
            return@withContext ResultadoCaptura.Fallo("no pude hablar con GNOME (${e.message ?: e.javaClass.simpleName})")
        }
        val token = "fenix" + Random.nextInt(1, Int.MAX_VALUE)
        val respuesta = CompletableDeferred<Pair<Int, String?>>()
        // Primero escuchar y después pedir: si no, la respuesta puede llegar antes de que estemos oyendo.
        val ruta = rutaSolicitud(bus.nombreUnico, token)
        bus.alResponder(ruta) { codigo, uri -> respuesta.complete(codigo to uri) }.use {
            try {
                bus.pedirCaptura(token)
            } catch (e: Exception) {
                return@withContext ResultadoCaptura.Fallo("GNOME no aceptó el pedido (${e.message ?: e.javaClass.simpleName})")
            }
            val llegada = try {
                withTimeoutOrNull(plazoMs) { respuesta.await() }
            } finally {
                // Sin respuesta (plazo vencido o turno cancelado): cancelar el pedido en GNOME.
                if (!respuesta.isCompleted) runCatching { bus.cerrarSolicitud(ruta) }
            }
            val (codigo, uri) = llegada ?: return@withContext ResultadoCaptura.Fallo("GNOME no respondió a tiempo")
            val (final, archivo) = interpretarRespuesta(codigo, uri)
            final ?: leerYBorrar(archivo!!)
        }
    }

    private fun leerYBorrar(archivo: java.io.File): ResultadoCaptura = try {
        ResultadoCaptura.Ok(archivo.readBytes())
    } catch (e: Exception) {
        ResultadoCaptura.Fallo("no pude leer la foto (${e.message})")
    } finally {
        archivo.delete()
    }
}

@DBusInterfaceName("org.freedesktop.portal.Request")
interface PortalRequest : DBusInterface {
    @Suppress("FunctionName")
    fun Close()

    class Response(ruta: String, val response: UInt32, val results: Map<String, Variant<*>>) :
        DBusSignal(ruta, response, results)
}

@DBusInterfaceName("org.freedesktop.portal.Screenshot")
interface PortalScreenshot : DBusInterface {
    @Suppress("FunctionName")
    fun Screenshot(parentWindow: String, options: Map<String, Variant<*>>): DBusPath
}

/** El portal de verdad, por el bus de sesión. Se conecta una vez y queda abierto mientras Fénix corra. */
class BusPortalReal private constructor(private val conexion: DBusConnection) : BusPortal {
    override val nombreUnico: String get() = conexion.uniqueName

    override fun alResponder(ruta: String, cb: (Int, String?) -> Unit): AutoCloseable {
        val manejador = DBusSigHandler<PortalRequest.Response> { s ->
            if (s.path == ruta) cb(s.response.toInt(), s.results["uri"]?.value as? String)
        }
        conexion.addSigHandler(PortalRequest.Response::class.java, manejador)
        return AutoCloseable { runCatching { conexion.removeSigHandler(PortalRequest.Response::class.java, manejador) } }
    }

    override fun pedirCaptura(token: String) {
        val portal = conexion.getRemoteObject(DESTINO, OBJETO, PortalScreenshot::class.java)
        portal.Screenshot("", mapOf("handle_token" to Variant(token), "interactive" to Variant(false)))
    }

    override fun cerrarSolicitud(ruta: String) {
        conexion.getRemoteObject(DESTINO, ruta, PortalRequest::class.java).Close()
    }

    companion object {
        const val DESTINO = "org.freedesktop.portal.Desktop"
        const val OBJETO = "/org/freedesktop/portal/desktop"
        @Volatile private var unico: BusPortalReal? = null

        /** La conexión compartida; si no se pudo abrir, vuelve a intentarlo la próxima vez. */
        @Synchronized fun abrir(): BusPortal =
            unico ?: BusPortalReal(DBusConnectionBuilder.forSessionBus().withShared(false).build()).also { unico = it }
    }
}

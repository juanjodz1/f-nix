package com.fenixasistente.pc.escritorio

import com.fenixasistente.pc.pantalla.BusPortalReal
import com.fenixasistente.pc.pantalla.PortalRequest
import com.fenixasistente.pc.pantalla.rutaSolicitud
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.DBusSigHandler
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import kotlin.random.Random

/** Cómo terminó el intento de tomar el ratón y el teclado. */
sealed interface AperturaControl {
    data object Lista : AperturaControl
    /** Juan dijo que no o cerró el aviso de GNOME. */
    data object Negada : AperturaControl
    data class Fallo(val mensaje: String) : AperturaControl
}

/** Ratón y teclado de verdad. Coordenadas en píxeles lógicos de la pantalla. */
interface Control {
    suspend fun abrir(): AperturaControl
    suspend fun mover(x: Double, y: Double)
    /** BTN_LEFT 0x110, BTN_RIGHT 0x111, BTN_MIDDLE 0x112. */
    suspend fun boton(codigo: Int, apretado: Boolean)
    /** [eje] 0 vertical, 1 horizontal; [pasos] > 0 = abajo/derecha. */
    suspend fun rueda(eje: Int, pasos: Int)
    suspend fun tecla(keysym: Int, apretada: Boolean)
    /** true desde que GNOME cerró la sesión por su cuenta (su indicador de pantalla compartida). */
    val cortadoPorGnome: Boolean
    /** Idempotente. */
    fun cerrar()
}

/**
 * Lo mínimo de D-Bus que usa [PortalEscritorio]; en pruebas, uno falso. Las opciones van como valores de Kotlin
 * (Int, String, Boolean) y los resultados vuelven igual: «session_handle» (String), «streams» (List<Int> de node ids),
 * «restore_token» (String).
 */
interface BusEscritorio {
    val nombreUnico: String
    fun alResponder(ruta: String, cb: (Int, Map<String, Any?>) -> Unit): AutoCloseable
    fun alCerrarSesion(sesion: String, cb: () -> Unit): AutoCloseable
    fun crearSesion(opciones: Map<String, Any>)
    fun elegirDispositivos(sesion: String, opciones: Map<String, Any>)
    fun elegirFuentes(sesion: String, opciones: Map<String, Any>)
    fun empezar(sesion: String, opciones: Map<String, Any>)
    fun moverAbsoluto(sesion: String, stream: Int, x: Double, y: Double)
    fun boton(sesion: String, codigo: Int, estado: Int)
    fun rueda(sesion: String, eje: Int, pasos: Int)
    fun keysym(sesion: String, keysym: Int, estado: Int)
    fun cerrarSesion(sesion: String)
}

/**
 * Ratón y teclado por `org.freedesktop.portal.RemoteDesktop`, con permiso de GNOME. La sesión lleva también una
 * fuente de ScreenCast (el monitor) solo porque el movimiento absoluto pide su `stream`; el video no se lee.
 * GNOME puede recordar el permiso: el `restore_token` se guarda en [archivoPermiso] (solo legible por Juan).
 */
class PortalEscritorio(
    private val abrirBus: () -> BusEscritorio,
    private val archivoPermiso: File,
    private val plazoMs: Long = 60_000,
) : Control {
    @Volatile private var bus: BusEscritorio? = null
    @Volatile private var sesion: String? = null
    @Volatile private var stream: Int = 0
    @Volatile private var cerrada = false
    @Volatile private var oyenteCierre: AutoCloseable? = null
    @Volatile override var cortadoPorGnome = false
        private set

    override suspend fun abrir(): AperturaControl = withContext(Dispatchers.IO) {
        val b = try {
            abrirBus()
        } catch (e: Exception) {
            return@withContext AperturaControl.Fallo("no pude hablar con GNOME (${e.message ?: e.javaClass.simpleName})")
        }
        bus = b
        val (c1, r1) = pedir(b) { t -> b.crearSesion(mapOf("handle_token" to t, "session_handle_token" to "fenix" + Random.nextInt(1, Int.MAX_VALUE))) }
            ?: return@withContext fallo("GNOME no respondió a tiempo")
        if (c1 != 0) return@withContext negada()
        val s = r1["session_handle"] as? String ?: return@withContext fallo("GNOME no me dio la sesión")
        sesion = s
        oyenteCierre = b.alCerrarSesion(s) { cortadoPorGnome = true }
        val token = runCatching { archivoPermiso.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        val disp = buildMap<String, Any> { put("types", 3); put("persist_mode", 2); token?.let { put("restore_token", it) } }
        val (c2, _) = pedir(b) { t -> b.elegirDispositivos(s, disp + ("handle_token" to t)) } ?: return@withContext fallo("GNOME no respondió a tiempo")
        if (c2 != 0) return@withContext negada()
        val (c3, _) = pedir(b) { t -> b.elegirFuentes(s, mapOf("handle_token" to t, "types" to 1, "multiple" to false)) }
            ?: return@withContext fallo("GNOME no respondió a tiempo")
        if (c3 != 0) return@withContext negada()
        val (c4, r4) = pedir(b) { t -> b.empezar(s, mapOf("handle_token" to t)) } ?: return@withContext fallo("GNOME no respondió a tiempo")
        if (c4 != 0) return@withContext negada()
        stream = (r4["streams"] as? List<*>)?.firstOrNull() as? Int ?: return@withContext fallo("GNOME no me dio la pantalla")
        (r4["restore_token"] as? String)?.let { guardarToken(it) }
        AperturaControl.Lista
    }

    private fun negada(): AperturaControl { cerrar(); return AperturaControl.Negada }
    private fun fallo(m: String): AperturaControl { cerrar(); return AperturaControl.Fallo(m) }

    /** Escucha la respuesta antes de pedir (si no, puede llegar antes) y la espera hasta [plazoMs]. */
    private suspend fun pedir(b: BusEscritorio, llamar: (String) -> Unit): Pair<Int, Map<String, Any?>>? {
        val token = "fenix" + Random.nextInt(1, Int.MAX_VALUE)
        val llegada = CompletableDeferred<Pair<Int, Map<String, Any?>>>()
        b.alResponder(rutaSolicitud(b.nombreUnico, token)) { c, r -> llegada.complete(c to r) }.use {
            try {
                llamar(token)
            } catch (e: Exception) {
                return 2 to emptyMap()
            }
            return withTimeoutOrNull(plazoMs) { llegada.await() }
        }
    }

    /** El token se escribe aparte y se mueve, para que nunca quede un archivo a medias ni legible por otros. */
    private fun guardarToken(t: String) = runCatching {
        archivoPermiso.parentFile?.mkdirs()
        val tmp = File(archivoPermiso.path + ".tmp")
        Files.deleteIfExists(tmp.toPath())
        Files.createFile(tmp.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        tmp.writeText(t)
        Files.move(tmp.toPath(), archivoPermiso.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private inline fun conSesion(f: (BusEscritorio, String) -> Unit) {
        val b = bus ?: return
        val s = sesion ?: return
        if (cerrada || stream == 0) return
        f(b, s)
    }

    override suspend fun mover(x: Double, y: Double) = withContext(Dispatchers.IO) { conSesion { b, s -> b.moverAbsoluto(s, stream, x, y) } }
    override suspend fun boton(codigo: Int, apretado: Boolean) =
        withContext(Dispatchers.IO) { conSesion { b, s -> b.boton(s, codigo, if (apretado) 1 else 0) } }
    override suspend fun rueda(eje: Int, pasos: Int) = withContext(Dispatchers.IO) { conSesion { b, s -> b.rueda(s, eje, pasos) } }
    override suspend fun tecla(keysym: Int, apretada: Boolean) =
        withContext(Dispatchers.IO) { conSesion { b, s -> b.keysym(s, keysym, if (apretada) 1 else 0) } }

    @Synchronized override fun cerrar() {
        if (cerrada) return
        cerrada = true
        runCatching { oyenteCierre?.close() }
        val b = bus ?: return
        val s = sesion ?: return
        runCatching { b.cerrarSesion(s) }
    }
}

@DBusInterfaceName("org.freedesktop.portal.RemoteDesktop")
interface PortalRemoteDesktop : DBusInterface {
    @Suppress("FunctionName") fun CreateSession(options: Map<String, Variant<*>>): DBusPath
    @Suppress("FunctionName") fun SelectDevices(session: DBusPath, options: Map<String, Variant<*>>): DBusPath
    @Suppress("FunctionName") fun Start(session: DBusPath, parentWindow: String, options: Map<String, Variant<*>>): DBusPath
    @Suppress("FunctionName") fun NotifyPointerMotionAbsolute(session: DBusPath, options: Map<String, Variant<*>>, stream: UInt32, x: Double, y: Double)
    @Suppress("FunctionName") fun NotifyPointerButton(session: DBusPath, options: Map<String, Variant<*>>, button: Int, state: UInt32)
    @Suppress("FunctionName") fun NotifyPointerAxisDiscrete(session: DBusPath, options: Map<String, Variant<*>>, axis: UInt32, steps: Int)
    @Suppress("FunctionName") fun NotifyKeyboardKeysym(session: DBusPath, options: Map<String, Variant<*>>, keysym: Int, state: UInt32)
}

@DBusInterfaceName("org.freedesktop.portal.ScreenCast")
interface PortalScreenCast : DBusInterface {
    @Suppress("FunctionName") fun SelectSources(session: DBusPath, options: Map<String, Variant<*>>): DBusPath
}

@DBusInterfaceName("org.freedesktop.portal.Session")
interface PortalSesion : DBusInterface {
    @Suppress("FunctionName") fun Close()
    class Closed(ruta: String, val details: Map<String, Variant<*>>) : DBusSignal(ruta, details)
}

/** El portal de verdad, con su propia conexión al bus de sesión (la sesión de GNOME vive lo que viva la conexión). */
class BusEscritorioReal(private val conexion: DBusConnection = DBusConnectionBuilder.forSessionBus().withShared(false).build()) : BusEscritorio {
    override val nombreUnico: String get() = conexion.uniqueName
    private val rd get() = conexion.getRemoteObject(BusPortalReal.DESTINO, BusPortalReal.OBJETO, PortalRemoteDesktop::class.java)
    private val sc get() = conexion.getRemoteObject(BusPortalReal.DESTINO, BusPortalReal.OBJETO, PortalScreenCast::class.java)
    private val vacio = emptyMap<String, Variant<*>>()

    override fun alResponder(ruta: String, cb: (Int, Map<String, Any?>) -> Unit): AutoCloseable {
        val m = DBusSigHandler<PortalRequest.Response> { s ->
            if (s.path == ruta) cb(s.response.toInt(), s.results.mapValues { (_, v) -> aKotlin(v.value) })
        }
        conexion.addSigHandler(PortalRequest.Response::class.java, m)
        return AutoCloseable { runCatching { conexion.removeSigHandler(PortalRequest.Response::class.java, m) } }
    }

    override fun alCerrarSesion(sesion: String, cb: () -> Unit): AutoCloseable {
        val m = DBusSigHandler<PortalSesion.Closed> { s -> if (s.path == sesion) cb() }
        conexion.addSigHandler(PortalSesion.Closed::class.java, m)
        return AutoCloseable { runCatching { conexion.removeSigHandler(PortalSesion.Closed::class.java, m) } }
    }

    override fun crearSesion(opciones: Map<String, Any>) { rd.CreateSession(variantes(opciones)) }
    override fun elegirDispositivos(sesion: String, opciones: Map<String, Any>) { rd.SelectDevices(DBusPath(sesion), variantes(opciones)) }
    override fun elegirFuentes(sesion: String, opciones: Map<String, Any>) { sc.SelectSources(DBusPath(sesion), variantes(opciones)) }
    override fun empezar(sesion: String, opciones: Map<String, Any>) { rd.Start(DBusPath(sesion), "", variantes(opciones)) }
    override fun moverAbsoluto(sesion: String, stream: Int, x: Double, y: Double) =
        rd.NotifyPointerMotionAbsolute(DBusPath(sesion), vacio, UInt32(stream.toLong()), x, y)
    override fun boton(sesion: String, codigo: Int, estado: Int) = rd.NotifyPointerButton(DBusPath(sesion), vacio, codigo, UInt32(estado.toLong()))
    override fun rueda(sesion: String, eje: Int, pasos: Int) = rd.NotifyPointerAxisDiscrete(DBusPath(sesion), vacio, UInt32(eje.toLong()), pasos)
    override fun keysym(sesion: String, keysym: Int, estado: Int) = rd.NotifyKeyboardKeysym(DBusPath(sesion), vacio, keysym, UInt32(estado.toLong()))
    override fun cerrarSesion(sesion: String) {
        runCatching { conexion.getRemoteObject(BusPortalReal.DESTINO, sesion, PortalSesion::class.java).Close() }
        runCatching { conexion.close() }
    }

    companion object {
        /** Los números de las opciones del portal son uint32 (types, persist_mode); lo demás va tal cual. */
        fun variantes(o: Map<String, Any>): Map<String, Variant<*>> = o.mapValues { (_, v) ->
            when (v) {
                is Int -> Variant(UInt32(v.toLong()))
                else -> Variant(v)
            }
        }

        /** Resultados del portal a valores simples: rutas como String, `streams` como lista de node ids. */
        fun aKotlin(v: Any?): Any? = when (v) {
            is DBusPath -> v.path
            is UInt32 -> v.toInt()
            is List<*> -> v.mapNotNull { e ->
                when (e) {
                    is Struct -> (e.parameters.firstOrNull() as? Number)?.toInt()
                    is Array<*> -> (e.firstOrNull() as? Number)?.toInt()
                    else -> aKotlin(e)
                }
            }
            is Variant<*> -> aKotlin(v.value)
            else -> v
        }
    }
}

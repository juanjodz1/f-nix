package com.fenixasistente.pc.escritorio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.UInt32

/**
 * Un elemento de la pantalla leído como texto: [n] es su número en la última lectura (desde 1), [nivel] la sangría
 * (cuántos elementos mostrados lo contienen). [estados] ya vienen limpios (sin showing/visible/enabled).
 */
data class Elemento(val n: Int, val rol: String, val nombre: String, val estados: Set<String>, val nivel: Int)

/** Lo que Claude puede hacer con la pantalla como texto. Los números son los de la última [leer]. */
interface ArbolAccesible {
    /** Lanza una excepción si no hay accesibilidad (sin bus, o no responde). */
    suspend fun leer(): List<Elemento>
    /** false si el número no está en la última lectura o el elemento ya no existe / no se dejó pulsar. */
    suspend fun pulsar(n: Int): Boolean
    suspend fun enfocar(n: Int): Boolean
    /** true si la última lectura se cortó (tiempo o cantidad) antes de recorrer todo. */
    val ultimaCortada: Boolean get() = false
}

/**
 * Un nodo del árbol de accesibilidad. Las llamadas bloquean (D-Bus): se usan solo dentro de `Dispatchers.IO`.
 * [estados] usa los nombres de AT-SPI en minúscula («showing», «focused», …).
 */
interface NodoAccesible {
    val rol: String
    val nombre: String
    val estados: Set<String>
    fun hijos(): List<NodoAccesible>
    fun pulsar(): Boolean
    fun enfocar(): Boolean
}

/** Bits de `GetState` de AT-SPI (enum AtspiStateType) que sirven para leer la pantalla. */
private val BITS_ESTADO = mapOf(
    1 to "active", 4 to "checked", 6 to "defunct", 7 to "editable", 8 to "enabled", 10 to "expanded",
    12 to "focused", 15 to "iconified", 20 to "pressed", 23 to "selected", 25 to "showing", 30 to "visible",
)

/** `au` de `GetState` (dos palabras de 32 bits: bits 0–31 y 32–63) a nombres de estado. */
fun decodificarEstados(palabras: List<Long>): Set<String> {
    val bajo = palabras.getOrNull(0) ?: 0L
    return BITS_ESTADO.filterKeys { b -> (bajo shr b) and 1L == 1L }.values.toSet()
}

/** Roles que se pueden usar aunque no tengan nombre, y que salen «disabled» si no están activos. */
private val INTERACTIVOS = setOf(
    "push button", "button", "toggle button", "check box", "radio button", "combo box", "menu item", "check menu item",
    "radio menu item", "text", "entry", "password text", "link", "page tab", "slider", "spin button", "list item",
    "table cell", "tree item", "menu", "switch", "toggle", "terminal",
)

/** Estados que no aportan al leer (todo lo que se muestra los tiene). */
private val ESTADOS_OBVIOS = setOf("showing", "visible", "enabled", "defunct", "iconified")

/** El resultado de recorrer el árbol: [nodos] va en paralelo con [elementos] (nodos[i] es el elemento n = i + 1). */
class Lectura(val elementos: List<Elemento>, val nodos: List<NodoAccesible>, val cortada: Boolean)

/**
 * Recorre el árbol desde el escritorio ([raiz], cuyos hijos son las aplicaciones): primero la aplicación con la
 * ventana activa y, dentro de cada una, la ventana activa primero. Omite ventanas minimizadas o no mostradas y todo
 * lo que no está «showing». Los contenedores sin nombre no salen (sus hijos sí, sin sangría extra). Para en
 * [maxNivel] de profundidad, a los [maxElementos] o al pasar [plazoMs]; entonces la lectura queda `cortada`.
 */
fun armarLista(
    raiz: NodoAccesible,
    maxNivel: Int = 25,
    maxElementos: Int = 2_000,
    plazoMs: Long = 2_000,
    reloj: () -> Long = System::currentTimeMillis,
): Lectura {
    val inicio = reloj()
    val elementos = mutableListOf<Elemento>()
    val nodos = mutableListOf<NodoAccesible>()
    var cortada = false

    fun agotado(): Boolean {
        if (!cortada && (elementos.size >= maxElementos || reloj() - inicio > plazoMs)) cortada = true
        return cortada
    }

    fun agregar(nodo: NodoAccesible, estados: Set<String>, nivel: Int) {
        val limpios = (estados - ESTADOS_OBVIOS).toMutableSet()
        if (nodo.rol in INTERACTIVOS && "enabled" !in estados) limpios += "disabled"
        elementos += Elemento(elementos.size + 1, nodo.rol, nodo.nombre, limpios, nivel)
        nodos += nodo
    }

    fun visitar(nodo: NodoAccesible, profundidad: Int, nivel: Int) {
        if (agotado()) return
        val estados = runCatching { nodo.estados }.getOrDefault(emptySet())
        if ("showing" !in estados) return
        val util = nodo.nombre.isNotBlank() || nodo.rol in INTERACTIVOS || "focused" in estados || "editable" in estados
        if (util) agregar(nodo, estados, nivel)
        if (profundidad >= maxNivel) return
        for (h in runCatching { nodo.hijos() }.getOrDefault(emptyList())) {
            visitar(h, profundidad + 1, if (util) nivel + 1 else nivel)
            if (cortada) return
        }
    }

    fun mostrada(v: NodoAccesible): Boolean = runCatching { v.estados }.getOrDefault(emptySet()).let { "showing" in it && "iconified" !in it }
    fun activa(v: NodoAccesible): Boolean = runCatching { "active" in v.estados }.getOrDefault(false)

    val apps = mutableListOf<Pair<NodoAccesible, List<NodoAccesible>>>()
    for (app in runCatching { raiz.hijos() }.getOrDefault(emptyList())) {
        if (agotado()) break
        val ventanas = runCatching { app.hijos() }.getOrDefault(emptyList()).filter(::mostrada)
        if (ventanas.isNotEmpty()) apps += app to ventanas.sortedByDescending(::activa)
    }
    for ((app, ventanas) in apps.sortedByDescending { (_, v) -> v.any(::activa) }) {
        if (agotado()) break
        agregar(app, emptySet(), 0)
        for (v in ventanas) {
            visitar(v, 2, 1)
            if (cortada) break
        }
    }
    return Lectura(elementos, nodos, cortada)
}

private fun limpiarNombre(s: String): String {
    val una = s.replace(Regex("\\s+"), " ").trim()
    return if (una.length > 200) una.take(200) + "…" else una
}

/**
 * La lista como texto para Claude: una línea por elemento `[n] rol «nombre» (estados)` con dos espacios de sangría
 * por nivel. Si no cabe en [maxElementos] o [maxLetras], termina con «… (recortado: N elementos más)».
 */
fun textoDeArbol(e: List<Elemento>, maxElementos: Int = 400, maxLetras: Int = 12_000): String {
    val sb = StringBuilder()
    var mostrados = 0
    for (el in e) {
        if (mostrados >= maxElementos) break
        val linea = buildString {
            append("  ".repeat(el.nivel)).append('[').append(el.n).append("] ").append(el.rol)
            limpiarNombre(el.nombre).takeIf { it.isNotEmpty() }?.let { append(" «").append(it).append('»') }
            if (el.estados.isNotEmpty()) append(" (").append(el.estados.joinToString(", ")).append(')')
        }
        if (sb.length + linea.length + 1 > maxLetras) break
        if (sb.isNotEmpty()) sb.append('\n')
        sb.append(linea)
        mostrados++
    }
    val resto = e.size - mostrados
    if (resto > 0) sb.append("\n… (recortado: ").append(resto).append(" elementos más)")
    return sb.toString()
}

/**
 * La pantalla de GNOME por AT-SPI. [abrirRaiz] da el nodo del escritorio (por defecto, el del bus de accesibilidad);
 * todo corre en `Dispatchers.IO`. Guarda los nodos (bus + ruta) de la última lectura para [pulsar] y [enfocar].
 */
class ArbolAtspi(
    private val abrirRaiz: () -> NodoAccesible = { NodoAtspi.raiz(ConexionAtspi.abrir()) },
    private val maxNivel: Int = 25,
    private val plazoMs: Long = 2_000,
) : ArbolAccesible {
    @Volatile private var ultima: Lectura? = null
    override val ultimaCortada: Boolean get() = ultima?.cortada ?: false

    override suspend fun leer(): List<Elemento> = withContext(Dispatchers.IO) {
        val l = armarLista(abrirRaiz(), maxNivel = maxNivel, plazoMs = plazoMs)
        ultima = l
        l.elementos
    }

    private suspend fun con(n: Int, f: (NodoAccesible) -> Boolean): Boolean {
        val nodo = ultima?.nodos?.getOrNull(n - 1) ?: return false
        return withContext(Dispatchers.IO) { runCatching { f(nodo) }.getOrDefault(false) }
    }

    override suspend fun pulsar(n: Int): Boolean = con(n) { it.pulsar() }
    override suspend fun enfocar(n: Int): Boolean = con(n) { it.enfocar() }
}

// ---- D-Bus: interfaces de AT-SPI ----

@DBusInterfaceName("org.a11y.Bus")
interface BusA11y : DBusInterface {
    @Suppress("FunctionName") fun GetAddress(): String
}

/** Referencia a un objeto accesible: `(so)` = nombre en el bus y ruta. */
class RefAtspi(@field:Position(0) val bus: String, @field:Position(1) val ruta: DBusPath) : Struct()

@DBusInterfaceName("org.a11y.atspi.Accessible")
interface AccesibleAtspi : DBusInterface {
    @Suppress("FunctionName") fun GetChildren(): List<RefAtspi>
    @Suppress("FunctionName") fun GetRoleName(): String
    @Suppress("FunctionName") fun GetState(): List<UInt32>
}

@DBusInterfaceName("org.a11y.atspi.Action")
interface AccionAtspi : DBusInterface {
    @Suppress("FunctionName") fun DoAction(indice: Int): Boolean
}

@DBusInterfaceName("org.a11y.atspi.Component")
interface ComponenteAtspi : DBusInterface {
    @Suppress("FunctionName") fun GrabFocus(): Boolean
}

@DBusInterfaceName("org.a11y.atspi.Text")
interface TextoAtspi : DBusInterface {
    @Suppress("FunctionName") fun GetText(inicio: Int, fin: Int): String
}

/** La conexión al bus de accesibilidad (aparte del bus de sesión), abierta una vez y reabierta si se cae. */
object ConexionAtspi {
    @Volatile private var conexion: DBusConnection? = null

    /**
     * La dirección sale de `AT_SPI_BUS_ADDRESS` o de `org.a11y.Bus.GetAddress` en el bus de sesión ([abrirSesion]).
     * Lanza si no hay bus de accesibilidad.
     */
    @Synchronized fun abrir(
        abrirSesion: () -> DBusConnection = { DBusConnectionBuilder.forSessionBus().withShared(false).build() },
    ): DBusConnection {
        conexion?.takeIf { it.isConnected }?.let { return it }
        val direccion = System.getenv("AT_SPI_BUS_ADDRESS")?.takeIf { it.isNotBlank() }
            ?: abrirSesion().use { s -> s.getRemoteObject("org.a11y.Bus", "/org/a11y/bus", BusA11y::class.java).GetAddress() }
        return DBusConnectionBuilder.forAddress(direccion).withShared(false).build().also { conexion = it }
    }
}

/** Un objeto accesible de verdad. Rol, nombre y estados se piden una vez, cuando hacen falta. */
class NodoAtspi(private val conexion: DBusConnection, private val bus: String, private val ruta: String) : NodoAccesible {
    private val accesible by lazy { conexion.getRemoteObject(bus, ruta, AccesibleAtspi::class.java) }

    override val rol: String by lazy { runCatching { accesible.GetRoleName() }.getOrDefault("") }

    override val nombre: String by lazy {
        val n = runCatching {
            conexion.getRemoteObject(bus, ruta, Properties::class.java).Get<String>("org.a11y.atspi.Accessible", "Name")
        }.getOrNull().orEmpty()
        // Campos y párrafos sin nombre: su texto (el comienzo) es lo que hay que leer.
        if (n.isBlank() && rol in CON_TEXTO)
            runCatching { conexion.getRemoteObject(bus, ruta, TextoAtspi::class.java).GetText(0, 300) }.getOrNull().orEmpty()
        else n
    }

    override val estados: Set<String> by lazy {
        runCatching { decodificarEstados(accesible.GetState().map { it.toLong() }) }.getOrDefault(emptySet())
    }

    override fun hijos(): List<NodoAccesible> = accesible.GetChildren()
        .filter { it.ruta.path != "/org/a11y/atspi/null" }
        .map { NodoAtspi(conexion, it.bus, it.ruta.path) }

    override fun pulsar(): Boolean = conexion.getRemoteObject(bus, ruta, AccionAtspi::class.java).DoAction(0)
    override fun enfocar(): Boolean = conexion.getRemoteObject(bus, ruta, ComponenteAtspi::class.java).GrabFocus()

    companion object {
        private val CON_TEXTO = setOf("text", "entry", "paragraph", "heading", "label", "static", "caption")
        const val REGISTRO = "org.a11y.atspi.Registry"
        const val RAIZ = "/org/a11y/atspi/accessible/root"
        fun raiz(conexion: DBusConnection): NodoAccesible = NodoAtspi(conexion, REGISTRO, RAIZ)
    }
}

package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.atajoAbrirApp
import com.fenixasistente.app.herramientas.mejorCoincidencia
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.sistema.Comandos
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** Una app instalada: [id] = nombre del archivo .desktop sin extensión; [archivo] = ruta del .desktop. */
data class AppEscritorio(val id: String, val nombre: String, val archivo: String)

/** Carpetas donde Linux guarda los lanzadores (.desktop), de más a menos prioritaria. */
fun carpetasDeApps(env: Map<String, String> = System.getenv()): List<File> {
    val home = env["HOME"] ?: System.getProperty("user.home")
    val datosUsuario = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share"
    val datos = (env["XDG_DATA_DIRS"]?.takeIf { it.isNotBlank() } ?: "/usr/local/share:/usr/share").split(':')
    return (listOf(datosUsuario, "$home/.local/share/flatpak/exports/share") + datos + "/var/lib/flatpak/exports/share")
        .filter { it.isNotBlank() }.map { File(it.trimEnd('/'), "applications") }.distinct()
}

/** Lee los lanzadores visibles. Si un mismo id está en varias carpetas, gana la primera (como hace GNOME). */
fun leerApps(carpetas: List<File>, idioma: String = "es"): List<AppEscritorio> {
    val vistos = mutableSetOf<String>()
    val apps = mutableListOf<AppEscritorio>()
    for (c in carpetas) {
        val archivos = c.walkTopDown().filter { it.isFile && it.name.endsWith(".desktop") }.sortedBy { it.path }
        for (f in archivos) {
            // En subcarpetas el id lleva guiones: applications/kde/foo.desktop → kde-foo
            val id = f.relativeTo(c).path.removeSuffix(".desktop").replace('/', '-')
            if (!vistos.add(id)) continue
            leerEntrada(f, idioma)?.let { apps += AppEscritorio(id, it, f.path) }
        }
    }
    return apps
}

/** El nombre a mostrar, o null si no es una aplicación visible. */
private fun leerEntrada(f: File, idioma: String): String? {
    val claves = mutableMapOf<String, String>()
    var enEntrada = false
    runCatching { f.readLines() }.getOrDefault(emptyList()).forEach { linea ->
        val l = linea.trim()
        when {
            l.startsWith("[") -> enEntrada = l == "[Desktop Entry]"
            enEntrada && '=' in l && !l.startsWith("#") -> l.split('=', limit = 2).let { (k, v) -> claves.putIfAbsent(k.trim(), v.trim()) }
        }
    }
    if (claves["Type"] != "Application") return null
    if (claves["NoDisplay"] == "true" || claves["Hidden"] == "true") return null
    return (claves["Name[$idioma]"] ?: claves["Name"])?.takeIf { it.isNotEmpty() }
}

private val ATAJO_ABRIR = porIdioma(::atajoAbrirApp)

/** Abre apps del PC con `gio launch` (viene con GLib, siempre está en GNOME). Mismo nombre que la del celular. */
class HerramientaAbrirApp(
    private val apps: () -> List<AppEscritorio>,
    private val comandos: Comandos,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "abrir_app"
    override val descripcion = "Abre una aplicación instalada en el computador."
    override val parametros = mapOf("nombre" to "nombre de la app, p. ej. Firefox o Spotify")
    override val ejemplos = listOf("Abre Firefox" to """{"nombre": "Firefox"}""")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) = coincidir(texto, idiomas, ATAJO_ABRIR)
        ?.let { (nombre, i) -> Atajo(JsonObject(mapOf("nombre" to JsonPrimitive(nombre))), i) }

    private var cache: List<AppEscritorio>? = null

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pedido = args.texto("nombre") ?: return ResultadoHerramienta.Error(idioma.t("¿Qué aplicación abro?", "Quale app apro?", "Quelle application j'ouvre ?", "Which app should I open?"))
        val app = buscar(pedido, cache ?: apps().also { cache = it })
            ?: buscar(pedido, apps().also { cache = it })   // quizá instalaste algo nuevo
            ?: return ResultadoHerramienta.Error(idioma.t("No encontré la aplicación $pedido.", "Non ho trovato l'app $pedido.", "Je n'ai pas trouvé l'application $pedido.", "I couldn't find the app $pedido."))
        val r = comandos.correr("gio", "launch", app.archivo)
        return when (r.codigo) {
            0 -> ResultadoHerramienta.Ok(idioma.t("Abriendo ${app.nombre}.", "Apro ${app.nombre}.", "J'ouvre ${app.nombre}.", "Opening ${app.nombre}."))
            127 -> ResultadoHerramienta.Error(idioma.t("No encontré el programa gio para abrir apps.", "Non ho trovato il programma gio per aprire le app.", "Je n'ai pas trouvé le programme gio pour ouvrir les applications.", "I couldn't find the gio program to open apps."))
            else -> ResultadoHerramienta.Error(idioma.t("No pude abrir ${app.nombre}.", "Non sono riuscito ad aprire ${app.nombre}.", "Je n'ai pas pu ouvrir ${app.nombre}.", "I couldn't open ${app.nombre}."))
        }
    }

    private fun buscar(pedido: String, lista: List<AppEscritorio>): AppEscritorio? =
        mejorCoincidencia(pedido, lista.map { it.nombre to it.id })?.let { id -> lista.first { it.id == id } }
}

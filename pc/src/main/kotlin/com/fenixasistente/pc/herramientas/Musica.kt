package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.pc.sistema.Comandos
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val PREFIJO = "org.mpris.MediaPlayer2."
private const val RUTA = "/org/mpris/MediaPlayer2"

/** De la salida de `ListNames`, los reproductores MPRIS (Spotify, Firefox, VLC…). */
fun reproductores(listNames: String): List<String> =
    Regex("'(${Regex.escape(PREFIJO)}[^']+)'").findAll(listNames).map { it.groupValues[1] }.toList()

/** Cadena GVariant entre comillas simples o dobles (gdbus usa dobles si el texto tiene un apóstrofo). */
private const val CADENA = """(?:'((?:[^'\\]|\\.)*)'|"((?:[^"\\]|\\.)*)")"""

private fun MatchResult.cadena(desde: Int = 1) =
    (groupValues[desde].ifEmpty { groupValues[desde + 1] }).replace("\\'", "'").replace("\\\"", "\"")

/** (título, artista) de los metadatos MPRIS tal como los imprime gdbus. */
fun parsearMetadatos(salida: String): Pair<String?, String?> {
    val titulo = Regex("""'xesam:title': <$CADENA>""").find(salida)?.cadena()?.takeIf { it.isNotBlank() }
    val artista = Regex("""'xesam:artist': <\[$CADENA""").find(salida)?.cadena()?.takeIf { it.isNotBlank() }
    return titulo to artista
}

/** El que está sonando; si ninguno, Spotify; si no, el primero. */
fun elegirReproductor(estados: Map<String, String>): String? =
    estados.entries.firstOrNull { it.value == "Playing" }?.key
        ?: estados.keys.firstOrNull { it.startsWith(PREFIJO + "spotify") }
        ?: estados.keys.firstOrNull()

private fun args(a: String) = JsonObject(mapOf("accion" to JsonPrimitive(a)))

private val QUE_SUENA = Regex("^(que (cancion|tema|musica) (es esta|es|suena|esta sonando|estoy escuchando)|que suena|que esta sonando|como se llama (esta cancion|este tema))$")
private val PAUSAR = Regex("^(pausa|pausar|pon pausa|deten|para)( la| el)? ?(musica|cancion|video|reproduccion|tema)?$")
private val REANUDAR = Regex("^(reanuda|continua|sigue con|dale play|play|pon play|quita la pausa|despausa)( la| el)? ?(musica|cancion|video|reproduccion|tema)?$")
private val SIGUIENTE = Regex("^((la )?siguiente( cancion| tema)?|pasa(la|le)?( a la siguiente| de cancion| la cancion)?|otra cancion|salta(la|te)?( esta cancion| esta)?|pon la siguiente)$")
private val ANTERIOR = Regex("^((la )?anterior|pon la anterior|(cancion|tema) anterior|devuelvete( una)?)$")

/** Órdenes cortas de música; lo demás lo decide el modelo. «para» solo vale con la palabra música/canción. */
fun atajoMusica(t: String): JsonObject? {
    val s = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(" por favor")
    if (QUE_SUENA.matches(s)) return args("que_suena")
    if ('?' in t) return null
    if (PAUSAR.matches(s) && s != "para") return args("pausar")
    if (REANUDAR.matches(s)) return args("reanudar")
    if (SIGUIENTE.matches(s)) return args("siguiente")
    if (ANTERIOR.matches(s)) return args("anterior")
    return null
}

/** Controla lo que suena (Spotify, YouTube en Firefox, VLC…) por MPRIS con `gdbus`. */
class HerramientaMusica(private val comandos: Comandos) : Herramienta {
    override val nombre = "musica"
    override val descripcion = "Controla la música o el video que suena en el computador: pausar, reanudar, " +
        "siguiente, anterior, o decir qué canción suena."
    override val parametros = mapOf("accion" to "pausar, reanudar, siguiente, anterior o que_suena")
    override val ejemplos = listOf(
        "Pausa la música" to """{"accion": "pausar"}""",
        "¿Qué canción es esta?" to """{"accion": "que_suena"}""",
    )
    override fun atajo(texto: String) = atajoMusica(texto)

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val accion = args.texto("accion")?.lowercase() ?: return ResultadoHerramienta.Error("¿Qué hago con la música?")
        val metodo = when (accion) {
            "pausar" -> "Pause"; "reanudar" -> "Play"; "siguiente" -> "Next"; "anterior" -> "Previous"; "que_suena" -> null
            else -> return ResultadoHerramienta.Error("No entendí qué hacer con la música.")
        }
        val nombres = gdbus("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus.ListNames")
            ?: return ResultadoHerramienta.Error("No pude hablar con los reproductores (falta gdbus).")
        val estados = reproductores(nombres).associateWith { estado(it) }
        val rep = elegirReproductor(estados) ?: return ResultadoHerramienta.Ok("No hay nada sonando.")
        if (metodo == null) return queSuena(rep, estados[rep])
        gdbus(rep, RUTA, "org.mpris.MediaPlayer2.Player.$metodo")
            ?: return ResultadoHerramienta.Error("El reproductor no me hizo caso.")
        return ResultadoHerramienta.Ok(
            when (accion) { "pausar" -> "Pausado."; "reanudar" -> "Reanudando."; "siguiente" -> "Siguiente."; else -> "Anterior." },
        )
    }

    private suspend fun queSuena(rep: String, estado: String?): ResultadoHerramienta {
        val (titulo, artista) = parsearMetadatos(propiedad(rep, "Metadata").orEmpty())
        if (titulo == null) return ResultadoHerramienta.Ok("No sé qué suena: el reproductor no lo dice.")
        val cancion = titulo + (artista?.let { ", de $it" } ?: "")
        return ResultadoHerramienta.Ok(if (estado == "Playing") "Suena $cancion." else "Está en pausa: $cancion.")
    }

    private suspend fun estado(rep: String) =
        propiedad(rep, "PlaybackStatus")?.let { Regex("'(\\w+)'").find(it)?.groupValues?.get(1) } ?: "Stopped"

    private suspend fun propiedad(rep: String, nombre: String) =
        gdbus(rep, RUTA, "org.freedesktop.DBus.Properties.Get", "org.mpris.MediaPlayer2.Player", nombre)

    /** Salida de gdbus, o null si falló o no existe. */
    private suspend fun gdbus(destino: String, ruta: String, metodo: String, vararg extra: String): String? {
        val r = comandos.correr("gdbus", "call", "--session", "--dest", destino, "--object-path", ruta, "--method", metodo, *extra)
        return r.texto.takeIf { r.codigo == 0 }
    }
}

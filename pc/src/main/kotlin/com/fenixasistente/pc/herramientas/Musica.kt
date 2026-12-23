package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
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

/** Las cinco órdenes de un idioma: qué suena, pausar, reanudar, siguiente, anterior. */
private class ReglasMusica(
    val queSuena: Regex, val pausar: Regex, val reanudar: Regex, val siguiente: Regex, val anterior: Regex, val porFavor: String,
)

private val REGLAS_MUSICA = mapOf(
    Idioma.ES to ReglasMusica(QUE_SUENA, PAUSAR, REANUDAR, SIGUIENTE, ANTERIOR, " por favor"),
    Idioma.EN to ReglasMusica(
        queSuena = Regex("^(what song is (this|that|playing)|what s (this|that) song|what (s|is) playing|what am i listening to|what s the name of this song)$"),
        pausar = Regex("^(pause( the)?( music| song| video| track| playback)?|stop the (music|song|video))$"),
        reanudar = Regex("^(resume( the)?( music| song| video| playback)?|play|unpause|press play|keep playing|continue( the)? (music|song|video))$"),
        siguiente = Regex("^((the )?next( song| track| one)?|skip( this| the)?( song| track| one)?|play the next (song|track|one))$"),
        anterior = Regex("^((the )?previous( song| track| one)?|go back( a song| one song)?|play the previous (song|track|one)|last song)$"),
        porFavor = " please",
    ),
    Idioma.FR to ReglasMusica(
        queSuena = Regex("^(c est quoi (cette chanson|ce morceau)|quelle est cette chanson|qu est ce qui (joue|passe)|quelle chanson (joue|passe|c est)|qu est ce que j ecoute)$"),
        pausar = Regex("^(pause|mets (en )?pause|mets la (musique|chanson|video) en pause|arrete la (musique|chanson|video))$"),
        reanudar = Regex("^(reprends( la (musique|chanson|lecture|video))?|relance la (musique|chanson)|enleve la pause|continue la (musique|chanson))$"),
        siguiente = Regex("^((la )?(chanson|piste) suivante|(le )?morceau suivant|suivante|suivant|passe a la suivante|passe (la|cette) chanson|saute (cette chanson|ca))$"),
        anterior = Regex("^((la )?(chanson|piste) precedente|(le )?morceau precedent|precedente|precedent|reviens a la precedente|remets la precedente)$"),
        porFavor = " s il te plait",
    ),
    Idioma.IT to ReglasMusica(
        queSuena = Regex("^(che canzone e( questa)?|cosa sta suonando|cosa suona|come si chiama questa canzone|che brano e( questo)?)$"),
        pausar = Regex("^(pausa|metti (in )?pausa( la musica| la canzone)?|ferma la (musica|canzone))$"),
        reanudar = Regex("^(riprendi( la musica| la canzone)?|riproduci|continua( la musica| la canzone)?|togli la pausa|play)$"),
        siguiente = Regex("^((la )?prossima( canzone)?|(la )?(canzone|traccia) successiva|successiva|passa alla prossima|salta( questa canzone| questa)?)$"),
        anterior = Regex("^((la )?(canzone|traccia) precedente|precedente|torna indietro|metti la precedente)$"),
        porFavor = " per favore",
    ),
)

private val ATAJO_MUSICA = porIdioma(::atajoMusica)

/** Órdenes cortas de música; lo demás lo decide el modelo. «para» solo vale con la palabra música/canción. */
fun atajoMusica(t: String, idioma: Idioma = Idioma.ES): JsonObject? {
    val r = REGLAS_MUSICA.getValue(idioma)
    val s = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(r.porFavor)
    if (r.queSuena.matches(s)) return args("que_suena")
    if ('?' in t) return null
    if (r.pausar.matches(s) && s != "para") return args("pausar")
    if (r.reanudar.matches(s)) return args("reanudar")
    if (r.siguiente.matches(s)) return args("siguiente")
    if (r.anterior.matches(s)) return args("anterior")
    return null
}

/** Controla lo que suena (Spotify, YouTube en Firefox, VLC…) por MPRIS con `gdbus`. */
class HerramientaMusica(private val comandos: Comandos, private val idioma: IdiomaActual = IdiomaActual()) : Herramienta {
    override val nombre = "musica"
    override val descripcion = "Controla la música o el video que suena en el computador: pausar, reanudar, " +
        "siguiente, anterior, o decir qué canción suena."
    override val parametros = mapOf("accion" to "pausar, reanudar, siguiente, anterior o que_suena")
    override val ejemplos = listOf(
        "Pausa la música" to """{"accion": "pausar"}""",
        "¿Qué canción es esta?" to """{"accion": "que_suena"}""",
    )
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_MUSICA)?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val accion = args.texto("accion")?.lowercase() ?: return ResultadoHerramienta.Error(idioma.t("¿Qué hago con la música?", "Cosa faccio con la musica?", "Qu'est-ce que je fais avec la musique ?", "What should I do with the music?"))
        val metodo = when (accion) {
            "pausar" -> "Pause"; "reanudar" -> "Play"; "siguiente" -> "Next"; "anterior" -> "Previous"; "que_suena" -> null
            else -> return ResultadoHerramienta.Error(idioma.t("No entendí qué hacer con la música.", "Non ho capito cosa fare con la musica.", "Je n'ai pas compris quoi faire avec la musique.", "I didn't understand what to do with the music."))
        }
        val nombres = gdbus("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus.ListNames")
            ?: return ResultadoHerramienta.Error(idioma.t("No pude hablar con los reproductores (falta gdbus).", "Non sono riuscito a parlare con i lettori (manca gdbus).", "Je n'ai pas pu parler aux lecteurs (gdbus manque).", "I couldn't talk to the players (gdbus is missing)."))
        val estados = reproductores(nombres).associateWith { estado(it) }
        val rep = elegirReproductor(estados) ?: return ResultadoHerramienta.Ok(idioma.t("No hay nada sonando.", "Non sta suonando niente.", "Rien ne joue en ce moment.", "Nothing is playing."))
        if (metodo == null) return queSuena(rep, estados[rep])
        gdbus(rep, RUTA, "org.mpris.MediaPlayer2.Player.$metodo")
            ?: return ResultadoHerramienta.Error(idioma.t("El reproductor no me hizo caso.", "Il lettore non mi ha dato retta.", "Le lecteur ne m'a pas écouté.", "The player didn't respond."))
        return ResultadoHerramienta.Ok(
            when (accion) {
                "pausar" -> idioma.t("Pausado.", "In pausa.", "En pause.", "Paused.")
                "reanudar" -> idioma.t("Reanudando.", "Riprendo.", "Je reprends.", "Resuming.")
                "siguiente" -> idioma.t("Siguiente.", "Successiva.", "Suivante.", "Next.")
                else -> idioma.t("Anterior.", "Precedente.", "Précédente.", "Previous.")
            },
        )
    }

    private suspend fun queSuena(rep: String, estado: String?): ResultadoHerramienta {
        val (titulo, artista) = parsearMetadatos(propiedad(rep, "Metadata").orEmpty())
        if (titulo == null) return ResultadoHerramienta.Ok(idioma.t("No sé qué suena: el reproductor no lo dice.",
            "Non so cosa suona: il lettore non lo dice.", "Je ne sais pas ce qui joue : le lecteur ne le dit pas.",
            "I don't know what's playing: the player doesn't say."))
        val cancion = titulo + (artista?.let { idioma.t(", de $it", ", di $it", ", de $it", ", by $it") } ?: "")
        // El título y el artista los pone quien publicó la canción: se dicen tal cual, pero marcan la conversación.
        return ResultadoHerramienta.Ok(
            if (estado == "Playing") idioma.t("Suena $cancion.", "Sta suonando $cancion.", "C'est $cancion.", "Now playing $cancion.")
            else idioma.t("Está en pausa: $cancion.", "È in pausa: $cancion.", "C'est en pause : $cancion.", "It's paused: $cancion."),
            ajeno = true,
        )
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

package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.mejorCoincidencia
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.sistema.Comandos
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalTime

private val ORDEN_LLEGADA = mapOf(
    Idioma.ES to Regex("^(?:ya )?(?:llegue(?: a (?:la )?casa)?|estoy en (?:la )?casa)(?: (?:y |e )?(?:vamos a jugar(?: a)?|juguemos(?: a)?|abre|abreme) (.+))?$"),
    Idioma.IT to Regex("^(?:sono a casa|sono arrivat[oa](?: a casa)?|eccomi a casa)(?: (?:e )?(?:giochiamo a|apri) (.+))?$"),
    Idioma.FR to Regex("^(?:je suis (?:rentre|rentree|a la maison))(?: (?:et )?(?:on joue a|jouons a|ouvre) (.+))?$"),
    Idioma.EN to Regex("^(?:i m|im|i am) (?:home|back)(?: (?:and )?(?:let s play|lets play|open) (.+))?$"),
)

/** Texto sin tildes, signos ni «fénix» delante: «Fénix, ya llegué.» → «ya llegue». */
internal fun normalizarOrden(t: String) =
    simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim().removePrefix("fenix ")

/**
 * «Llegué», «estoy en casa, vamos a jugar Hades», «I'm home»… → `{}` sin juego o `{"juego": "hades"}`.
 * Preguntas, otras frases o un juego de más de 5 palabras → null.
 */
fun atajoLlegada(t: String, idioma: Idioma = Idioma.ES): JsonObject? {
    if ('?' in t) return null
    val m = ORDEN_LLEGADA.getValue(idioma).matchEntire(normalizarOrden(t)) ?: return null
    val juego = limpiarJuego(m.groupValues[1].trim())
    if (juego.isEmpty()) return JsonObject(emptyMap())
    if (juego.split(" ").size > 5) return null
    return JsonObject(mapOf("juego" to JsonPrimitive(juego)))
}

private val DELANTE_DEL_JUEGO = Regex(
    "^(?:(?:vamos a jugar|juguemos|jugar|let s play|lets play|play|giochiamo|on joue|jouons) )?" +
        "(?:(?:a la|al|a|el|la|the|alla|allo|ai|au|a l) )?",
)

/** «a counter strike», «al counter», «juguemos a hades» → solo el juego. */
internal fun limpiarJuego(t: String) = t.replaceFirst(DELANTE_DEL_JUEGO, "").trim()

internal val ATAJO_LLEGADA = porIdioma(::atajoLlegada)

private const val SPOTIFY = "org.mpris.MediaPlayer2.spotify"
private const val ESPERA_SPOTIFY_MS = 15_000L
private const val ESPERA_JUEGO_MS = 30_000L
private val NEGATIVOS = setOf("no", "nada", "ninguno", "no nada", "niente", "nessuno", "non", "rien", "aucun", "nothing", "none")
private val GRACIAS = Regex(" (?:gracias|grazie|merci|thanks|thank you)$")

/**
 * Rutina «llegué a casa»: saluda, pone Spotify y abre el juego pedido (de Steam o, si no, entre las apps).
 * Sin juego pregunta «¿A qué jugamos?» y durante 30 s toma la siguiente frase corta como su nombre.
 */
class HerramientaLlegada(
    private val comandos: Comandos,
    private val apps: () -> List<AppEscritorio>,
    private val juegos: () -> List<JuegoSteam>,
    private val nombreUsuario: () -> String,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val hora: () -> Int = { LocalTime.now().hour },
    private val ahora: () -> Long = System::currentTimeMillis,
    private val esperar: suspend (Long) -> Unit = { delay(it) },
) : Herramienta {
    override val nombre = "llegue_a_casa"
    override val descripcion = "Rutina de llegada a casa: saluda, pone Spotify y abre el juego que diga el usuario."
    override val parametros = mapOf("juego" to "juego que abrir, p. ej. Counter Strike (opcional)")
    override val opcionales = setOf("juego")
    override val ejemplos = listOf("Llegué, vamos a jugar Hades" to """{"juego": "Hades"}""")

    /** Hasta cuándo la siguiente frase corta es la respuesta a «¿A qué jugamos?» (0 = no se espera nada). */
    @Volatile private var esperandoHasta = 0L

    override fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? {
        coincidir(texto, idiomas, ATAJO_LLEGADA)?.let { (args, i) -> return Atajo(args, i) }
        if (ahora() >= esperandoHasta || '?' in texto) return null
        val r = normalizarOrden(texto)
        if (r.isEmpty() || r.split(" ").size > 5) return null
        if (!esNegativo(r) && !esJuegoConocido(limpiarJuego(r))) return null
        return Atajo(JsonObject(mapOf("respuesta" to JsonPrimitive(r))), idiomas)
    }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        args.texto("respuesta")?.let { r ->
            esperandoHasta = 0L
            if (esNegativo(r)) return ResultadoHerramienta.Ok(idioma.t("Vale.", "Va bene.", "D'accord.", "Okay."))
            val pedido = limpiarJuego(r)
            return ResultadoHerramienta.Ok(fraseJuego(abrirJuego(pedido), pedido))
        }
        val partes = mutableListOf(saludo())
        val musica = ponerSpotify()
        val pedido = args.texto("juego")?.takeIf { it.isNotBlank() }
        if (pedido == null) {
            partes += if (musica) idioma.t("Puse Spotify.", "Ho messo Spotify.", "J'ai mis Spotify.", "I put on Spotify.") else sinSpotify()
            partes += idioma.t("¿A qué jugamos?", "A cosa giochiamo?", "On joue à quoi ?", "What are we playing?")
            esperandoHasta = ahora() + ESPERA_JUEGO_MS
        } else {
            val j = abrirJuego(pedido)
            when {
                musica && j.abierto -> partes += idioma.t("Puse Spotify y abrí ${j.nombre}.", "Ho messo Spotify e ho aperto ${j.nombre}.",
                    "J'ai mis Spotify et ouvert ${j.nombre}.", "I put on Spotify and opened ${j.nombre}.")
                else -> {
                    partes += if (musica) idioma.t("Puse Spotify.", "Ho messo Spotify.", "J'ai mis Spotify.", "I put on Spotify.") else sinSpotify()
                    partes += fraseJuego(j, pedido)
                }
            }
        }
        return ResultadoHerramienta.Ok(partes.joinToString(" "))
    }

    private fun esNegativo(r: String) = r.replace(GRACIAS, "") in NEGATIVOS

    /**
     * Si [pedido] es de verdad un juego: está en Steam, o es el comienzo del nombre de una app instalada.
     * Así «pausa la música» o «sube el volumen» durante la espera siguen yendo a su herramienta.
     */
    private fun esJuegoConocido(pedido: String): Boolean {
        if (pedido.isEmpty()) return false
        if (buscarJuego(pedido, juegos()) != null) return true
        return apps().any { simplificar(it.nombre).startsWith(simplificar(pedido)) }
    }

    private fun saludo(): String {
        val n = nombreUsuario().trim()
        val h = hora()
        val parte = when (h) {
            in 5..11 -> idioma.t("Buenos días.", "Buongiorno.", "Bonjour.", "Good morning.")
            in 12..18 -> idioma.t("Buenas tardes.", "Buon pomeriggio.", "Bon après-midi.", "Good afternoon.")
            else -> idioma.t("Buenas noches.", "Buonasera.", "Bonsoir.", "Good evening.")
        }
        val hola = if (n.isEmpty()) idioma.t("¡Bienvenido!", "Bentornato!", "Bon retour !", "Welcome!")
        else idioma.t("¡Bienvenido, $n!", "Bentornato, $n!", "Bon retour, $n !", "Welcome, $n!")
        return "$hola $parte"
    }

    private fun sinSpotify() = idioma.t("No encontré Spotify.", "Non ho trovato Spotify.", "Je n'ai pas trouvé Spotify.", "I couldn't find Spotify.")
    private fun abri(j: String) = idioma.t("Abrí $j.", "Ho aperto $j.", "J'ai ouvert $j.", "Opened $j.")
    private fun noEncontre(p: String) = idioma.t("No encontré $p entre tus juegos.", "Non ho trovato $p tra i tuoi giochi.",
        "Je n'ai pas trouvé $p parmi tes jeux.", "I couldn't find $p among your games.")

    /** Abre Spotify si hace falta, espera su reproductor y le da Play si no está sonando. true = suena (o lo intentó). */
    private suspend fun ponerSpotify(): Boolean {
        if (!spotifyEsta()) {
            val app = mejorCoincidencia("spotify", apps().map { it.nombre to it.id })?.let { id -> apps().first { it.id == id } }
                ?: return false
            if (comandos.correr("gio", "launch", app.archivo).codigo != 0) return false
            val inicio = ahora()
            var esta = false
            while (!esta && ahora() - inicio < ESPERA_SPOTIFY_MS) {
                esperar(500)
                esta = spotifyEsta()
            }
            if (!esta) return false
        }
        val estado = gdbus(SPOTIFY, "org.freedesktop.DBus.Properties.Get", "org.mpris.MediaPlayer2.Player", "PlaybackStatus")
        if (estado == null || "'Playing'" !in estado) gdbus(SPOTIFY, "org.mpris.MediaPlayer2.Player.Play")
        return true
    }

    private suspend fun spotifyEsta(): Boolean {
        val r = comandos.correr("gdbus", "call", "--session", "--dest", "org.freedesktop.DBus", "--object-path",
            "/org/freedesktop/DBus", "--method", "org.freedesktop.DBus.ListNames")
        return r.codigo == 0 && "'$SPOTIFY'" in r.texto
    }

    private suspend fun gdbus(destino: String, metodo: String, vararg extra: String): String? {
        val r = comandos.correr("gdbus", "call", "--session", "--dest", destino, "--object-path", "/org/mpris/MediaPlayer2",
            "--method", metodo, *extra)
        return r.texto.takeIf { r.codigo == 0 }
    }

    /** [nombre] = el juego encontrado (null si no está); [abierto] = si arrancó. */
    private class Juego(val nombre: String?, val abierto: Boolean)

    private fun fraseJuego(j: Juego, pedido: String) = when {
        j.nombre == null -> noEncontre(pedido)
        j.abierto -> abri(j.nombre)
        else -> idioma.t("No pude abrir ${j.nombre}.", "Non sono riuscito ad aprire ${j.nombre}.",
            "Je n'ai pas pu ouvrir ${j.nombre}.", "I couldn't open ${j.nombre}.")
    }

    /** Steam primero; si no, entre las apps instaladas. */
    private suspend fun abrirJuego(pedido: String): Juego {
        buscarJuego(pedido, juegos())?.let { j ->
            return Juego(j.nombre, comandos.correr("gio", "open", "steam://rungameid/${j.appid}").codigo == 0)
        }
        val lista = apps()
        val app = mejorCoincidencia(pedido, lista.map { it.nombre to it.id })?.let { id -> lista.first { it.id == id } }
            ?: return Juego(null, false)
        return Juego(app.nombre, comandos.correr("gio", "launch", app.archivo).codigo == 0)
    }
}

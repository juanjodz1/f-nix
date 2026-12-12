package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.elegir
import com.fenixasistente.app.idioma.porIdioma
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class Lugar(val nombre: String, val lat: Double, val lon: Double)

/** Código de Open-Meteo → estado del cielo en español, italiano, francés e inglés. */
private val CODIGOS_CLIMA = mapOf(
    0 to listOf("despejado", "sereno", "dégagé", "clear"),
    1 to listOf("mayormente despejado", "prevalentemente sereno", "plutôt dégagé", "mostly clear"),
    2 to listOf("parcialmente nublado", "parzialmente nuvoloso", "partiellement nuageux", "partly cloudy"),
    3 to listOf("nublado", "nuvoloso", "nuageux", "cloudy"),
    45 to listOf("niebla", "nebbia", "brouillard", "fog"),
    48 to listOf("niebla", "nebbia", "brouillard", "fog"),
    51 to listOf("llovizna", "pioggerella", "bruine", "drizzle"),
    53 to listOf("llovizna", "pioggerella", "bruine", "drizzle"),
    55 to listOf("llovizna fuerte", "pioggerella intensa", "forte bruine", "heavy drizzle"),
    61 to listOf("lluvia ligera", "pioggia leggera", "pluie légère", "light rain"),
    63 to listOf("lluvia", "pioggia", "pluie", "rain"),
    65 to listOf("lluvia fuerte", "pioggia forte", "forte pluie", "heavy rain"),
    80 to listOf("chubascos", "rovesci", "averses", "showers"),
    81 to listOf("chubascos fuertes", "rovesci forti", "fortes averses", "heavy showers"),
    82 to listOf("chubascos violentos", "rovesci violenti", "averses violentes", "violent showers"),
    95 to listOf("tormenta", "temporale", "orage", "thunderstorm"),
    96 to listOf("tormenta con granizo", "temporale con grandine", "orage avec grêle", "thunderstorm with hail"),
)

private fun List<String>.en(i: Idioma) = i.elegir(this[0], this[1], this[2], this[3])

private val json = Json { ignoreUnknownKeys = true }

/** Primer resultado de la geocodificación de Open-Meteo; null si no encontró la ciudad. */
fun lugarDeGeo(geo: String): Lugar? {
    val r = json.parseToJsonElement(geo).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
    return Lugar(
        r["name"]!!.jsonPrimitive.content, r["latitude"]!!.jsonPrimitive.double, r["longitude"]!!.jsonPrimitive.double,
    )
}

/** «En Cali: nublado, 24 grados (sensación 25), viento 6 km/h.» (enteros: se oyen mejor), en [idioma]. */
fun textoClima(lugar: Lugar, actual: String, idioma: Idioma = Idioma.ES): String {
    val c = json.parseToJsonElement(actual).jsonObject["current"]!!.jsonObject
    fun n(k: String) = c[k]!!.jsonPrimitive.double.roundToInt()
    val estado = (CODIGOS_CLIMA[c["weather_code"]!!.jsonPrimitive.int]
        ?: listOf("condiciones variables", "condizioni variabili", "conditions variables", "variable conditions")).en(idioma)
    val t = n("temperature_2m"); val s = n("apparent_temperature"); val v = n("wind_speed_10m"); val l = lugar.nombre
    return idioma.elegir(
        "En $l: $estado, $t grados (sensación $s), viento $v km/h.",
        "A $l: $estado, $t gradi (percepiti $s), vento $v km/h.",
        "À $l : $estado, $t degrés (ressenti $s), vent $v km/h.",
        "In $l: $estado, $t degrees (feels like $s), wind $v km/h.",
    )
}

/** Los primeros [max] títulos de un RSS. */
fun parsearRss(xml: String, max: Int): List<String> {
    val f = DocumentBuilderFactory.newInstance().apply {
        // Sin entidades externas (XXE): el RSS viene de internet.
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        isExpandEntityReferences = false
    }
    val items = f.newDocumentBuilder().parse(xml.byteInputStream()).getElementsByTagName("item")
    return (0 until items.length).asSequence().mapNotNull { i ->
        val hijos = items.item(i).childNodes
        (0 until hijos.length).map { hijos.item(it) }.firstOrNull { it.nodeName == "title" }?.textContent?.trim()
    }.filter { it.isNotEmpty() }.take(max).toList()
}

/**
 * Peticiones a internet (Open-Meteo y Google Noticias), con un tiempo máximo por consulta.
 * @param base solo para pruebas: todas las peticiones van a este servidor.
 */
class ClienteRed(private val base: String? = null, timeoutSeg: Long = 8) {
    private val http = OkHttpClient.Builder().callTimeout(timeoutSeg, TimeUnit.SECONDS).build()

    private fun url(real: String, ruta: String) = ((base ?: real) + ruta).toHttpUrl().newBuilder()

    private suspend fun get(url: okhttp3.HttpUrl): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", "Fenix-Android").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body.string()
        }
    }

    suspend fun geocodificar(ciudad: String): Lugar? = lugarDeGeo(get(
        url("https://geocoding-api.open-meteo.com", "/v1/search").addQueryParameter("count", "1")
            .addQueryParameter("language", "es").addQueryParameter("name", ciudad).build(),
    ))

    suspend fun climaActual(l: Lugar, idioma: Idioma = Idioma.ES): String = textoClima(l, idioma = idioma, actual = get(
        url("https://api.open-meteo.com", "/v1/forecast")
            .addQueryParameter("current", "temperature_2m,apparent_temperature,weather_code,wind_speed_10m,precipitation")
            .addQueryParameter("latitude", l.lat.toString()).addQueryParameter("longitude", l.lon.toString()).build(),
    ))

    /** Titulares principales o, con [tema], la búsqueda de Google Noticias sobre ese tema. */
    suspend fun titulares(tema: String? = null): List<String> = parsearRss(get(
        url("https://news.google.com", if (tema == null) "/rss" else "/rss/search")
            .apply { if (tema != null) addQueryParameter("q", tema) }
            .addQueryParameter("hl", "es-419").addQueryParameter("gl", "CO")
            .addQueryParameter("ceid", "CO:es-419").build(),
    ), 50)
}

/** Frases que piden otra cosa aunque nombren el clima o las noticias («Anota que mañana veo las noticias»). */
private val OTRA_ORDEN = Regex("""\b(anota|apunta|recuerd\w*|alarma|mensaje|whatsapp|escrib\w*|llam\w*|dile|marca\w*)\b""")
private val OTRA_ORDEN_POR = mapOf(
    Idioma.ES to OTRA_ORDEN,
    Idioma.EN to Regex("""\b(note|remind\w*|remember|alarm|message|whatsapp|write|call|text|tell)\b"""),
    Idioma.FR to Regex("""\b(note|rappel\w*|souviens|alarme|message|whatsapp|ecri\w*|appel\w*|dis lui)\b"""),
    Idioma.IT to Regex("""\b(annota|segna|ricord\w*|sveglia|messaggio|whatsapp|scriv\w*|chiam\w*|dille|digli)\b"""),
)
internal val PIDE_CLIMA = Regex("""\b(clima|temperatura|pronostico|va a llover|llovera|que tiempo hace)\b""")
/** Lo mismo que [PIDE_CLIMA] en cada idioma (texto sin tildes). */
internal val PIDE_CLIMA_POR = mapOf(
    Idioma.ES to PIDE_CLIMA,
    Idioma.EN to Regex("""\b(weather|temperature|forecast|going to rain|will it rain|is it raining|how hot|how cold)\b"""),
    Idioma.FR to Regex("""\b(meteo|quel temps|temps qu il fait|temperature|previsions?|pleuvoir|va pleuvoir)\b"""),
    Idioma.IT to Regex("""\b(meteo|che tempo|tempo fa|temperatura|previsioni|piovera|piovere)\b"""),
)
/** «¿A qué temperatura hierve el agua?», «pronóstico del partido»: no es el clima. */
private val NO_ES_CLIMA = mapOf(
    Idioma.ES to Regex("""\b(agua|hierve|cuerpo|corporal|horno|nevera|motor|fiebre|partido)\b"""),
    Idioma.EN to Regex("""\b(water|boil\w*|body|oven|fridge|engine|fever|match|game)\b"""),
    Idioma.FR to Regex("""\b(eau|bout|bouillir|corps|four|frigo|moteur|fievre|match)\b"""),
    Idioma.IT to Regex("""\b(acqua|bolle|bollire|corpo|forno|frigo|motore|febbre|partita)\b"""),
)
/** «en Bogotá», «en Santa Marta», «en San José del Guaviare»: palabras con mayúscula tras «en» (corta en «hoy», «,»…). */
private val CIUDAD = mapOf(
    Idioma.ES to Regex("""\b[Ee]n\s+(\p{Lu}\p{L}*(?:\s+(?:(?:de|del|la|las|los)\s+)?\p{Lu}\p{L}*)*)"""),
    Idioma.EN to Regex("""\b[Ii]n\s+(\p{Lu}\p{L}*(?:\s+(?:(?:of|de|del|la)\s+)?\p{Lu}\p{L}*)*)"""),
    Idioma.FR to Regex("""(?:^|\s)[àÀ]\s+(\p{Lu}\p{L}*(?:\s+(?:(?:de|du|la|le|les)\s+)?\p{Lu}\p{L}*)*)"""),
    Idioma.IT to Regex("""\b(?:[Aa]|[Aa]d|[Ii]n)\s+(\p{Lu}\p{L}*(?:\s+(?:(?:di|del|della)\s+)?\p{Lu}\p{L}*)*)"""),
)
internal val PIDE_NOTICIAS = Regex("""\b(noticias?|titulares)\b""")
internal val PIDE_NOTICIAS_POR = mapOf(
    Idioma.ES to PIDE_NOTICIAS,
    Idioma.EN to Regex("""\b(news|headlines)\b"""),
    Idioma.FR to Regex("""\b(nouvelles|actualites|actus|infos|gros titres)\b"""),
    Idioma.IT to Regex("""\b(notizie|notizia|titoli|telegiornale)\b"""),
)
private val TEMA = mapOf(
    Idioma.ES to Regex("""\b(?:noticias?|titulares)\s+(?:sobre|de|del|acerca\s+de)\s+(.+?)[.?!]*$""", RegexOption.IGNORE_CASE),
    Idioma.EN to Regex("""\b(?:news|headlines)\s+(?:about|on|regarding)\s+(.+?)[.?!]*$""", RegexOption.IGNORE_CASE),
    Idioma.FR to Regex("""\b(?:nouvelles|actualités|actualites|actus|infos)\s+(?:sur|à propos de|a propos de)\s+(.+?)[.?!]*$""", RegexOption.IGNORE_CASE),
    Idioma.IT to Regex("""\b(?:notizie|titoli)\s+(?:su|sul|sulla|sullo|sui|sulle|di|del|della)\s+(.+?)[.?!]*$""", RegexOption.IGNORE_CASE),
)
private val SIN_TEMA = setOf(
    "hoy", "ahora", "ultima hora", "el dia", "dia", "la manana", "esta manana", "la tarde", "esta tarde", "la noche",
    "esta noche", "ayer", "esta semana", "la semana",
    "today", "now", "the day", "this morning", "tonight", "this week", "yesterday",
    "aujourd'hui", "aujourd’hui", "jour", "ce matin", "ce soir", "la semaine", "hier",
    "oggi", "stamattina", "stasera", "ieri", "settimana", "giorno", "oggi pomeriggio",
)

/**
 * «¿Qué clima hace en Bogotá?» → {ciudad: Bogotá}; «¿Va a llover?» → {} (ciudad de Ajustes).
 * Atajo y no modelo: con 16 herramientas el modelo a veces se inventa el clima.
 */
fun atajoClima(t: String, idioma: Idioma = Idioma.ES, todasLasReglas: Boolean = false): JsonObject? {
    val p = simplificar(t).let { if (idioma == Idioma.ES) it else it.replace(Regex("[^a-z0-9 ]"), " ") }
    if (!PIDE_CLIMA_POR.getValue(idioma).containsMatchIn(p) || descarta(OTRA_ORDEN_POR, p, idioma, todasLasReglas) ||
        descarta(NO_ES_CLIMA, p, idioma, todasLasReglas)) return null
    val ciudad = CIUDAD.getValue(idioma).find(t.trim())?.groupValues?.get(1)?.trim()
    return JsonObject(if (ciudad != null) mapOf("ciudad" to JsonPrimitive(ciudad)) else emptyMap())
}

/** «Dame las noticias de hoy» → {}; «Noticias sobre fútbol» → {tema: fútbol}. El modelo a veces inventaba titulares. */
fun atajoNoticias(t: String, idioma: Idioma = Idioma.ES, todasLasReglas: Boolean = false): JsonObject? {
    val p = simplificar(t).let { if (idioma == Idioma.ES) it else it.replace(Regex("[^a-z0-9 ]"), " ") }
    if (!PIDE_NOTICIAS_POR.getValue(idioma).containsMatchIn(p) || descarta(OTRA_ORDEN_POR, p, idioma, todasLasReglas)) return null
    val tema = TEMA.getValue(idioma).find(t.trim())?.groupValues?.get(1)?.trim()?.takeIf { simplificar(it) !in SIN_TEMA }
    return JsonObject(if (tema != null) mapOf("tema" to JsonPrimitive(tema)) else emptyMap())
}

/**
 * Lo que descarta un atajo («hierve el agua», «anota…»): solo lo del idioma, o con [todos] lo de los cuatro (cuando
 * Fénix acepta varios idiomas, una frase se prueba también con las reglas de los demás: «a che temperatura bolle
 * l'acqua» no es el clima aunque «temperatura» también sea español).
 */
private fun descarta(m: Map<Idioma, Regex>, p: String, idioma: Idioma, todos: Boolean) =
    if (todos) m.values.any { it.containsMatchIn(p) } else m.getValue(idioma).containsMatchIn(p)

class HerramientaClima(
    private val red: ClienteRed,
    private val ciudadPorDefecto: suspend () -> String,
    private val idioma: IdiomaActual = IdiomaActual(),
) : Herramienta {
    override val nombre = "clima"
    override val descripcion = "Dice el clima actual de una ciudad (si no la dicen, la ciudad de Ajustes)."
    override val parametros = mapOf("ciudad" to "nombre de la ciudad")
    override val opcionales = setOf("ciudad")
    override val necesitaInternet = true
    override val ejemplos = listOf("¿Qué clima hace en Bogotá?" to """{"ciudad": "Bogotá"}""", "¿Va a llover?" to "{}")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, porIdioma { t, i -> atajoClima(t, i, idiomas.size > 1) })?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val ciudad = args.texto("ciudad") ?: ciudadPorDefecto().trim().ifEmpty { null }
            ?: return ResultadoHerramienta.Error(idioma.t("¿De qué ciudad? Dímela, o guárdala en Ajustes.",
                "Di quale città? Dimmela, o salvala nelle Impostazioni.",
                "Quelle ville ? Dis-la-moi, ou enregistre-la dans les Réglages.", "Which city? Tell me, or save it in Settings."))
        return try {
            val l = red.geocodificar(ciudad) ?: return ResultadoHerramienta.Ok(idioma.t("No encontré la ciudad $ciudad.",
                "Non ho trovato la città $ciudad.", "Je n'ai pas trouvé la ville $ciudad.", "I couldn't find the city $ciudad."))
            ResultadoHerramienta.Ok(red.climaActual(l, idioma.valor))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ResultadoHerramienta.Error(idioma.t("No pude consultar el clima.", "Non sono riuscito a controllare il meteo.",
                "Je n'ai pas pu consulter la météo.", "I couldn't check the weather."))
        }
    }
}

class HerramientaNoticias(private val red: ClienteRed, private val idioma: IdiomaActual = IdiomaActual()) : Herramienta {
    override val nombre = "noticias"
    override val descripcion = "Lee titulares de noticias recientes de Google Noticias; opcionalmente sobre un tema."
    override val parametros = mapOf("tema" to "tema de las noticias")
    override val opcionales = setOf("tema")
    override val necesitaInternet = true
    override val ejemplos = listOf("Dame las noticias" to "{}")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, porIdioma { t, i -> atajoNoticias(t, i, idiomas.size > 1) })?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val tema = args.texto("tema")?.trim()?.ifEmpty { null }
        return try {
            val elegidos = red.titulares(tema).take(6)
            if (elegidos.isEmpty()) {
                ResultadoHerramienta.Ok(
                    if (tema != null) idioma.t("No encontré noticias sobre eso.", "Non ho trovato notizie su questo.",
                        "Je n'ai pas trouvé d'actualités là-dessus.", "I couldn't find any news about that.")
                    else idioma.t("No encontré noticias.", "Non ho trovato notizie.", "Je n'ai pas trouvé d'actualités.", "I couldn't find any news."),
                )
            } else ResultadoHerramienta.Ok(elegidos.joinToString("\n"), externo = true)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ResultadoHerramienta.Error(idioma.t("No pude consultar las noticias.", "Non sono riuscito a controllare le notizie.",
                "Je n'ai pas pu consulter les actualités.", "I couldn't check the news."))
        }
    }
}

package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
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

private val CODIGOS_CLIMA = mapOf(
    0 to "despejado", 1 to "mayormente despejado", 2 to "parcialmente nublado", 3 to "nublado",
    45 to "niebla", 48 to "niebla", 51 to "llovizna", 53 to "llovizna", 55 to "llovizna fuerte",
    61 to "lluvia ligera", 63 to "lluvia", 65 to "lluvia fuerte", 80 to "chubascos",
    81 to "chubascos fuertes", 82 to "chubascos violentos", 95 to "tormenta", 96 to "tormenta con granizo",
)

private val json = Json { ignoreUnknownKeys = true }

/** Primer resultado de la geocodificación de Open-Meteo; null si no encontró la ciudad. */
fun lugarDeGeo(geo: String): Lugar? {
    val r = json.parseToJsonElement(geo).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
    return Lugar(
        r["name"]!!.jsonPrimitive.content, r["latitude"]!!.jsonPrimitive.double, r["longitude"]!!.jsonPrimitive.double,
    )
}

/** «En Cali: nublado, 24 grados (sensación 25), viento 6 km/h.» (enteros: se oyen mejor). */
fun textoClima(lugar: Lugar, actual: String): String {
    val c = json.parseToJsonElement(actual).jsonObject["current"]!!.jsonObject
    fun n(k: String) = c[k]!!.jsonPrimitive.double.roundToInt()
    val estado = CODIGOS_CLIMA[c["weather_code"]!!.jsonPrimitive.int] ?: "condiciones variables"
    return "En ${lugar.nombre}: $estado, ${n("temperature_2m")} grados (sensación ${n("apparent_temperature")}), " +
        "viento ${n("wind_speed_10m")} km/h."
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

    suspend fun climaActual(l: Lugar): String = textoClima(l, get(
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
internal val PIDE_CLIMA = Regex("""\b(clima|temperatura|pronostico|va a llover|llovera|que tiempo hace)\b""")
/** Lo mismo que [PIDE_CLIMA] en cada idioma (texto sin tildes). */
internal val PIDE_CLIMA_POR = mapOf(
    Idioma.ES to PIDE_CLIMA,
    Idioma.EN to Regex("""\b(weather|temperature|forecast|going to rain|will it rain|is it raining|how hot|how cold)\b"""),
    Idioma.FR to Regex("""\b(meteo|quel temps|temps qu il fait|temperature|previsions?|pleuvoir|va pleuvoir)\b"""),
    Idioma.IT to Regex("""\b(meteo|che tempo|tempo fa|temperatura|previsioni|piovera|piovere)\b"""),
)
/** «¿A qué temperatura hierve el agua?», «pronóstico del partido»: no es el clima. */
private val NO_ES_CLIMA = Regex("""\b(agua|hierve|cuerpo|corporal|horno|nevera|motor|fiebre|partido)\b""")
/** «en Bogotá», «en Santa Marta», «en San José del Guaviare»: palabras con mayúscula tras «en» (corta en «hoy», «,»…). */
private val CIUDAD = Regex("""\b[Ee]n\s+(\p{Lu}\p{L}*(?:\s+(?:(?:de|del|la|las|los)\s+)?\p{Lu}\p{L}*)*)""")
internal val PIDE_NOTICIAS = Regex("""\b(noticias?|titulares)\b""")
internal val PIDE_NOTICIAS_POR = mapOf(
    Idioma.ES to PIDE_NOTICIAS,
    Idioma.EN to Regex("""\b(news|headlines)\b"""),
    Idioma.FR to Regex("""\b(nouvelles|actualites|actus|infos|gros titres)\b"""),
    Idioma.IT to Regex("""\b(notizie|notizia|titoli|telegiornale)\b"""),
)
private val TEMA = Regex("""\b(?:noticias?|titulares)\s+(?:sobre|de|del|acerca\s+de)\s+(.+?)[.?!]*$""", RegexOption.IGNORE_CASE)
private val SIN_TEMA = setOf(
    "hoy", "ahora", "ultima hora", "el dia", "dia", "la manana", "esta manana", "la tarde", "esta tarde", "la noche",
    "esta noche", "ayer", "esta semana", "la semana",
)

/**
 * «¿Qué clima hace en Bogotá?» → {ciudad: Bogotá}; «¿Va a llover?» → {} (ciudad de Ajustes).
 * Atajo y no modelo: con 16 herramientas el modelo a veces se inventa el clima.
 */
fun atajoClima(t: String): JsonObject? {
    val p = simplificar(t)
    if (!PIDE_CLIMA.containsMatchIn(p) || OTRA_ORDEN.containsMatchIn(p) || NO_ES_CLIMA.containsMatchIn(p)) return null
    val ciudad = CIUDAD.find(t.trim())?.groupValues?.get(1)?.trim()
    return JsonObject(if (ciudad != null) mapOf("ciudad" to JsonPrimitive(ciudad)) else emptyMap())
}

/** «Dame las noticias de hoy» → {}; «Noticias sobre fútbol» → {tema: fútbol}. El modelo a veces inventaba titulares. */
fun atajoNoticias(t: String): JsonObject? {
    val p = simplificar(t)
    if (!PIDE_NOTICIAS.containsMatchIn(p) || OTRA_ORDEN.containsMatchIn(p)) return null
    val tema = TEMA.find(t.trim())?.groupValues?.get(1)?.trim()?.takeIf { simplificar(it) !in SIN_TEMA }
    return JsonObject(if (tema != null) mapOf("tema" to JsonPrimitive(tema)) else emptyMap())
}

class HerramientaClima(private val red: ClienteRed, private val ciudadPorDefecto: suspend () -> String) : Herramienta {
    override val nombre = "clima"
    override val descripcion = "Dice el clima actual de una ciudad (si no la dicen, la ciudad de Ajustes)."
    override val parametros = mapOf("ciudad" to "nombre de la ciudad")
    override val opcionales = setOf("ciudad")
    override val necesitaInternet = true
    override val ejemplos = listOf("¿Qué clima hace en Bogotá?" to """{"ciudad": "Bogotá"}""", "¿Va a llover?" to "{}")
    override fun atajo(texto: String) = atajoClima(texto)

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val ciudad = args.texto("ciudad") ?: ciudadPorDefecto().trim().ifEmpty { null }
            ?: return ResultadoHerramienta.Error("¿De qué ciudad? Dímela, o guárdala en Ajustes.")
        return try {
            val l = red.geocodificar(ciudad) ?: return ResultadoHerramienta.Ok("No encontré la ciudad $ciudad.")
            ResultadoHerramienta.Ok(red.climaActual(l))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ResultadoHerramienta.Error("No pude consultar el clima.")
        }
    }
}

class HerramientaNoticias(private val red: ClienteRed) : Herramienta {
    override val nombre = "noticias"
    override val descripcion = "Lee titulares de noticias recientes de Google Noticias; opcionalmente sobre un tema."
    override val parametros = mapOf("tema" to "tema de las noticias")
    override val opcionales = setOf("tema")
    override val necesitaInternet = true
    override val ejemplos = listOf("Dame las noticias" to "{}")
    override fun atajo(texto: String) = atajoNoticias(texto)

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val tema = args.texto("tema")?.trim()?.ifEmpty { null }
        return try {
            val elegidos = red.titulares(tema).take(6)
            if (elegidos.isEmpty()) ResultadoHerramienta.Ok("No encontré noticias${if (tema != null) " sobre eso" else ""}.")
            else ResultadoHerramienta.Ok(elegidos.joinToString("\n"), externo = true)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ResultadoHerramienta.Error("No pude consultar las noticias.")
        }
    }
}

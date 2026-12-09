package com.fenixasistente.app.herramientas

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RedTest {
    private val geoCali = """{"results":[{"name":"Cali","latitude":3.43722,"longitude":-76.5225,"country":"Colombia"}]}"""
    private val actual = """{"current":{"temperature_2m":24.1,"apparent_temperature":25.0,"weather_code":3,"wind_speed_10m":6.2,"precipitation":0.0}}"""
    private val rss = """<?xml version="1.0"?><rss><channel><title>Google News</title>""" +
        (1..8).joinToString("") { "<item><title>Titular $it - Medio</title></item>" } + "</channel></rss>"

    private val servidor = MockWebServer().also { it.start() }
    @After fun cerrar() = servidor.shutdown()
    private fun red() = ClienteRed(base = servidor.url("/").toString().trimEnd('/'), timeoutSeg = 2)
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test fun lugarYClima() {
        val l = lugarDeGeo(geoCali)!!
        assertEquals("Cali", l.nombre)
        assertEquals("En Cali: nublado, 24 grados (sensación 25), viento 6 km/h.", textoClima(l, actual))
    }

    @Test fun codigoDesconocido() =
        assertTrue(textoClima(Lugar("X", 0.0, 0.0), actual.replace("\"weather_code\":3", "\"weather_code\":7")).contains("condiciones variables"))

    @Test fun geoSinResultados() = assertEquals(null, lugarDeGeo("""{"generationtime_ms":0.5}"""))

    @Test fun rssSeisTitulares() {
        val t = parsearRss(rss, 6)
        assertEquals(6, t.size)
        assertEquals("Titular 1 - Medio", t[0])
    }

    @Test fun climaPorRed() = runTest {
        servidor.enqueue(MockResponse().setBody(geoCali))
        servidor.enqueue(MockResponse().setBody(actual))
        val r = HerramientaClima(red(), ciudadPorDefecto = { "" }).ejecutar(args("ciudad" to "Cali"))
        assertEquals(ResultadoHerramienta.Ok("En Cali: nublado, 24 grados (sensación 25), viento 6 km/h."), r)
        assertTrue(servidor.takeRequest().path!!.contains("name=Cali"))
    }

    @Test fun climaCiudadInexistente() = runTest {
        servidor.enqueue(MockResponse().setBody("{}"))
        assertEquals(ResultadoHerramienta.Ok("No encontré la ciudad Narnia."),
            HerramientaClima(red(), ciudadPorDefecto = { "" }).ejecutar(args("ciudad" to "Narnia")))
    }

    @Test fun climaUsaLaCiudadDeAjustes() = runTest {
        servidor.enqueue(MockResponse().setBody(geoCali))
        servidor.enqueue(MockResponse().setBody(actual))
        HerramientaClima(red(), ciudadPorDefecto = { "Cali" }).ejecutar(args())
        assertTrue(servidor.takeRequest().path!!.contains("name=Cali"))
    }

    @Test fun climaSinCiudadPregunta() = runTest {
        assertEquals(ResultadoHerramienta.Error("¿De qué ciudad? Dímela, o guárdala en Ajustes."),
            HerramientaClima(red(), ciudadPorDefecto = { "" }).ejecutar(args()))
    }

    @Test fun servidorLentoDaErrorATiempo() = runTest {
        servidor.enqueue(MockResponse().setBody(geoCali).setHeadersDelay(10, TimeUnit.SECONDS))
        val t0 = System.nanoTime()
        val r = HerramientaClima(red(), ciudadPorDefecto = { "" }).ejecutar(args("ciudad" to "Cali"))
        val seg = (System.nanoTime() - t0) / 1e9
        assertEquals(ResultadoHerramienta.Error("No pude consultar el clima."), r)
        assertTrue("tardó $seg s", seg < 5)
    }

    @Test fun noticiasSonExternas() = runTest {
        servidor.enqueue(MockResponse().setBody(rss))
        val r = HerramientaNoticias(red()).ejecutar(args()) as ResultadoHerramienta.Ok
        assertTrue(r.externo)
        assertEquals(6, r.texto.lines().size)
    }

    @Test fun noticiasPorTemaUsaLaBusquedaDeGoogleNoticias() = runTest {
        servidor.enqueue(MockResponse().setBody(rss))
        val r = HerramientaNoticias(red()).ejecutar(args("tema" to "fútbol colombiano")) as ResultadoHerramienta.Ok
        val pedido = servidor.takeRequest().requestUrl!!
        assertEquals("/rss/search", pedido.encodedPath)
        assertEquals("fútbol colombiano", pedido.queryParameter("q"))
        assertEquals("CO", pedido.queryParameter("gl"))
        assertEquals(6, r.texto.lines().size)
        assertTrue(r.externo)
    }

    @Test fun noticiasError500() = runTest {
        servidor.enqueue(MockResponse().setResponseCode(500))
        assertEquals(ResultadoHerramienta.Error("No pude consultar las noticias."), HerramientaNoticias(red()).ejecutar(args()))
    }
}

/** Atajos: con 16 herramientas el modelo a veces inventa titulares o el clima en vez de consultarlos. */
class AtajosRedTest {
    private fun json(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test fun noticias() {
        assertEquals(json(), atajoNoticias("Dame las noticias de hoy"))
        assertEquals(json(), atajoNoticias("¿Qué noticias hay?"))
        assertEquals(json(), atajoNoticias("Léeme los titulares."))
        assertEquals(json("tema" to "fútbol"), atajoNoticias("Noticias sobre fútbol"))
        assertEquals(json("tema" to "Colombia"), atajoNoticias("Fénix, dame las noticias de Colombia"))
        assertEquals(null, atajoNoticias("Anota que mañana veo las noticias"))
        assertEquals(null, atajoNoticias("Abre la cámara"))
        assertEquals(json(), atajoNoticias("Dame las noticias del día"))
        assertEquals(json(), atajoNoticias("¿Cuáles son las noticias de esta mañana?"))
    }

    @Test fun clima() {
        assertEquals(json("ciudad" to "Bogotá"), atajoClima("¿Qué clima hace en Bogotá?"))
        assertEquals(json("ciudad" to "Santa Marta"), atajoClima("¿Cuál es la temperatura en Santa Marta?"))
        assertEquals(json(), atajoClima("¿Va a llover?"))
        assertEquals(json(), atajoClima("¿Qué tiempo hace hoy?"))
        assertEquals(json(), atajoClima("¿Cómo está el clima?"))
        assertEquals(null, atajoClima("¿Cuánto tiempo falta para las 5?"))
        assertEquals(null, atajoClima("Recuérdame llevar paraguas si va a llover"))
        assertEquals(json("ciudad" to "Bogotá"), atajoClima("¿Qué clima hace en Bogotá hoy?"))
        assertEquals(json("ciudad" to "Medellín"), atajoClima("¿Va a llover mañana en Medellín?"))
        assertEquals(json("ciudad" to "Cali"), atajoClima("¿Cómo está el clima en Cali, Colombia?"))
        assertEquals(json("ciudad" to "Pasto"), atajoClima("¿Qué temperatura hace en Pasto ahora?"))
        assertEquals(null, atajoClima("¿A qué temperatura hierve el agua?"))
        assertEquals(null, atajoClima("Llama a mamá y dile que va a llover"))
    }
}

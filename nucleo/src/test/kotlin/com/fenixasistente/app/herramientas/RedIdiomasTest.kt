package com.fenixasistente.app.herramientas

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RedIdiomasTest {
    private val todos = Idioma.entries.toSet()
    private fun en(i: Idioma) = IdiomaActual(todos).apply { valor = i }
    private val actual = """{"current":{"temperature_2m":24.1,"apparent_temperature":25.0,"weather_code":3,"wind_speed_10m":6.2,"precipitation":0.0}}"""
    private val geoCali = """{"results":[{"name":"Cali","latitude":3.43722,"longitude":-76.5225,"country":"Colombia"}]}"""
    private val servidor = MockWebServer().also { it.start() }
    @After fun cerrar() = servidor.shutdown()
    private fun red() = ClienteRed(base = servidor.url("/").toString().trimEnd('/'), timeoutSeg = 2)
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private val clima = HerramientaClima(ClienteRed(), { "" })
    private val noticias = HerramientaNoticias(ClienteRed())
    private fun ciudad(h: Herramienta, t: String) = h.atajoEn(t, todos)?.args?.get("ciudad")?.let { (it as JsonPrimitive).content }
    private fun tema(h: Herramienta, t: String) = h.atajoEn(t, todos)?.args?.get("tema")?.let { (it as JsonPrimitive).content }

    @Test
    fun climaEnCuatroIdiomas() {
        assertEquals("New York", ciudad(clima, "What's the weather in New York today?"))
        assertEquals(JsonObject(emptyMap()), clima.atajoEn("is it going to rain?", todos)?.args)
        assertEquals("Paris", ciudad(clima, "Quel temps fait-il à Paris ?"))
        assertEquals(JsonObject(emptyMap()), clima.atajoEn("il va pleuvoir aujourd'hui ?", todos)?.args)
        assertEquals("Roma", ciudad(clima, "Che tempo fa a Roma?"))
        assertEquals(JsonObject(emptyMap()), clima.atajoEn("domani pioverà?", todos)?.args)
        assertEquals(setOf(Idioma.EN), clima.atajoEn("what's the weather like", todos)!!.idiomas)
    }

    @Test
    fun climaNoRobaFrasesNormales() {
        listOf("At what temperature does water boil?", "remind me to check the weather", "à quelle température bout l'eau ?",
            "note que la météo est belle", "a che temperatura bolle l'acqua?", "ricordami di guardare il meteo")
            .forEach { assertNull(it, clima.atajoEn(it, todos)) }
        assertNull(clima.atajoEn("what's the weather like", setOf(Idioma.ES)))
    }

    @Test
    fun noticiasEnCuatroIdiomas() {
        assertEquals(JsonObject(emptyMap()), noticias.atajoEn("give me today's news", todos)?.args)
        assertEquals("football", tema(noticias, "news about football"))
        assertEquals("le football", tema(noticias, "les actualités sur le football"))
        assertEquals(JsonObject(emptyMap()), noticias.atajoEn("les infos d'aujourd'hui", todos)?.args)
        assertEquals("calcio", tema(noticias, "notizie sul calcio"))
        assertEquals(JsonObject(emptyMap()), noticias.atajoEn("dammi le notizie di oggi", todos)?.args)
    }

    @Test
    fun noticiasNoRobaFrasesNormales() {
        listOf("write a message about the news", "écris un message sur les infos", "scrivi un messaggio sulle notizie")
            .forEach { assertNull(it, noticias.atajoEn(it, todos)) }
    }

    @Test
    fun textoClimaPorIdioma() {
        val l = Lugar("Cali", 0.0, 0.0)
        assertEquals("In Cali: cloudy, 24 degrees (feels like 25), wind 6 km/h.", textoClima(l, actual, Idioma.EN))
        assertEquals("À Cali : nuageux, 24 degrés (ressenti 25), vent 6 km/h.", textoClima(l, actual, Idioma.FR))
        assertEquals("A Cali: nuvoloso, 24 gradi (percepiti 25), vento 6 km/h.", textoClima(l, actual, Idioma.IT))
    }

    @Test
    fun frasesDeRedEnIngles() = runTest {
        val i = en(Idioma.EN)
        assertEquals(ResultadoHerramienta.Error("Which city? Tell me, or save it in Settings."),
            HerramientaClima(red(), { "" }, i).ejecutar(args()))
        servidor.enqueue(MockResponse().setBody("{}"))
        assertEquals(ResultadoHerramienta.Ok("I couldn't find the city Narnia."),
            HerramientaClima(red(), { "" }, i).ejecutar(args("ciudad" to "Narnia")))
        servidor.enqueue(MockResponse().setBody(geoCali))
        servidor.enqueue(MockResponse().setBody(actual))
        assertEquals(ResultadoHerramienta.Ok("In Cali: cloudy, 24 degrees (feels like 25), wind 6 km/h."),
            HerramientaClima(red(), { "" }, i).ejecutar(args("ciudad" to "Cali")))
        servidor.enqueue(MockResponse().setBody("<rss><channel></channel></rss>"))
        assertEquals(ResultadoHerramienta.Ok("I couldn't find any news about that."),
            HerramientaNoticias(red(), i).ejecutar(args("tema" to "x")))
        servidor.enqueue(MockResponse().setResponseCode(500))
        assertEquals(ResultadoHerramienta.Error("I couldn't check the news."), HerramientaNoticias(red(), i).ejecutar(args()))
    }

    @Test
    fun frasesDeRedEnFrancesEItaliano() = runTest {
        assertEquals(ResultadoHerramienta.Error("Quelle ville ? Dis-la-moi, ou enregistre-la dans les Réglages."),
            HerramientaClima(red(), { "" }, en(Idioma.FR)).ejecutar(args()))
        servidor.enqueue(MockResponse().setResponseCode(500))
        assertEquals(ResultadoHerramienta.Error("Non sono riuscito a controllare il meteo."),
            HerramientaClima(red(), { "" }, en(Idioma.IT)).ejecutar(args("ciudad" to "Roma")))
    }
}

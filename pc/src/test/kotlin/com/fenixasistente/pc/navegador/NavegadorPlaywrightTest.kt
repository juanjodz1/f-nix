package com.fenixasistente.pc.navegador

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

class NavegadorPlaywrightTest {
    private val servidor = MockWebServer()
    private lateinit var nav: NavegadorPlaywright

    private val formulario = """
        <html><head><title>Prueba</title></head><body>
        <form onsubmit="document.title = document.getElementById('q').value; return false;">
          <input id="q" type="text" aria-label="Buscar">
          <button type="submit">Enviar</button>
        </form>
        <button style="position:absolute;left:80px;top:80px;width:60px;height:40px"
                onclick="document.title='Clic'">Punto</button>
        <a href="/b">Ir a B</a>
        </body></html>
    """.trimIndent()

    @Before
    fun preparar() {
        assumeTrue("No hay Chromium para probar", buscarChromium() != null)
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/b" -> MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody("<html><head><title>B</title></head><body><p>Página B</p></body></html>")
                else -> MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody(formulario)
            }
        }
        servidor.start()
        nav = NavegadorPlaywright(visible = false)
    }

    @After
    fun cerrar() {
        if (::nav.isInitialized) nav.cerrar()
        servidor.shutdown()
    }

    private fun e(vararg pares: Pair<String, Any>): JsonObject = buildJsonObject {
        for ((k, v) in pares) when (v) {
            is String -> put(k, v)
            is Number -> put(k, v)
            is Boolean -> put(k, v)
            is JsonObject -> put(k, v)
        }
    }

    private fun ref(r: String) = buildJsonObject { put("type", "ref"); put("ref", r) }
    private fun punto(x: Int, y: Int) = buildJsonObject { put("type", "coordinate"); put("x", x); put("y", y) }
    private fun url(p: String = "/") = servidor.url(p).toString()
    private fun refDe(arbol: String, texto: String) = Regex("""\[(ref_\d+)]""").find(arbol.lines().first { texto in it })!!.groupValues[1]

    private suspend fun titulo(): String = nav.ejecutar("list_tabs", e()).pestanas!!.first { it.activa }.titulo

    @Test
    fun navegaYLeeArbol() = runBlocking {
        val r = nav.ejecutar("navigate", e("url" to url()))
        assertFalse(r.texto, r.error)
        assertEquals("Prueba", r.pestanas!!.single().titulo)
        val arbol = nav.ejecutar("read_page", e("filter" to "interactive")).texto!!
        assertTrue(arbol, Regex("""button "Enviar" \[ref_\d+]""").containsMatchIn(arbol))
    }

    @Test
    fun clicPorRefEscribeYTecla() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        val arbol = nav.ejecutar("read_page", e("filter" to "interactive")).texto!!
        assertFalse(nav.ejecutar("left_click", e("target" to ref(refDe(arbol, "Buscar")))).error)
        assertFalse(nav.ejecutar("type", e("text" to "hola")).error)
        assertFalse(nav.ejecutar("key", e("text" to "Enter")).error)
        assertEquals("hola", titulo())
    }

    @Test
    fun clicPorCoordenada() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        assertFalse(nav.ejecutar("left_click", e("target" to punto(100, 100))).error)
        assertEquals("Clic", titulo())
    }

    @Test
    fun capturaEsPng1280x720() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        val png = nav.ejecutar("screenshot", e()).png!!
        val img = ImageIO.read(ByteArrayInputStream(png))
        assertEquals(1280, img.width)
        assertEquals(720, img.height)
    }

    @Test
    fun refViejaDaError() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        val r = refDe(nav.ejecutar("read_page", e("filter" to "interactive")).texto!!, "Enviar")
        nav.ejecutar("navigate", e("url" to url("/b")))
        val res = nav.ejecutar("left_click", e("target" to ref(r)))
        assertTrue(res.error)
        assertTrue(res.texto!!, "stale" in res.texto!!)
    }

    @Test
    fun pestanasNuevaCambiarCerrar() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        val nueva = nav.ejecutar("new_tab", e())
        assertEquals(2, nueva.pestanas!!.size)
        assertEquals(listOf("tab-2"), nueva.abiertas)
        assertEquals("tab-1", nav.ejecutar("switch_tab", e("tab_id" to "tab-1")).pestanas!!.single { it.activa }.id)
        assertEquals(1, nav.ejecutar("close_tab", e("tab_id" to "tab-2")).pestanas!!.size)
    }

    @Test
    fun rechazaEsquemaPeligroso() = runBlocking {
        assertTrue(nav.ejecutar("navigate", e("url" to "javascript:alert(1)")).error)
    }

    @Test
    fun cerrarVentanaYReabrir() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        nav.cerrarParaPrueba()
        assertEquals(CERRADO, nav.ejecutar("screenshot", e()).texto)
        val r = nav.ejecutar("navigate", e("url" to url("/b")))
        assertFalse(r.texto, r.error)
        assertEquals("B", r.pestanas!!.single().titulo)
    }

    @Test
    fun textoDeLaPaginaYBuscar() = runBlocking {
        nav.ejecutar("navigate", e("url" to url("/b")))
        assertTrue(nav.ejecutar("get_page_text", e()).texto!!.contains("Página B"))
        nav.ejecutar("navigate", e("url" to url()))
        val f = nav.ejecutar("find", e("query" to "boton enviar")).texto!!
        assertTrue(f, "Enviar" in f)
    }

    @Test
    fun matarChromiumUnaPestana() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        nav.matarParaPrueba()
        assertEquals(CERRADO, nav.ejecutar("screenshot", e()).texto)
        // La tarea siguiente abre un navegador nuevo a la primera.
        val r = nav.ejecutar("navigate", e("url" to url("/b")))
        assertFalse(r.texto, r.error)
        assertEquals("B", r.pestanas!!.single().titulo)
    }

    @Test
    fun matarChromiumDosPestanas() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        nav.ejecutar("new_tab", e())
        nav.matarParaPrueba()
        assertEquals(CERRADO, nav.ejecutar("screenshot", e()).texto)
        assertFalse(nav.ejecutar("navigate", e("url" to url("/b"))).error)
    }

    @Test
    fun entradaRaraEsErrorNoExcepcion() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        val r = nav.ejecutar("left_click", e("target" to "ref_1"))
        assertTrue(r.error)
        assertFalse(nav.ejecutar("screenshot", e()).error)
    }

    @Test
    fun refsNoSeRepitenEntrePestanas() = runBlocking {
        nav.ejecutar("navigate", e("url" to url()))
        val r1 = refDe(nav.ejecutar("read_page", e("filter" to "interactive")).texto!!, "Enviar")
        nav.ejecutar("new_tab", e())
        nav.ejecutar("navigate", e("url" to url()))
        val r2 = refDe(nav.ejecutar("read_page", e("filter" to "interactive")).texto!!, "Enviar")
        assertTrue("$r1 vs $r2", r1 != r2)
        // La ref de la pestaña 1 usada en la 2 no hace clic en otra cosa.
        val res = nav.ejecutar("left_click", e("target" to ref(r1)))
        assertTrue(res.error)
    }
}

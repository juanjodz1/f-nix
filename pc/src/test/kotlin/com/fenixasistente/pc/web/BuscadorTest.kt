package com.fenixasistente.pc.web

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Copia reducida de la página de resultados de html.duckduckgo.com. */
fun paginaDuckDuckGo(vararg resultados: Triple<String, String, String>, anuncio: Boolean = true) = buildString {
    append("<html><body><div id=\"links\">")
    if (anuncio) append(
        """<div class="result results_links results_links_deep result--ad"><h2 class="result__title">
        <a class="result__a" href="https://duckduckgo.com/y.js?ad_domain=tienda.com&amp;ad_provider=bing">Compra ya</a></h2>
        <a class="result__snippet" href="#">Oferta</a></div>""",
    )
    for ((titulo, url, resumen) in resultados) append(
        """<div class="result results_links results_links_deep web-result"><div class="links_main links_deep result__body">
        <h2 class="result__title"><a rel="nofollow" class="result__a"
        href="//duckduckgo.com/l/?uddg=${java.net.URLEncoder.encode(url, "UTF-8")}&amp;rut=abc123">$titulo</a></h2>
        <a class="result__snippet" href="#">$resumen</a></div></div>""",
    )
    append("</div></body></html>")
}

class BuscadorTest {
    private val servidor = MockWebServer()
    @After fun cerrar() = servidor.shutdown()

    @Test fun parseaResultados() {
        val r = parsearDuckDuckGo(paginaDuckDuckGo(
            Triple("Malenia | Elden Ring Wiki", "https://eldenring.wiki.fextralife.com/Malenia", "Malenia es un <b>jefe</b> opcional."),
            Triple("Cómo vencer a Malenia", "https://www.ejemplo.com/guia?x=1&y=2", "Guía paso a paso."),
        ))
        assertEquals(2, r.size)
        assertEquals("Malenia | Elden Ring Wiki", r[0].titulo)
        assertEquals("Malenia es un jefe opcional.", r[0].resumen)
        assertEquals("eldenring.wiki.fextralife.com", r[0].dominio)
        assertEquals("www.ejemplo.com", r[1].dominio)
    }

    @Test fun decodificaEnlaceDeRedireccion() {
        val r = parsearDuckDuckGo(paginaDuckDuckGo(Triple("Guía", "https://www.ejemplo.com/guia?x=1&y=2", "…")))
        assertEquals("https://www.ejemplo.com/guia?x=1&y=2", r.single().url)
    }

    @Test fun enlaceDirectoTambienSirve() {
        val html = """<div class="result"><a class="result__a" href="https://directo.com/a">Directo</a>
            <a class="result__snippet">Hola</a></div>"""
        assertEquals("https://directo.com/a", parsearDuckDuckGo(html).single().url)
    }

    @Test fun ignoraAnuncios() {
        val r = parsearDuckDuckGo(paginaDuckDuckGo(Triple("Uno", "https://uno.com/", "a")))
        assertFalse(r.any { "y.js" in it.url || it.titulo == "Compra ya" })
    }

    @Test fun paginaDeAnomaliaEsBloqueo() = runBlocking {
        servidor.enqueue(MockResponse().setBody("""<html><body><form id="challenge-form" action="/anomaly.js">
            <div class="anomaly-modal__title">Unfortunately, bots use DuckDuckGo too.</div></form></body></html>"""))
        assertEquals(Busqueda.Bloqueado, Buscador(OkHttpClient(), servidor.url("/").toString()).buscar("hola"))
    }

    @Test fun codigoDeErrorEsBloqueo() = runBlocking {
        servidor.enqueue(MockResponse().setResponseCode(403))
        assertEquals(Busqueda.Bloqueado, Buscador(OkHttpClient(), servidor.url("/").toString()).buscar("hola"))
    }

    @Test fun textoUtilPrefiereParrafosConLaPregunta() {
        val html = """<html><body><p>Bienvenido a nuestra wiki de juegos.</p><p>Suscríbete al boletín.</p>
            <p>Malenia es débil al sangrado y a la congelación.</p><p>Otro párrafo sin nada.</p></body></html>"""
        val t = textoUtil(html, "¿A qué es débil Malenia?", max = 60)
        assertTrue(t, t.startsWith("Malenia es débil al sangrado"))
    }

    @Test fun textoUtilQuitaMenusYScripts() {
        val html = """<html><head><script>var x = "Malenia";</script><style>p{}</style></head><body>
            <nav>Inicio Malenia Jefes</nav><header>Malenia header</header><p>Malenia vive en Haligtree.</p>
            <footer>Malenia footer</footer></body></html>"""
        assertEquals("Malenia vive en Haligtree.", textoUtil(html, "Malenia"))
    }

    @Test fun textoUtilNoPasaDelMaximo() {
        val html = "<p>" + "Malenia ".repeat(1000) + "</p>"
        assertTrue(textoUtil(html, "Malenia", max = 300).length <= 301)
    }

    @Test fun saltaLoQueNoEsHtmlYLeeLaSiguiente() = runBlocking {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path!!.startsWith("/html/") -> MockResponse().setBody(paginaDuckDuckGo(
                    Triple("PDF", servidor.url("/doc.pdf").toString(), "un pdf"),
                    Triple("Wiki", servidor.url("/wiki").toString(), "la wiki"),
                ))
                request.path == "/doc.pdf" -> MockResponse().setHeader("Content-Type", "application/pdf").setBody("%PDF")
                else -> MockResponse().setHeader("Content-Type", "text/html; charset=utf-8")
                    .setBody("<p>Malenia es débil al sangrado.</p>")
            }
        }
        val r = Buscador(OkHttpClient(), servidor.url("/").toString()).buscar("debilidad de Malenia") as Busqueda.Ok
        assertEquals(2, r.resultados.size)
        assertEquals("Wiki", r.pagina!!.first.titulo)
        assertEquals("Malenia es débil al sangrado.", r.pagina!!.second)
        val pedido = servidor.takeRequest()
        assertTrue(pedido.path, pedido.path!!.startsWith("/html/?q=debilidad"))
    }

    @Test fun sinResultadosEsOkVacio() = runBlocking {
        servidor.enqueue(MockResponse().setBody("<html><body><div class=\"no-results\">No hay resultados</div></body></html>"))
        val r = Buscador(OkHttpClient(), servidor.url("/").toString()).buscar("xyzzy") as Busqueda.Ok
        assertTrue(r.resultados.isEmpty())
    }

    @Test fun textoUtilAguantaPaginasGrandes() {
        val html = "<html><body><p>uno</p>" + (1..20_000).joinToString("") { "<li>n$it</li>" } + "</body></html>"
        val t0 = System.nanoTime()
        textoUtil(html, "lista")
        assertTrue("tardó ${(System.nanoTime() - t0) / 1_000_000} ms", System.nanoTime() - t0 < 2_000_000_000L)
    }

    @Test fun paginasLentasNoPasanDelPlazoTotal() = runBlocking {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path!!.startsWith("/html") -> MockResponse().setBody(paginaDuckDuckGo(
                    Triple("A", servidor.url("/a").toString(), "a"),
                    Triple("B", servidor.url("/b").toString(), "b"),
                    Triple("C", servidor.url("/c").toString(), "c"), anuncio = false))
                else -> MockResponse().setHeader("Content-Type", "text/html")
                    .setBody("<p>texto de una página que llega tarde</p>").setHeadersDelay(3, java.util.concurrent.TimeUnit.SECONDS)
            }
        }
        val t0 = System.nanoTime()
        val r = Buscador(OkHttpClient(), servidor.url("/").toString(), plazoPaginasMs = 1500).buscar("hola") as Busqueda.Ok
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(3, r.resultados.size)
        assertEquals(null, r.pagina)
        assertTrue("tardó $ms ms", ms < 2800)
    }
}

package com.fenixasistente.pc.web

import com.fenixasistente.app.herramientas.simplificar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.util.concurrent.TimeUnit

data class ResultadoWeb(val titulo: String, val url: String, val resumen: String) {
    val dominio: String get() = url.toHttpUrlOrNull()?.host ?: url
}

sealed interface Busqueda {
    /** [pagina]: el primer resultado que se pudo leer y su texto útil (o null si ninguno). */
    data class Ok(val resultados: List<ResultadoWeb>, val pagina: Pair<ResultadoWeb, String>?) : Busqueda
    /** DuckDuckGo no quiso responder (página de «anomalía» o error HTTP). */
    data object Bloqueado : Busqueda
    data class Fallo(val mensaje: String) : Busqueda
}

/** Los resultados de `html.duckduckgo.com/html/`, sin anuncios. */
fun parsearDuckDuckGo(html: String): List<ResultadoWeb> {
    val doc = Jsoup.parse(html)
    return doc.select("div.result").filterNot { it.hasClass("result--ad") }.mapNotNull { r ->
        val a = r.selectFirst("a.result__a") ?: return@mapNotNull null
        val url = urlReal(a.attr("href")) ?: return@mapNotNull null
        ResultadoWeb(a.text().trim(), url, r.selectFirst(".result__snippet")?.text()?.trim().orEmpty())
    }
}

/** DuckDuckGo envuelve los enlaces en `//duckduckgo.com/l/?uddg=<url>`; los anuncios pasan por `y.js`. */
private fun urlReal(href: String): String? {
    val completo = if (href.startsWith("//")) "https:$href" else href
    val u = completo.toHttpUrlOrNull() ?: return null
    if (u.host.endsWith("duckduckgo.com")) {
        if (u.encodedPath == "/y.js") return null
        return u.queryParameter("uddg")?.takeIf { it.toHttpUrlOrNull() != null }
    }
    return completo.takeIf { u.scheme == "http" || u.scheme == "https" }
}

private val PALABRAS_VACIAS = setOf(
    "como", "cual", "cuales", "cuando", "donde", "para", "porque", "quien", "esta", "este", "esto", "sobre", "tiene",
    "hace", "puedo", "dime", "busca", "buscar", "the", "what", "when", "where", "how", "with",
)

private fun palabras(t: String) =
    simplificar(t).split(Regex("[^a-z0-9ñ]+")).filter { it.length >= 4 && it !in PALABRAS_VACIAS }.toSet()

/**
 * Lo que vale la pena leer de una página: sin menús, scripts ni pies; primero los párrafos que tienen palabras de
 * la [pregunta] (en su orden original), hasta [max] letras.
 */
fun textoUtil(html: String, pregunta: String, max: Int = 1500): String {
    val doc = Jsoup.parse(html)
    doc.select("script, style, noscript, nav, header, footer, aside, form, iframe, svg").remove()
    val bloques = doc.select("p, li, h1, h2, h3, td").map { it.ownText().ifBlank { it.text() }.trim() }
        .filter { it.length >= 20 || (it.isNotEmpty() && doc.select("p").size <= 1) }
        .distinct()
    val claves = palabras(pregunta)
    val conPregunta = bloques.withIndex().filter { (_, b) -> palabras(b).any { it in claves } }
    val elegidos = (conPregunta.ifEmpty { bloques.withIndex().toList() }).sortedBy { it.index }.map { it.value }
    val texto = StringBuilder()
    for (b in elegidos) {
        if (texto.length >= max) break
        if (texto.isNotEmpty()) texto.append(' ')
        texto.append(b)
    }
    return if (texto.length > max) texto.substring(0, max).trimEnd() + "…" else texto.toString()
}

private const val NAVEGADOR = "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0"
private const val MAX_BYTES = 1_000_000L

/**
 * Busca en DuckDuckGo (sin cuenta) y lee la primera página de los resultados que se deje leer.
 * Solo sale a internet la consulta y las páginas de los resultados.
 */
class Buscador(cliente: OkHttpClient, private val base: String = "https://html.duckduckgo.com", segundos: Long = 8) {
    private val cliente = cliente.newBuilder().callTimeout(segundos, TimeUnit.SECONDS).build()

    suspend fun buscar(consulta: String, paginasALeer: Int = 3): Busqueda = withContext(Dispatchers.IO) {
        val url = base.trimEnd('/').toHttpUrl().newBuilder().addPathSegment("html").addPathSegment("")
            .addQueryParameter("q", consulta).build()
        val html = try {
            cliente.newCall(pedido(url.toString())).execute().use { r ->
                if (!r.isSuccessful) return@withContext Busqueda.Bloqueado
                r.body.string()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext Busqueda.Fallo(e.message ?: e.javaClass.simpleName)
        }
        if ("anomaly" in html && "result__a" !in html) return@withContext Busqueda.Bloqueado
        val resultados = parsearDuckDuckGo(html).take(5)
        val pagina = resultados.take(paginasALeer).firstNotNullOfOrNull { r ->
            leer(r.url)?.let { textoUtil(it, consulta) }?.takeIf { it.isNotBlank() }?.let { r to it }
        }
        Busqueda.Ok(resultados, pagina)
    }

    private fun pedido(url: String) = Request.Builder().url(url)
        .header("User-Agent", NAVEGADOR).header("Accept-Language", "es-CO,es;q=0.9,en;q=0.5").build()

    /** El HTML de [url], o null si no es HTML, es muy grande o no responde. */
    private fun leer(url: String): String? = runCatching {
        cliente.newCall(pedido(url)).execute().use { r ->
            val tipo = r.body.contentType()
            if (!r.isSuccessful || tipo == null || tipo.subtype != "html") return null
            val fuente = r.body.source()
            fuente.request(MAX_BYTES)
            val bytes = fuente.buffer.let { b -> b.readByteArray(minOf(b.size, MAX_BYTES)) }
            String(bytes, tipo.charset() ?: Charsets.UTF_8)
        }
    }.getOrNull()
}

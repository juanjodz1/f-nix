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
import com.fenixasistente.pc.web.Busqueda
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** «busca X [en Google]» en cada idioma; [donde] es solo el sitio (sin la consulta) y [noEs] lo que no es una búsqueda. */
private class ReglasBusca(val busca: Regex, val donde: Regex, val porFavor: String, val noEs: Regex? = null)

private val REGLAS_BUSCA = mapOf(
    Idioma.ES to ReglasBusca(
        Regex("^(?:busca|buscame|buscar|busqueme|busque) (.+?)(?: en (?:internet|google|firefox|la web|la red|duckduckgo))?$"),
        Regex("^en (internet|google|firefox|la web|la red|duckduckgo)$"), " por favor",
    ),
    Idioma.EN to ReglasBusca(
        Regex("^(?:search(?: for)?|look up|google) (.+?)(?: (?:on|in) (?:the internet|google|firefox|the web|duckduckgo))?$"),
        Regex("^(on|in) (the internet|google|firefox|the web|duckduckgo)$"), " please",
    ),
    Idioma.FR to ReglasBusca(
        Regex("^(?:cherche|recherche|cherche moi) (.+?)(?: (?:sur|dans) (?:internet|google|firefox|le web|duckduckgo))?$"),
        Regex("^(sur|dans) (internet|google|firefox|le web|duckduckgo)$"), " s il te plait",
        noEs = Regex("^(a|moi a) "),
    ),
    Idioma.IT to ReglasBusca(
        Regex("^(?:cerca|cercami) (.+?)(?: (?:su|in) (?:internet|google|firefox|il web|la rete|duckduckgo))?$"),
        Regex("^(su|in) (internet|google|firefox|il web|la rete|duckduckgo)$"), " per favore",
        noEs = Regex("^d[ie] "),   // «cerca di dormire» = «intenta dormir»; «cerca de aquí…» es español
    ),
)

private val ATAJO_BUSCA = porIdioma(::atajoAbrirBusqueda)

/** «Busca X», «búscame X», «busca X en Google/internet/Firefox» → abrir la búsqueda en Firefox. */
fun atajoAbrirBusqueda(texto: String, idioma: Idioma = Idioma.ES): JsonObject? {
    val r = REGLAS_BUSCA.getValue(idioma)
    if (idioma != Idioma.ES && '?' in texto) return null
    val s = simplificar(texto).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(r.porFavor)
    val consulta = r.busca.matchEntire(s)?.groupValues?.get(1)?.trim() ?: return null
    if (consulta.isEmpty() || r.donde.matches(consulta) || r.noEs?.containsMatchIn(consulta) == true) return null
    return JsonObject(mapOf("consulta" to JsonPrimitive(consulta)))
}

/** Cómo se le pide a Fénix que abra [consulta] en Firefox, en el idioma (para ofrecerlo). */
private fun ordenBusca(idioma: Idioma, consulta: String) = when (idioma) {
    Idioma.ES -> "«busca $consulta»"; Idioma.IT -> "«cerca $consulta»"; Idioma.FR -> "« cherche $consulta »"
    Idioma.EN -> "\"search for $consulta\""
}

/** Abre la búsqueda en Firefox, con el buscador que Juan tenga puesto ahí. */
class HerramientaAbrirBusqueda(private val comandos: Comandos, private val idioma: IdiomaActual = IdiomaActual()) : Herramienta {
    override val nombre = "abrir_busqueda"
    override val descripcion = "Abre una búsqueda en Firefox para que el usuario la vea (cuando dice «busca …»)."
    override val parametros = mapOf("consulta" to "qué buscar")
    override val ejemplos = listOf("Busca trucos de Minecraft" to """{"consulta": "trucos de minecraft"}""")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_BUSCA)?.let { (v, i) -> Atajo(v, i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val consulta = args.texto("consulta")?.trim()?.ifEmpty { null } ?: return ResultadoHerramienta.Error(idioma.t("¿Qué busco?", "Cosa cerco?", "Qu'est-ce que je cherche ?", "What should I search for?"))
        if (comandos.correr("sh", "-c", "command -v firefox").codigo != 0) {
            return ResultadoHerramienta.Error(idioma.t("No encontré Firefox en este computador.", "Non ho trovato Firefox su questo computer.", "Je n'ai pas trouvé Firefox sur cet ordinateur.", "I couldn't find Firefox on this computer."))
        }
        // setsid -f: Firefox queda aparte y Fénix no lo espera (si Firefox no estaba abierto, seguiría corriendo).
        val r = comandos.correr("setsid", "-f", "firefox", "--search", argumentoBusqueda(consulta))
        return if (r.codigo == 0) ResultadoHerramienta.Ok(idioma.t("Listo, lo busqué en Firefox.", "Fatto, l'ho cercato su Firefox.", "Voilà, je l'ai cherché dans Firefox.", "Done, I searched for it in Firefox."))
        else ResultadoHerramienta.Error(idioma.t("No pude abrir Firefox.", "Non sono riuscito ad aprire Firefox.", "Je n'ai pas pu ouvrir Firefox.", "I couldn't open Firefox."))
    }
}

/** Lo más largo que puede ser el resultado de una búsqueda (cabe en el contexto del modelo con el historial). */
const val LIMITE_BUSQUEDA = 2500

/** Busca en la web por su cuenta (DuckDuckGo) y le pasa al modelo lo encontrado para que responda nombrando la página. */
class HerramientaBuscarWeb(
    private val idioma: IdiomaActual = IdiomaActual(),
    private val buscar: suspend (String) -> Busqueda,
) : Herramienta {
    override val nombre = "buscar_web"
    override val descripcion = "Busca en internet para responder preguntas de datos que no sabes o que cambian " +
        "(videojuegos, fechas de salida, guías, requisitos, precios, resultados). Responde nombrando la página."
    override val parametros = mapOf("consulta" to "qué buscar, en pocas palabras")
    override val necesitaInternet = true
    override val ejemplos = listOf(
        "¿Cuándo sale Hollow Knight Silksong?" to """{"consulta": "fecha de salida Hollow Knight Silksong"}""",
        "¿Cómo le gano a Malenia?" to """{"consulta": "cómo vencer a Malenia Elden Ring"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val consulta = args.texto("consulta")?.trim()?.ifEmpty { null } ?: return ResultadoHerramienta.Error(idioma.t("¿Qué busco?", "Cosa cerco?", "Qu'est-ce que je cherche ?", "What should I search for?"))
        val orden = ordenBusca(idioma.valor, consulta)
        val ofrecer = idioma.t("¿Te lo abro en Firefox? Dime $orden.", "Te lo apro su Firefox? Di' $orden.", "Je te l'ouvre dans Firefox ? Dis-moi $orden.", "Should I open it in Firefox? Say $orden.")
        return when (val r = buscar(consulta)) {
            Busqueda.Bloqueado -> ResultadoHerramienta.Error(idioma.t("DuckDuckGo no me dejó buscar ahora.", "DuckDuckGo non mi ha lasciato cercare adesso.", "DuckDuckGo ne m'a pas laissé chercher pour l'instant.", "DuckDuckGo didn't let me search right now.") + " $ofrecer")
            is Busqueda.Fallo -> ResultadoHerramienta.Error(idioma.t("No pude buscar eso ahora.", "Non sono riuscito a cercarlo adesso.", "Je n'ai pas pu chercher ça pour l'instant.", "I couldn't search for that right now.") + " $ofrecer")
            is Busqueda.Ok -> if (r.resultados.isEmpty()) ResultadoHerramienta.Error(idioma.t("No encontré nada.", "Non ho trovato niente.", "Je n'ai rien trouvé.", "I didn't find anything.") + " $ofrecer")
            else ResultadoHerramienta.Ok(armar(r), externo = true)
        }
    }

    private fun armar(r: Busqueda.Ok): String {
        val texto = StringBuilder("Resultados de la búsqueda (responde breve y di de qué página sale):\n")
        r.pagina?.let { (res, t) -> texto.append("Texto de ${res.dominio}: ").append(t.take(1200)).append('\n') }
        for (res in r.resultados) {
            val linea = "«${res.titulo.take(120)}» (${res.dominio}): ${res.resumen.take(250)}\n"
            if (texto.length + linea.length > LIMITE_BUSQUEDA) break
            texto.append(linea)
        }
        return texto.toString().take(LIMITE_BUSQUEDA)
    }
}

/**
 * La consulta como argumento de Firefox. Si empieza con «-», Firefox la leería como una opción suya (--headless, -P…):
 * con un espacio delante ya no (los buscadores ignoran ese espacio).
 */
fun argumentoBusqueda(consulta: String): String = consulta.trim().let { if (it.startsWith("-")) " $it" else it }

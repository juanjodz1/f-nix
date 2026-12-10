package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.pc.sistema.Comandos
import com.fenixasistente.pc.web.Busqueda
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val BUSCA = Regex("^(?:busca|buscame|buscar|busqueme|busque) (.+?)(?: en (?:internet|google|firefox|la web|la red|duckduckgo))?$")

/** «Busca X», «búscame X», «busca X en Google/internet/Firefox» → abrir la búsqueda en Firefox. */
fun atajoAbrirBusqueda(texto: String): JsonObject? {
    val s = simplificar(texto).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(" por favor")
    val consulta = BUSCA.matchEntire(s)?.groupValues?.get(1)?.trim() ?: return null
    if (consulta.isEmpty() || Regex("^en (internet|google|firefox|la web|la red|duckduckgo)$").matches(consulta)) return null
    return JsonObject(mapOf("consulta" to JsonPrimitive(consulta)))
}

/** Abre la búsqueda en Firefox, con el buscador que Juan tenga puesto ahí. */
class HerramientaAbrirBusqueda(private val comandos: Comandos) : Herramienta {
    override val nombre = "abrir_busqueda"
    override val descripcion = "Abre una búsqueda en Firefox para que el usuario la vea (cuando dice «busca …»)."
    override val parametros = mapOf("consulta" to "qué buscar")
    override val ejemplos = listOf("Busca trucos de Minecraft" to """{"consulta": "trucos de minecraft"}""")
    override fun atajo(texto: String) = atajoAbrirBusqueda(texto)

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val consulta = args.texto("consulta")?.trim()?.ifEmpty { null } ?: return ResultadoHerramienta.Error("¿Qué busco?")
        if (comandos.correr("sh", "-c", "command -v firefox").codigo != 0) {
            return ResultadoHerramienta.Error("No encontré Firefox en este computador.")
        }
        // setsid -f: Firefox queda aparte y Fénix no lo espera (si Firefox no estaba abierto, seguiría corriendo).
        val r = comandos.correr("setsid", "-f", "firefox", "--search", consulta)
        return if (r.codigo == 0) ResultadoHerramienta.Ok("Listo, lo busqué en Firefox.")
        else ResultadoHerramienta.Error("No pude abrir Firefox.")
    }
}

/** Lo más largo que puede ser el resultado de una búsqueda (cabe en el contexto del modelo con el historial). */
const val LIMITE_BUSQUEDA = 2500

/** Busca en la web por su cuenta (DuckDuckGo) y le pasa al modelo lo encontrado para que responda nombrando la página. */
class HerramientaBuscarWeb(private val buscar: suspend (String) -> Busqueda) : Herramienta {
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
        val consulta = args.texto("consulta")?.trim()?.ifEmpty { null } ?: return ResultadoHerramienta.Error("¿Qué busco?")
        val ofrecer = "¿Te lo abro en Firefox? Dime «busca $consulta»."
        return when (val r = buscar(consulta)) {
            Busqueda.Bloqueado -> ResultadoHerramienta.Error("DuckDuckGo no me dejó buscar ahora. $ofrecer")
            is Busqueda.Fallo -> ResultadoHerramienta.Error("No pude buscar eso ahora. $ofrecer")
            is Busqueda.Ok -> if (r.resultados.isEmpty()) ResultadoHerramienta.Error("No encontré nada. $ofrecer")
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

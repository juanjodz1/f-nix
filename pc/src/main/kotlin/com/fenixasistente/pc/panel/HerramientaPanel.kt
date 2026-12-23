package com.fenixasistente.pc.panel

import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.correo.ClaveRechazada
import com.fenixasistente.pc.correo.Cuenta
import com.fenixasistente.pc.correo.GMAIL_CLAVE
import com.fenixasistente.pc.correo.GMAIL_CUENTA
import com.fenixasistente.pc.correo.Llavero
import com.fenixasistente.pc.herramientas.normalizarOrden
import com.fenixasistente.pc.mejora.ResultadoClaude
import com.fenixasistente.pc.sistema.Comandos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

private val ABRIR = mapOf(
    Idioma.ES to Regex("^(?:abre|abreme|abrir|muestrame|ensename) (?:mi|el) panel(?: de juan)?(?: por favor)?$"),
    Idioma.IT to Regex("^(?:apri|aprimi|mostrami) (?:il mio|il) pannello(?: per favore)?$"),
    Idioma.FR to Regex("^(?:ouvre|montre moi) (?:mon|le) (?:panneau|tableau de bord)(?: s il te plait)?$"),
    Idioma.EN to Regex("^(?:open|show me) (?:my|the) (?:panel|dashboard)(?: please)?$"),
)

private val HOY = mapOf(
    Idioma.ES to Regex("^(?:que tengo (?:para )?hoy|que tengo que hacer hoy|que hay (?:en )?(?:mi|el) panel|que dice (?:mi|el) panel|" +
        "(?:lee|leeme) (?:mi|el) panel|(?:dame |lee |leeme )?(?:mi|el) resumen (?:del dia|de hoy))(?: por favor)?$"),
    Idioma.IT to Regex("^(?:che cosa ho|cosa ho|cosa devo fare) oggi$|^(?:cosa dice|leggi|leggimi) il (?:mio )?pannello$"),
    Idioma.FR to Regex("^(?:qu est ce que j ai|j ai quoi|qu ai je)(?: a faire)? aujourd hui$|^(?:que dit|lis|lis moi) (?:mon|le) panneau$"),
    Idioma.EN to Regex("^what do i have (?:for )?today$|^what s on (?:my|the) (?:panel|dashboard)$|^read (?:me )?(?:my|the) (?:panel|dashboard)$"),
)

// Sobre el texto original, para no perder tildes ni signos de la pregunta.
private val PREGUNTA = mapOf(
    Idioma.ES to "(?:preg[uú]ntale|pregunta|dile|p[ií]dele|consulta con|consúltale)\\s+(?:al?\\s+)?(?:mi\\s+|el\\s+)?(?:agente\\s+(?:de\\s+)?)?" +
        "(contenidos?|datos|asistente)",
    Idioma.IT to "(?:chiedi|di)\\s+(?:a[il]?\\s+|all['’]\\s*)?(?:(?:mio|agente)\\s+)*(contenut[oi]|dati|assistente)",
    Idioma.FR to "(?:demande|dis)\\s+(?:à|a|au|aux)\\s+(?:l['’]\\s*)?(?:agent\\s+)?(contenus?|donn[ée]es|assistant)",
    Idioma.EN to "(?:ask|tell)\\s+(?:my\\s+|the\\s+)?(content|data|assistant)(?:\\s+agent)?",
).mapValues { (_, r) -> Regex("^\\W*(?:f[eé]nix\\W+)?$r\\b[\\s,:]+(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)) }

private fun arg(clave: String, valor: String) = JsonObject(mapOf(clave to JsonPrimitive(valor)))

/** «Abre mi panel», «¿qué tengo hoy?» y «pregúntale a Contenido …»; cualquier otra cosa → null. */
fun atajoPanel(t: String, idioma: Idioma = Idioma.ES): JsonObject? {
    PREGUNTA.getValue(idioma).matchEntire(t.trim())?.let { m ->
        val pregunta = m.groupValues[2].trim()
        if (pregunta.none { it.isLetterOrDigit() }) return null
        return JsonObject(mapOf("accion" to JsonPrimitive("preguntar"),
            "agente" to JsonPrimitive(agenteDe(m.groupValues[1])!!.name.lowercase()), "pregunta" to JsonPrimitive(pregunta)))
    }
    val s = normalizarOrden(t)
    return when {
        ABRIR.getValue(idioma).matches(s) -> arg("accion", "abrir")
        HOY.getValue(idioma).matches(s) -> arg("accion", "hoy")
        else -> null
    }
}

internal fun agenteDe(t: String): Agente? = normalizarOrden(t).let { s ->
    when {
        s.startsWith("cont") -> Agente.CONTENIDO
        s.startsWith("dat") || s.startsWith("donn") -> Agente.DATOS
        s.startsWith("as") -> Agente.ASISTENTE
        else -> null
    }
}

private val ATAJO_PANEL = porIdioma(::atajoPanel)

/**
 * El panel de Juan por voz: lo abre, lee el día o le pasa una pregunta a uno de sus agentes. Solo lee y contesta.
 * Los datos salen de un borrador de su Gmail; aquí no hay ninguno escrito.
 */
class HerramientaPanel(
    private val llavero: Llavero,
    private val buzon: BuzonPanel,
    private val copia: CopiaPanel,
    private val agentes: PreguntarAgente,
    private val comandos: Comandos,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val hoy: () -> LocalDate = LocalDate::now,
) : Herramienta {
    override val nombre = "panel"
    override val descripcion = "El panel del usuario: abrirlo, leer qué tiene hoy o preguntarle a su agente de contenido, datos o asistente."
    override val parametros = mapOf(
        "accion" to "abrir, hoy o preguntar",
        "agente" to "contenido, datos o asistente (solo al preguntar)",
        "pregunta" to "la pregunta para el agente (solo al preguntar)",
    )
    override val opcionales = setOf("agente", "pregunta")
    override val ejemplos = listOf("¿Qué tengo hoy en mi panel?" to """{"accion": "hoy"}""")

    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) = coincidir(texto, idiomas, ATAJO_PANEL)?.let { (v, i) -> Atajo(v, i) }

    override fun aviso(args: JsonObject): String? {
        if (args.texto("accion") != "preguntar") return null
        val a = args.texto("agente")?.let(::agenteDe)?.nombre(idioma) ?: return null
        return idioma.t("Le pregunto a $a.", "Chiedo a $a.", "Je demande à $a.", "Asking $a.")
    }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta = when (args.texto("accion")) {
        "abrir" -> abrir()
        "preguntar" -> preguntar(args)
        else -> conPanel { p, nota -> ResultadoHerramienta.Ok(nota + p.leer, ajeno = true) }
    }

    private suspend fun abrir(): ResultadoHerramienta {
        // El enlace no cambia: con la copia guardada se abre al momento, sin pasar por Gmail.
        withContext(Dispatchers.IO) { copia.leer() }?.enlace?.let { return abrirEnlace(it) }
        return conPanel { p, _ ->
            p.enlace?.let { abrirEnlace(it) } ?: ResultadoHerramienta.Error(idioma.t("El panel de hoy no trae su enlace.",
                "Il pannello di oggi non ha il link.", "Le panneau d'aujourd'hui n'a pas son lien.", "Today's panel has no link."))
        }
    }

    private suspend fun abrirEnlace(enlace: String): ResultadoHerramienta =
        if (comandos.correr("setsid", "-f", "firefox", enlace).codigo == 0)
            ResultadoHerramienta.Ok(idioma.t("Aquí está tu panel.", "Ecco il tuo pannello.", "Voici ton panneau.", "Here's your panel."))
        else ResultadoHerramienta.Error(idioma.t("No pude abrir Firefox.", "Non sono riuscito ad aprire Firefox.",
            "Je n'ai pas pu ouvrir Firefox.", "I couldn't open Firefox."))

    private suspend fun preguntar(args: JsonObject): ResultadoHerramienta {
        val agente = args.texto("agente")?.let(::agenteDe) ?: return ResultadoHerramienta.Error(idioma.t(
            "¿A quién le pregunto: Contenido, Datos o Asistente?", "A chi chiedo: Contenuti, Dati o Assistente?",
            "À qui je demande : Contenu, Données ou Assistant ?", "Who should I ask: Content, Data or Assistant?"))
        val pregunta = args.texto("pregunta") ?: return ResultadoHerramienta.Error(idioma.t("¿Qué le pregunto?", "Cosa gli chiedo?",
            "Qu'est-ce que je lui demande ?", "What should I ask?"))
        return conPanel { p, nota ->
            when (val r = agentes.preguntar(agente, pregunta, p)) {
                is ResultadoClaude.Hecho -> ResultadoHerramienta.Ok(nota + r.resumen, ajeno = true)
                ResultadoClaude.SinSesion -> ResultadoHerramienta.Error(idioma.t(
                    "Claude Code no tiene tu sesión. Abre una terminal, escribe claude y entra con tu cuenta.",
                    "Claude Code non ha la tua sessione. Apri un terminale, scrivi claude e accedi con il tuo account.",
                    "Claude Code n'a pas ta session. Ouvre un terminal, écris claude et connecte-toi avec ton compte.",
                    "Claude Code isn't signed in. Open a terminal, type claude and sign in with your account."))
                ResultadoClaude.SinCupo -> ResultadoHerramienta.Error(idioma.t("Se acabó por ahora el cupo de tu plan de Claude. Prueba más tarde.",
                    "Per ora hai finito la quota del tuo piano Claude. Riprova più tardi.",
                    "Le quota de ton offre Claude est épuisé pour l'instant. Réessaie plus tard.",
                    "Your Claude plan's limit is used up for now. Try again later."))
                is ResultadoClaude.Fallo -> ResultadoHerramienta.Error(idioma.t("${agente.nombre(idioma)} no pudo contestar.",
                    "${agente.nombre(idioma)} non ha potuto rispondere.", "${agente.nombre(idioma)} n'a pas pu répondre.",
                    "${agente.nombre(idioma)} couldn't answer.") + " " + r.detalle.take(200))
            }
        }
    }

    /** Trae el panel de Gmail (o la última copia si no hay red) y le pasa a [usar] el aviso de que es de otro día, o "". */
    private suspend fun conPanel(usar: suspend (Panel, String) -> ResultadoHerramienta): ResultadoHerramienta {
        val correo = llavero.leer(GMAIL_CUENTA)
        val clave = llavero.leer(GMAIL_CLAVE)
        if (correo == null || clave == null) return ResultadoHerramienta.Error(idioma.t(
            "Todavía no tengo acceso a tu Gmail. En una terminal corre: fish ~/f-nix/pc/configurar-gmail.fish",
            "Non ho ancora accesso al tuo Gmail. In un terminale esegui: fish ~/f-nix/pc/configurar-gmail.fish",
            "Je n'ai pas encore accès à ton Gmail. Dans un terminal, lance : fish ~/f-nix/pc/configurar-gmail.fish",
            "I don't have access to your Gmail yet. In a terminal run: fish ~/f-nix/pc/configurar-gmail.fish"))
        val panel = withContext(Dispatchers.IO) {
            val texto = try {
                buzon.leer(Cuenta(correo, clave))
            } catch (e: CancellationException) {
                throw e
            } catch (_: ClaveRechazada) {
                return@withContext null to true
            } catch (_: Exception) {
                null
            }
            val nuevo = texto?.let(::leerPanel)
            if (nuevo != null) runCatching { copia.guardar(texto) }
            (nuevo ?: copia.leer()) to false
        }
        if (panel.second) return ResultadoHerramienta.Error(idioma.t(
            "Gmail no aceptó la contraseña de aplicación. Vuelve a correr configurar-gmail.fish.",
            "Gmail non ha accettato la password per le app. Esegui di nuovo configurar-gmail.fish.",
            "Gmail n'a pas accepté le mot de passe d'application. Relance configurar-gmail.fish.",
            "Gmail didn't accept the app password. Run configurar-gmail.fish again."))
        val p = panel.first ?: return ResultadoHerramienta.Error(idioma.t("No pude leer tu panel en Gmail.",
            "Non sono riuscito a leggere il tuo pannello in Gmail.", "Je n'ai pas pu lire ton panneau dans Gmail.",
            "I couldn't read your panel in Gmail."))
        val f = "${p.fecha.dayOfMonth}/${p.fecha.monthValue}"
        val nota = if (p.fecha == hoy()) "" else idioma.t("Ojo, esto es del $f. ", "Attenzione, questo è del $f. ",
            "Attention, ça date du $f. ", "Note, this is from ${p.fecha.month.name.lowercase().replaceFirstChar(Char::uppercase)} ${p.fecha.dayOfMonth}. ")
        return usar(p, nota)
    }
}

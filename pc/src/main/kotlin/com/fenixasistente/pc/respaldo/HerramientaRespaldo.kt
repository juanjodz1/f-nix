package com.fenixasistente.pc.respaldo

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.Atajo
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.porIdioma
import com.fenixasistente.pc.herramientas.normalizarOrden
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** El nombre de Fénix, tal como lo suele oír Whisper, con su coma o dos puntos. */
private val LLAMADA = Regex("^\\s*(?:f[eé]nix|phoenix|f[eé]lix|feliz)(?=[\\s,:;.!]|$)[\\s,:;.!]*", RegexOption.IGNORE_CASE)

private val COPIAR = mapOf(
    Idioma.ES to "(?:(?:haz|has|hazme|haga) (?:una |un )?(?:copia de seguridad|copia|respaldo) de (?:mis |tus |los )?recuerdos" +
        "|(?:haz|has|hazme|haga) un respaldo|respalda (?:mis |tus |los )?recuerdos)",
    Idioma.IT to "fai (?:un |una )?(?:backup|copia) (?:dei |di )?(?:miei |tuoi )?ricordi",
    Idioma.FR to "(?:fais (?:une )?(?:sauvegarde|copie) de (?:mes |tes )?souvenirs|sauvegarde (?:mes |tes )?souvenirs)",
    Idioma.EN to "(?:back ?up (?:my |your )?memories|make a (?:backup|copy) of (?:my |your )?memories)",
)
private val DESHACER = mapOf(
    Idioma.ES to "(?:deshaz|deshacer|revierte|anula) la recuperacion(?: de (?:mis |los )?recuerdos)?",
    Idioma.IT to "annulla il ripristino(?: dei (?:miei )?ricordi)?",
    Idioma.FR to "annule la restauration(?: de (?:mes )?souvenirs)?",
    Idioma.EN to "undo the restore(?: of my memories)?",
)
/** El grupo 1 es lo que va después de «recuerdos»: la fecha, si la hay. */
private val RECUPERAR = mapOf(
    Idioma.ES to "(?:recupera|recuperame|restaura) (?:mis|tus|los) recuerdos",
    Idioma.IT to "(?:recupera|ripristina) (?:i )?(?:miei |tuoi )?ricordi",
    Idioma.FR to "(?:restaure|recupere) (?:mes|tes|les) souvenirs",
    Idioma.EN to "(?:restore|recover) (?:my|your) memories",
)
private val POR_FAVOR = mapOf(
    Idioma.ES to "por favor", Idioma.IT to "per favore", Idioma.FR to "(?:s il te plait|stp)", Idioma.EN to "please",
)

private fun orden(cuerpo: Map<Idioma, String>, cola: String = "") =
    cuerpo.mapValues { (i, c) -> Regex("^$c$cola(?: ${POR_FAVOR.getValue(i)})?$") }

private val ORDEN_COPIAR = orden(COPIAR)
private val ORDEN_DESHACER = orden(DESHACER)
private val ORDEN_RECUPERAR = orden(RECUPERAR, "(?: (.+?))??")

/** «ayer», «de anteayer»… ya sin la preposición → cuántos días atrás. */
private val DIAS_ATRAS = mapOf(
    Idioma.ES to mapOf("hoy" to 0L, "ayer" to 1L, "anteayer" to 2L, "antier" to 2L, "antes de ayer" to 2L),
    Idioma.IT to mapOf("oggi" to 0L, "ieri" to 1L, "l altro ieri" to 2L, "altro ieri" to 2L, "avantieri" to 2L, "ierlaltro" to 2L),
    Idioma.FR to mapOf("aujourd hui" to 0L, "hier" to 1L, "avant hier" to 2L),
    Idioma.EN to mapOf("today" to 0L, "yesterday" to 1L, "the day before yesterday" to 2L),
)
private val PREPOSICION = mapOf(
    Idioma.ES to Regex("^(?:de|del|desde) "),
    Idioma.IT to Regex("^(?:di|del|dell|da|dall) "),
    Idioma.FR to Regex("^(?:de|du|d) "),
    Idioma.EN to Regex("^(?:from|of) "),
)
/** «el 20 de diciembre», «on December 20»: el modelo a veces lo deja. */
private val ARTICULO = Regex("^(?:el|il|le|on) ")
private val MESES: Map<Idioma, Map<String, Month>> = Idioma.entries.associateWith { i ->
    Month.entries.associateBy { simplificar(it.getDisplayName(TextStyle.FULL, i.locale)) }
}
private const val NUMERO = """(\d{1,2}(?:st|nd|rd|th|er)?|primero|primo|premier|first)"""

/** «20 de diciembre», «20 dicembre», «december 20th» → la última vez que fue ese día (hoy o antes); null si no existe. */
private fun diaDelMes(resto: String, idioma: Idioma, hoy: LocalDate): LocalDate? {
    val diaMes = Regex("^(?:the )?$NUMERO (?:de |of )?([a-z]+)$").matchEntire(resto)?.destructured
    val (numero, mes) = if (diaMes != null) {
        diaMes.component1() to diaMes.component2()
    } else {
        val m = Regex("^([a-z]+) (?:the )?$NUMERO$").matchEntire(resto) ?: return null
        m.groupValues[2] to m.groupValues[1]
    }
    val dia = numero.takeWhile { it.isDigit() }.toIntOrNull() ?: 1
    val cual = MESES.getValue(idioma)[mes] ?: return null
    return try {
        val esteAno = LocalDate.of(hoy.year, cual, dia)
        if (esteAno > hoy) LocalDate.of(hoy.year - 1, cual, dia) else esteAno
    } catch (e: DateTimeException) {
        null
    }
}

private fun fechaDicha(dicho: String, idioma: Idioma, hoy: LocalDate): LocalDate? {
    val resto = dicho.replaceFirst(PREPOSICION.getValue(idioma), "")
    return DIAS_ATRAS.getValue(idioma)[resto]?.let(hoy::minusDays) ?: diaDelMes(resto, idioma, hoy)
}

private fun accion(a: String, fecha: LocalDate? = null) = JsonObject(
    buildMap {
        put("accion", JsonPrimitive(a))
        if (fecha != null) put("fecha", JsonPrimitive(fecha.toString()))
    },
)

private fun atajoRespaldo(t: String, idioma: Idioma, hoy: LocalDate): JsonObject? {
    if ('?' in t) return null
    val n = normalizarOrden(t.replaceFirst(LLAMADA, ""))
    if (ORDEN_COPIAR.getValue(idioma).matches(n)) return accion("copiar")
    if (ORDEN_DESHACER.getValue(idioma).matches(n)) return accion("deshacer")
    val m = ORDEN_RECUPERAR.getValue(idioma).matchEntire(n) ?: return null
    val dicho = m.groupValues[1]
    if (dicho.isEmpty()) return accion("recuperar")
    // Una fecha que no se entiende no puede acabar recuperando la última copia: que decida el modelo.
    return fechaDicha(dicho, idioma, hoy)?.let { accion("recuperar", it) }
}

/**
 * «Fénix, haz una copia de mis recuerdos» → `{"accion":"copiar"}`; «recupera mis recuerdos de ayer» →
 * `{"accion":"recuperar","fecha":"2026-12-21"}`; «deshaz la recuperación» → `{"accion":"deshacer"}`.
 * Preguntas, otras frases o una fecha que no se entiende → null.
 */
fun atajoRespaldo(texto: String, idiomas: Set<Idioma>, hoy: LocalDate = LocalDate.now()): Atajo? =
    coincidir(texto, idiomas, porIdioma { t, i -> atajoRespaldo(t, i, hoy) })?.let { (args, i) -> Atajo(args, i) }

/** Copiar, recuperar y deshacer la recuperación de los recuerdos, por voz. */
class HerramientaRespaldo(
    private val respaldador: Respaldador,
    private val idioma: IdiomaActual,
    private val reiniciar: () -> Unit,
    private val hoy: () -> LocalDate = { LocalDate.now() },
    /** Se llama justo antes de restaurar: desde ahí Fénix no debe escribir el estado viejo. */
    private val alRestaurar: () -> Unit = {},
) : Herramienta {
    override val nombre = "respaldo"
    override val descripcion = "Copia de seguridad de los recuerdos y notas de Fénix: accion \"copiar\" la hace ya, " +
        "\"recuperar\" vuelve a la copia de una fecha y \"deshacer\" quita la última recuperación."
    override val parametros = mapOf(
        "accion" to "copiar, recuperar o deshacer",
        "fecha" to "de cuándo recuperar: AAAA-MM-DD, hoy, ayer o anteayer; vacío = la más reciente",
    )
    override val opcionales = setOf("fecha")
    override val ejemplos = listOf(
        "Guarda una copia de lo que sabes" to """{"accion": "copiar"}""",
        "Quiero mis notas como estaban ayer" to """{"accion": "recuperar", "fecha": "ayer"}""",
    )

    override fun atajoEn(texto: String, idiomas: Set<Idioma>): Atajo? = atajoRespaldo(texto, idiomas, hoy())

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta = when (args.texto("accion")?.lowercase()) {
        "copiar" -> ResultadoHerramienta.Ok(respaldador.copiarAhora())
        "recuperar" -> recuperar(args.texto("fecha"))
        "deshacer" -> deshacer()
        else -> ResultadoHerramienta.Error(
            idioma.t(
                "Puedo copiar tus recuerdos, recuperarlos o deshacer la última recuperación.",
                "Posso copiare i tuoi ricordi, recuperarli o annullare l'ultimo ripristino.",
                "Je peux copier tes souvenirs, les récupérer ou annuler la dernière restauration.",
                "I can back up your memories, restore them or undo the last restore.",
            ),
        )
    }

    private suspend fun recuperar(dicha: String?): ResultadoHerramienta {
        respaldador.avisoVaultEsCasa()?.let { return ResultadoHerramienta.Ok(it) }
        val pedida = dicha?.let {
            leerFecha(it) ?: return ResultadoHerramienta.Error(
                idioma.t(
                    "No entendí de qué fecha.",
                    "Non ho capito di quale data.",
                    "Je n'ai pas compris de quelle date.",
                    "I didn't understand which date.",
                ),
            )
        }
        val copia = withContext(Dispatchers.IO) {
            if (pedida == null) respaldador.copias().firstOrNull() else respaldador.copiaPara(pedida)
        } ?: return ResultadoHerramienta.Ok(
            idioma.t(
                "No tengo ninguna copia de esa fecha ni de antes.",
                "Non ho nessuna copia di quella data o precedente.",
                "Je n'ai aucune copie de cette date ni d'avant.",
                "I don't have any copy from that date or earlier.",
            ),
        )
        val f = copia.fecha
        val pregunta = idioma.t(
            "¿Recupero tus recuerdos ${del(f)}? Reemplaza tus notas de ahora; antes guardo una copia.",
            "Recupero i tuoi ricordi ${del(f)}? Sostituisce le note di adesso; prima salvo una copia.",
            "Je récupère tes souvenirs ${del(f)} ? Cela remplace tes notes actuelles ; avant, j'enregistre une copie.",
            "Should I restore your memories ${del(f)}? It replaces your current notes; I'll save a copy first.",
        )
        val lectura = if (pedida == null || pedida == f) pregunta else idioma.t(
            "No tengo copia ${del(pedida)}; la más cercana es ${del(f)}. ",
            "Non ho una copia ${del(pedida)}; la più vicina è ${del(f)}. ",
            "Je n'ai pas de copie ${del(pedida)} ; la plus proche est celle ${del(f)}. ",
            "I don't have a copy ${del(pedida)}; the closest one is ${del(f)}. ",
        ) + pregunta
        val resumen = idioma.t(
            "Recuperar tus recuerdos ${del(f)}",
            "Recuperare i tuoi ricordi ${del(f)}",
            "Récupérer tes souvenirs ${del(f)}",
            "Restore your memories ${del(f)}",
        )
        return ResultadoHerramienta.Confirmar(
            AccionPendiente(resumen, lectura) {
                restaurarYReiniciar({ respaldador.recuperar(copia) }) {
                    idioma.t(
                        "Recuperé tus recuerdos ${del(f)}. Me reinicio para cargarlos.",
                        "Ho recuperato i tuoi ricordi ${del(f)}. Mi riavvio per caricarli.",
                        "J'ai récupéré tes souvenirs ${del(f)}. Je redémarre pour les charger.",
                        "I restored your memories ${del(f)}. I'm restarting to load them.",
                    )
                }
            },
        )
    }

    private suspend fun deshacer(): ResultadoHerramienta {
        respaldador.avisoVaultEsCasa()?.let { return ResultadoHerramienta.Ok(it) }
        val previa = withContext(Dispatchers.IO) { respaldador.ultimaPrevia() }
            ?: return ResultadoHerramienta.Ok(
                idioma.t(
                    "No hay ninguna recuperación que deshacer.",
                    "Non c'è nessun ripristino da annullare.",
                    "Il n'y a aucune restauration à annuler.",
                    "There's no restore to undo.",
                ),
            )
        return ResultadoHerramienta.Confirmar(
            AccionPendiente(
                idioma.t(
                    "Deshacer la última recuperación",
                    "Annullare l'ultimo ripristino",
                    "Annuler la dernière restauration",
                    "Undo the last restore",
                ),
                idioma.t(
                    "¿Deshago la última recuperación? Vuelvo tus notas a como estaban antes.",
                    "Annullo l'ultimo ripristino? Riporto le note com'erano prima.",
                    "J'annule la dernière restauration ? Je remets tes notes comme avant.",
                    "Should I undo the last restore? I'll put your notes back the way they were.",
                ),
            ) {
                restaurarYReiniciar({ respaldador.recuperarPrevia(previa) }) {
                    idioma.t(
                        "Deshice la última recuperación. Me reinicio para cargar tus notas.",
                        "Ho annullato l'ultimo ripristino. Mi riavvio per caricare le tue note.",
                        "J'ai annulé la dernière restauration. Je redémarre pour charger tes notes.",
                        "I undid the last restore. I'm restarting to load your notes.",
                    )
                }
            },
        )
    }

    /**
     * No se puede cancelar: Super+F o el micrófono cortan el turno, y las notas quedarían a medias y sin
     * reinicio. La frase nunca lleva el mensaje de la excepción (ya va al registro).
     *
     * Tras [alRestaurar] Fénix ya no guarda nada, así que se reinicia siempre, también si la
     * recuperación falló sin tocar nada: es la forma más simple de volver a un estado coherente.
     */
    private suspend fun restaurarYReiniciar(restaurar: suspend () -> Unit, hecho: () -> String): String =
        withContext(NonCancellable) {
            // Los ajustes pueden haber cambiado entre la pregunta y el «sí».
            respaldador.avisoVaultEsCasa()?.let { return@withContext it }
            alRestaurar()
            val frase = try {
                restaurar()
                hecho()
            } catch (e: RecuperacionFallida) {
                conReinicio(respaldador.fraseFalloRecuperar())
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                System.err.println("Respaldo: $e")
                conReinicio(respaldador.fraseSinCambios())
            } catch (e: RuntimeException) {
                System.err.println("Respaldo: $e")
                conReinicio(respaldador.fraseSinCambios())
            }
            // Fuera del try de arriba: que falle el reinicio no cambia lo que pasó con los recuerdos.
            runCatching { reiniciar() }.onFailure { System.err.println("Respaldo: no pude reiniciar: $it") }
            frase
        }

    /** Tras un fallo Fénix se reinicia igual: que no parezca que se cerró solo. */
    private fun conReinicio(frase: String) =
        frase + " " + idioma.t("Me reinicio.", "Mi riavvio.", "Je redémarre.", "I'm restarting.")

    /** La fecha que da el modelo: AAAA-MM-DD o, en cualquiera de los idiomas, como en el atajo. */
    private fun leerFecha(t: String): LocalDate? {
        try {
            return LocalDate.parse(t.trim())
        } catch (e: DateTimeException) {
            // No es ISO.
        }
        val dicho = normalizarOrden(t).replaceFirst(ARTICULO, "")
        return Idioma.entries.firstNotNullOfOrNull { fechaDicha(dicho, it, hoy()) }
    }

    /** «del 20 de diciembre», «dell'8 dicembre», «du 1er janvier», «from December 20»; con el año si no es este. */
    private fun del(f: LocalDate): String {
        val i = idioma.valor
        val otroAno = f.year != hoy().year
        val patron = when (i) {
            Idioma.ES -> if (otroAno) "d 'de' MMMM 'de' yyyy" else "d 'de' MMMM"
            Idioma.IT, Idioma.FR -> if (otroAno) "d MMMM yyyy" else "d MMMM"
            Idioma.EN -> if (otroAno) "MMMM d, yyyy" else "MMMM d"
        }
        val fecha = f.format(DateTimeFormatter.ofPattern(patron, i.locale))
        return when (i) {
            Idioma.ES -> "del $fecha"
            Idioma.IT -> if (f.dayOfMonth == 8 || f.dayOfMonth == 11) "dell'$fecha" else "del $fecha"
            Idioma.FR -> "du " + if (f.dayOfMonth == 1) fecha.replaceFirst("1", "1er") else fecha
            Idioma.EN -> "from $fecha"
        }
    }
}

package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.app.datos.RecordatorioDao
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.app.idioma.coincidir
import com.fenixasistente.app.idioma.elegir
import com.fenixasistente.app.idioma.porIdioma
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonObject

private val HORA = Regex("""^(\d{1,2})(?:[:.](\d{2}))?\s*(a\.?\s?m\.?|p\.?\s?m\.?)?$""")

/** «17:30», «9:00 am», «3 pm» → hora del día; otra cosa → null. */
fun leerHora(hora: String): LocalTime? {
    val m = HORA.matchEntire(hora.trim().lowercase()) ?: return null
    var h = m.groupValues[1].toInt()
    val min = m.groupValues[2].ifEmpty { "0" }.toInt()
    val sufijo = m.groupValues[3].filter { it.isLetter() }
    if (min > 59) return null
    when (sufijo) {
        "am" -> { if (h !in 1..12) return null; if (h == 12) h = 0 }
        "pm" -> { if (h !in 1..12) return null; if (h != 12) h += 12 }
        else -> if (h > 23) return null
    }
    return LocalTime.of(h, min)
}

/** Los días de la semana (de lunes a domingo) en los cuatro idiomas, sin tildes. */
private val DIAS_SEMANA = listOf(
    listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo"),
    listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"),
    listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"),
    listOf("lunedi", "martedi", "mercoledi", "giovedi", "venerdi", "sabato", "domenica"),
)
private val HOY = setOf("hoy", "today", "aujourd hui", "oggi")
private val MANANA = setOf("manana", "tomorrow", "demain", "domani")
private val PASADO_MANANA = setOf("pasado manana", "day after tomorrow", "the day after tomorrow", "apres demain", "dopodomani")

/** «mañana» → 1, «pasado mañana» → 2, «viernes» → días hasta el próximo viernes (0 si es hoy), «hoy» → 0; otra cosa → null. */
private fun diasHasta(dia: String, ahora: LocalDateTime): Int? {
    val d = simplificar(dia).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("el ").removePrefix("este ").removePrefix("on ").removePrefix("this ").removePrefix("next ").trim()
    return when (d) {
        in HOY -> 0
        in MANANA -> 1
        in PASADO_MANANA -> 2
        else -> DIAS_SEMANA.firstNotNullOfOrNull { l -> l.indexOf(d).takeIf { it >= 0 } }
            ?.let { (it - (ahora.dayOfWeek.value - 1) + 7) % 7 }
    }
}

/**
 * Cuándo debe sonar: dentro de [minutos] (decimal positivo) o a la [hora] indicada, opcionalmente en otro [dia]
 * («mañana», «pasado mañana», «viernes»). Si el momento ya pasó (o es justo ahora): sin día o «hoy» → mañana; con
 * día de la semana → la semana siguiente. Sin datos válidos → null.
 */
fun calcularMomento(minutos: String?, hora: String?, ahora: LocalDateTime, dia: String? = null): LocalDateTime? {
    minutos?.trim()?.replace(',', '.')?.toDoubleOrNull()?.let { m ->
        return if (m > 0 && m <= 60 * 24 * 7) ahora.plusSeconds((m * 60).roundToLong()) else null
    }
    val h = hora?.let(::leerHora) ?: return null
    val sumar = if (dia.isNullOrBlank()) 0 else diasHasta(dia, ahora) ?: return null
    val momento = ahora.toLocalDate().plusDays(sumar.toLong()).atTime(h)
    if (momento.isAfter(ahora)) return momento
    return if (sumar == 0 && dia != null && simplificar(dia).replace(Regex("[^a-z ]"), " ").trim() !in HOY) momento.plusDays(7) else momento.plusDays(1)
}

/** «las 3:10 de la tarde», «mañana a las 9:00 de la mañana», «la 1:30 de la tarde». */
fun horaEnVoz(momento: LocalDateTime, ahora: LocalDateTime): String {
    val h = momento.hour
    val h12 = if (h % 12 == 0) 12 else h % 12
    val franja = when (h) {
        in 0..5 -> "de la madrugada"
        in 6..11 -> "de la mañana"
        12 -> "del mediodía"
        in 13..18 -> "de la tarde"
        else -> "de la noche"
    }
    val reloj = "${if (h12 == 1) "la" else "las"} $h12:${"%02d".format(momento.minute)} $franja"
    val dias = java.time.temporal.ChronoUnit.DAYS.between(ahora.toLocalDate(), momento.toLocalDate())
    return when (dias) {
        0L -> reloj
        1L -> "mañana a $reloj"
        else -> "el ${momento.dayOfMonth} de ${MESES[momento.monthValue - 1]} a $reloj"
    }
}

/**
 * Para «te lo recuerdo …»: «a las 3:10 de la tarde», «mañana a las 9:00…». En los otros idiomas, con su forma de
 * decir la hora: «at 3:10 PM», «demain à 15 h 10», «il 20 dicembre alle 9:05».
 */
fun cuandoEnVoz(momento: LocalDateTime, ahora: LocalDateTime, idioma: Idioma = Idioma.ES): String {
    if (idioma == Idioma.ES) return horaEnVoz(momento, ahora).let { if (it.startsWith("la")) "a $it" else it }
    val h = momento.hour
    val mm = "%02d".format(momento.minute)
    val reloj = when (idioma) {
        Idioma.EN -> "${if (h % 12 == 0) 12 else h % 12}:$mm ${if (h < 12) "AM" else "PM"}"
        Idioma.FR -> "$h h $mm"
        else -> "$h:$mm"
    }
    val a = when (idioma) {
        Idioma.EN -> "at $reloj"
        Idioma.FR -> "à $reloj"
        else -> if (h == 1) "all'$reloj" else "alle $reloj"
    }
    val fecha = { java.time.format.DateTimeFormatter.ofPattern(if (idioma == Idioma.EN) "MMMM d" else "d MMMM", idioma.locale).format(momento) }
    return when (java.time.temporal.ChronoUnit.DAYS.between(ahora.toLocalDate(), momento.toLocalDate())) {
        0L -> a
        1L -> idioma.elegir("", "domani $a", "demain $a", "tomorrow $a")
        else -> idioma.elegir("", "il ${fecha()} $a", "le ${fecha()} $a", "on ${fecha()} $a")
    }
}

private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
    "octubre", "noviembre", "diciembre")

private val VER_RECORDATORIOS = mapOf(
    Idioma.ES to Regex("""^(?:fenix,? )?(?:que|cuales son|cuales|cuando|dime|leeme|lee|muestrame|ver)\b.*\brecordatorios?\b.*$"""),
    Idioma.EN to Regex("""^(?:fenix )?(?:what|which|when|tell me|read|show me|show|list)\b.*\breminders?\b.*$"""),
    Idioma.FR to Regex("""^(?:fenix )?(?:quels|quelles|quel|quand|dis moi|lis moi|lis|montre moi|montre)\b.*\brappels?\b.*$"""),
    Idioma.IT to Regex("""^(?:fenix )?(?:quali|che|quando|dimmi|leggimi|leggi|mostrami)\b.*\bpromemoria\b.*$"""),
)

/** «¿Qué recordatorios tengo?», «léeme mis recordatorios» → true (en el idioma [idioma]). */
fun esVerRecordatorios(t: String, idioma: Idioma = Idioma.ES): Boolean {
    if (idioma == Idioma.ES) {
        val plano = simplificar(t).replace(Regex("[¿?¡!.]"), "").trim()
        return VER_RECORDATORIOS.getValue(idioma).matches(plano) && !plano.startsWith("recuerdame")
    }
    val plano = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    return VER_RECORDATORIOS.getValue(idioma).matches(plano)
}

private val ATAJO_VER = porIdioma { t, i -> if (esVerRecordatorios(t, i)) true else null }

/** Programa el aviso en Android. Devuelve true si quedó a la hora exacta; false si puede llegar unos minutos tarde. */
fun interface Programador {
    fun programar(r: Recordatorio): Boolean
}

private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

class HerramientaRecordatorio(
    private val dao: RecordatorioDao,
    private val programador: Programador,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val ahora: () -> LocalDateTime = LocalDateTime::now,
) : Herramienta {
    override val nombre = "recordatorio"
    override val descripcion = "Crea un recordatorio: Fénix avisa con una notificación y en voz alta. Usa minutos " +
        "(dentro de cuánto) u hora (a qué hora, HH:mm de 24 horas) y, si no es hoy, dia (mañana o el día de la semana)."
    override val parametros = mapOf(
        "mensaje" to "qué recordar", "minutos" to "dentro de cuántos minutos", "hora" to "a qué hora, HH:mm",
        "dia" to "mañana, pasado mañana o día de la semana",
    )
    override val opcionales = setOf("minutos", "hora", "dia")
    override val ejemplos = listOf(
        "Recuérdame en 10 minutos sacar la ropa" to """{"mensaje": "sacar la ropa", "minutos": "10"}""",
        "Recuérdame mañana a las 5 de la tarde llamar a mamá" to """{"mensaje": "llamar a mamá", "hora": "17:00", "dia": "mañana"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val mensaje = args.texto("mensaje")?.trimEnd('.') ?: return ResultadoHerramienta.Error(idioma.t(
            "¿Qué quieres que te recuerde?", "Cosa vuoi che ti ricordi?", "Qu'est-ce que tu veux que je te rappelle ?",
            "What do you want me to remind you about?"))
        val ya = ahora()
        val cuando = calcularMomento(args.texto("minutos"), args.texto("hora"), ya, args.texto("dia"))
            ?: return ResultadoHerramienta.Error(idioma.t(
                "¿Para cuándo? Dime en cuántos minutos, o qué día y a qué hora.",
                "Per quando? Dimmi tra quanti minuti, o che giorno e a che ora.",
                "Pour quand ? Dis-moi dans combien de minutes, ou quel jour et à quelle heure.",
                "For when? Tell me in how many minutes, or what day and time."))
        val r = Recordatorio(mensaje = mensaje, cuando = cuando.millis())
        val guardado = r.copy(id = dao.insertar(r))
        val exacto = programador.programar(guardado)
        val aviso = if (exacto) "" else " " + idioma.t(
            "Puede sonar unos minutos tarde. Para que sea exacto: Ajustes de Android, Apps, Fénix, Alarmas y recordatorios.",
            "Potrebbe suonare qualche minuto in ritardo. Per renderlo esatto: Impostazioni di Android, App, Fénix, Sveglie e promemoria.",
            "Il peut sonner quelques minutes en retard. Pour qu'il soit exact : Paramètres d'Android, Applis, Fénix, Alarmes et rappels.",
            "It may go off a few minutes late. To make it exact: Android Settings, Apps, Fénix, Alarms and reminders.")
        val cuandoDicho = cuandoEnVoz(cuando, ya, idioma.valor)
        return ResultadoHerramienta.Ok(idioma.t("Te lo recuerdo $cuandoDicho.", "Te lo ricorderò $cuandoDicho.",
            "Je te le rappellerai $cuandoDicho.", "I'll remind you $cuandoDicho.") + aviso)
    }
}

class HerramientaVerRecordatorios(
    private val dao: RecordatorioDao,
    private val idioma: IdiomaActual = IdiomaActual(),
    private val ahora: () -> LocalDateTime = LocalDateTime::now,
) : Herramienta {
    override val nombre = "ver_recordatorios"
    override val descripcion = "Dice los recordatorios pendientes."
    override val ejemplos = listOf("¿Qué recordatorios tengo?" to "{}")
    override fun atajo(texto: String) = atajoEn(texto, setOf(Idioma.ES))?.args
    override fun atajoEn(texto: String, idiomas: Set<Idioma>) =
        coincidir(texto, idiomas, ATAJO_VER)?.let { (_, i) -> Atajo(JsonObject(emptyMap()), i) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val ya = ahora()
        val ahoraMs = ya.millis()
        val pendientes = dao.pendientes().filter { it.cuando > ahoraMs }.take(5)
        if (pendientes.isEmpty()) {
            return ResultadoHerramienta.Ok(idioma.t("No tienes recordatorios pendientes.", "Non hai promemoria in sospeso.",
                "Tu n'as pas de rappels en attente.", "You don't have any pending reminders."))
        }
        return ResultadoHerramienta.Ok(pendientes.joinToString("\n") { r ->
            val cuando = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(r.cuando), ZoneId.systemDefault())
            "${r.mensaje}, ${cuandoEnVoz(cuando, ya, idioma.valor)}."
        })
    }
}

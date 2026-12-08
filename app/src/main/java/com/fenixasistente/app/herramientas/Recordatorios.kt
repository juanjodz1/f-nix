package com.fenixasistente.app.herramientas

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import com.fenixasistente.app.datos.Recordatorio
import com.fenixasistente.app.datos.RecordatorioDao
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

/**
 * Cuándo debe sonar: dentro de [minutos] (decimal positivo) o a la [hora] indicada. Si esa hora ya pasó hoy (o es
 * justo ahora), es mañana. Sin datos válidos → null.
 */
fun calcularMomento(minutos: String?, hora: String?, ahora: LocalDateTime): LocalDateTime? {
    minutos?.trim()?.replace(',', '.')?.toDoubleOrNull()?.let { m ->
        return if (m > 0 && m <= 60 * 24 * 7) ahora.plusSeconds((m * 60).roundToLong()) else null
    }
    val h = hora?.let(::leerHora) ?: return null
    val hoy = ahora.toLocalDate().atTime(h)
    return if (hoy.isAfter(ahora)) hoy else hoy.plusDays(1)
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

/** Para «te lo recuerdo …»: «a las 3:10 de la tarde», «mañana a las 9:00…». */
fun cuandoEnVoz(momento: LocalDateTime, ahora: LocalDateTime): String =
    horaEnVoz(momento, ahora).let { if (it.startsWith("la")) "a $it" else it }

private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
    "octubre", "noviembre", "diciembre")

private val VER_RECORDATORIOS = Regex("""^(?:fenix,? )?(?:que|cuales son|cuales|cuando|dime|leeme|lee|muestrame|ver)\b.*\brecordatorios?\b.*$""")

/** «¿Qué recordatorios tengo?», «léeme mis recordatorios» → true. */
fun esVerRecordatorios(t: String): Boolean {
    val plano = simplificar(t).replace(Regex("[¿?¡!.]"), "").trim()
    return VER_RECORDATORIOS.matches(plano) && !plano.startsWith("recuerdame")
}

/** Programa el aviso en Android. Devuelve true si quedó a la hora exacta; false si puede llegar unos minutos tarde. */
fun interface Programador {
    fun programar(r: Recordatorio): Boolean
}

private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

class HerramientaRecordatorio(
    private val dao: RecordatorioDao,
    private val programador: Programador,
    private val ahora: () -> LocalDateTime = LocalDateTime::now,
) : Herramienta {
    override val nombre = "recordatorio"
    override val descripcion = "Crea un recordatorio: Fénix avisa con una notificación y en voz alta. Usa minutos " +
        "(dentro de cuánto) u hora (a qué hora, HH:mm de 24 horas)."
    override val parametros = mapOf("mensaje" to "qué recordar", "minutos" to "dentro de cuántos minutos", "hora" to "a qué hora, HH:mm")
    override val opcionales = setOf("minutos", "hora")
    override val ejemplos = listOf(
        "Recuérdame en 10 minutos sacar la ropa" to """{"mensaje": "sacar la ropa", "minutos": "10"}""",
        "Recuérdame a las 5 de la tarde llamar a mamá" to """{"mensaje": "llamar a mamá", "hora": "17:00"}""",
    )

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val mensaje = args.texto("mensaje")?.trimEnd('.') ?: return ResultadoHerramienta.Error("¿Qué quieres que te recuerde?")
        val ya = ahora()
        val cuando = calcularMomento(args.texto("minutos"), args.texto("hora"), ya)
            ?: return ResultadoHerramienta.Error("¿Para cuándo? Dime en cuántos minutos o a qué hora.")
        val r = Recordatorio(mensaje = mensaje, cuando = cuando.millis())
        val guardado = r.copy(id = dao.insertar(r))
        val exacto = programador.programar(guardado)
        val aviso = if (exacto) "" else " Puede sonar unos minutos tarde: para que sea exacto, permite las alarmas de Fénix en la pantalla que te abrí."
        return ResultadoHerramienta.Ok("Te lo recuerdo ${cuandoEnVoz(cuando, ya)}.$aviso")
    }
}

class HerramientaVerRecordatorios(
    private val dao: RecordatorioDao,
    private val ahora: () -> LocalDateTime = LocalDateTime::now,
) : Herramienta {
    override val nombre = "ver_recordatorios"
    override val descripcion = "Dice los recordatorios pendientes."
    override val ejemplos = listOf("¿Qué recordatorios tengo?" to "{}")
    override fun atajo(texto: String) = if (esVerRecordatorios(texto)) JsonObject(emptyMap()) else null

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val ya = ahora()
        val ahoraMs = ya.millis()
        val pendientes = dao.pendientes().filter { it.cuando > ahoraMs }.take(5)
        if (pendientes.isEmpty()) return ResultadoHerramienta.Ok("No tienes recordatorios pendientes.")
        return ResultadoHerramienta.Ok(pendientes.joinToString("\n") { r ->
            val cuando = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(r.cuando), ZoneId.systemDefault())
            "${r.mensaje}, ${cuandoEnVoz(cuando, ya)}."
        })
    }
}

/** Pone una alarma en la app Reloj del teléfono (sin abrirla). */
class HerramientaAlarma(private val context: Context, private val ahora: () -> LocalDateTime = LocalDateTime::now) : Herramienta {
    override val nombre = "alarma"
    override val descripcion = "Pone una alarma en el reloj del teléfono (para despertarse)."
    override val parametros = mapOf("hora" to "a qué hora, HH:mm de 24 horas", "etiqueta" to "nombre de la alarma")
    override val opcionales = setOf("etiqueta")
    override val ejemplos = listOf("Pon una alarma a las 6 y media de la mañana" to """{"hora": "06:30"}""")

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val ya = ahora()
        val cuando = calcularMomento(null, args.texto("hora"), ya)
            ?: return ResultadoHerramienta.Error("¿A qué hora pongo la alarma?")
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, cuando.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, cuando.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        args.texto("etiqueta")?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        return try {
            context.startActivity(intent)
            ResultadoHerramienta.Ok("Alarma puesta para ${horaEnVoz(cuando, ya)}.")
        } catch (_: ActivityNotFoundException) {
            ResultadoHerramienta.Error("No encontré una app de reloj para poner la alarma.")
        } catch (e: SecurityException) {
            ResultadoHerramienta.Error("Android no me dejó poner la alarma.")
        }
    }
}

/** Programa los recordatorios con AlarmManager; sin permiso de alarmas exactas usa una ventana de 10 minutos. */
class ProgramadorAndroid(private val context: Context) : Programador {
    private val alarmas = context.getSystemService(AlarmManager::class.java)

    override fun programar(r: Recordatorio): Boolean {
        val exacto = programarSinPedir(r)
        if (!exacto && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { Log.w("Fenix", "No pude abrir el permiso de alarmas exactas", it) }
        return exacto
    }

    /** Tras reiniciar: vuelve a programar los pendientes; los que vencieron con el teléfono apagado suenan ya. */
    suspend fun reprogramar(dao: RecordatorioDao) {
        val ya = System.currentTimeMillis()
        dao.pendientes().forEach { r -> programarSinPedir(if (r.cuando > ya) r else r.copy(cuando = ya + 5_000)) }
    }

    private fun programarSinPedir(r: Recordatorio): Boolean {
        val pi = PendingIntent.getBroadcast(
            context, r.id.toInt(),
            Intent(context, ReceptorRecordatorio::class.java).putExtra(ReceptorRecordatorio.EXTRA_ID, r.id)
                .putExtra(ReceptorRecordatorio.EXTRA_MENSAJE, r.mensaje),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmas.canScheduleExactAlarms()) {
            alarmas.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.cuando, pi); true
        } else {
            alarmas.setWindow(AlarmManager.RTC_WAKEUP, r.cuando, 10 * 60_000L, pi); false
        }
    }
}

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
/**
 * @param puedeAbrirPantalla true si Fénix está a la vista y desbloqueado: solo entonces Android deja abrir la
 * pantalla del permiso de alarmas exactas (y se abre una sola vez por sesión, para no interrumpir cada recordatorio).
 */
class ProgramadorAndroid(
    private val context: Context,
    private val puedeAbrirPantalla: () -> Boolean = { false },
) : Programador {
    private val alarmas = context.getSystemService(AlarmManager::class.java)

    override fun programar(r: Recordatorio): Boolean {
        val exacto = programarSinPedir(r)
        if (!exacto && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && puedeAbrirPantalla() && !yaPedido) runCatching {
            yaPedido = true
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
            // Inexacta pero también en reposo (Doze): setWindow podía esperar más de una hora con la pantalla apagada.
            alarmas.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.cuando, pi); false
        }
    }

    private companion object {
        @Volatile var yaPedido = false
    }
}

package com.fenixasistente.app.herramientas

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.fenixasistente.app.FenixApp
import com.fenixasistente.app.MainActivity
import com.fenixasistente.app.R
import com.fenixasistente.app.activacion.Avisos
import com.fenixasistente.app.activacion.esLlamada
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Decir el recordatorio en voz alta solo con el timbre normal, sin «No molestar» y fuera de llamadas: en silencio
 * o de noche basta la notificación (y no se lee en voz alta un texto privado).
 */
fun debeHablarRecordatorio(modoAudio: Int, modoTimbre: Int, filtro: Int): Boolean =
    !esLlamada(modoAudio) && modoTimbre == AudioManager.RINGER_MODE_NORMAL &&
        (filtro == NotificationManager.INTERRUPTION_FILTER_ALL || filtro == NotificationManager.INTERRUPTION_FILTER_UNKNOWN)

/** Suena un recordatorio: notificación «Fénix: ‹mensaje›» y lo dice en voz alta (con el timbre normal, sin «No molestar» ni llamada). */
class ReceptorRecordatorio : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val mensaje = intent.getStringExtra(EXTRA_MENSAJE) ?: return
        val app = context.applicationContext as FenixApp
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (id >= 0) app.baseDatos.recordatorios().marcarHecho(id)
                avisar(context, id, mensaje)
                val audio = context.getSystemService(AudioManager::class.java)
                val filtro = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
                if (debeHablarRecordatorio(audio.mode, audio.ringerMode, filtro)) withContext(Dispatchers.Main) {
                    app.voz.decir("Recordatorio: $mensaje")
                    withTimeoutOrNull(8_000) { app.voz.esperarFin() }
                }
            } finally {
                pendiente.finish()
            }
        }
    }

    private fun avisar(c: Context, id: Long, mensaje: String) {
        Avisos.crearCanales(c)
        val abrir = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(c, Avisos.CANAL_RECORDATORIOS)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Fénix: $mensaje")
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID_BASE + id.toInt(), n) }
    }

    companion object {
        const val EXTRA_ID = "id_recordatorio"
        const val EXTRA_MENSAJE = "mensaje_recordatorio"
        private const val ID_BASE = 1000
    }
}

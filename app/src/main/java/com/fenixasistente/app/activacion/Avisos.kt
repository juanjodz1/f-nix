package com.fenixasistente.app.activacion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.fenixasistente.app.MainActivity
import com.fenixasistente.app.R

/** Las notificaciones de «Fénix, despierta»: la fija mientras escucha y el aviso para volver a activarlo. */
object Avisos {
    const val CANAL_ESCUCHA = "escucha"
    const val CANAL_AVISOS = "avisos"
    const val CANAL_RECORDATORIOS = "recordatorios"
    const val ID_FIJA = 1
    const val ID_VOLVER = 2
    const val EXTRA_REACTIVAR = "reactivar_despertar"

    fun crearCanales(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL_ESCUCHA, "Escuchando «Fénix, despierta»", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CANAL_AVISOS, "Avisos de Fénix", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CANAL_RECORDATORIOS, "Recordatorios", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun abrirApp(c: Context, reactivar: Boolean): PendingIntent = PendingIntent.getActivity(
        c, if (reactivar) 1 else 0,
        Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_REACTIVAR, reactivar),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun fija(c: Context): Notification {
        val detener = PendingIntent.getService(
            c, 0, Intent(c, ServicioEscucha::class.java).setAction(ServicioEscucha.ACCION_DETENER), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(c, CANAL_ESCUCHA)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Fénix escucha “Fénix, despierta”")
            .setContentIntent(abrirApp(c, false))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Detener", detener).build())
            .build()
    }

    /** Tras reiniciar el teléfono: Android no deja empezar a escuchar solo, hace falta un toque. */
    fun volverAEscuchar(c: Context) {
        val n = Notification.Builder(c, CANAL_AVISOS)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Toca para que Fénix vuelva a escuchar “Fénix, despierta”")
            .setContentIntent(abrirApp(c, true))
            .setAutoCancel(true)
            .build()
        runCatching { c.getSystemService(NotificationManager::class.java).notify(ID_VOLVER, n) }
    }
}

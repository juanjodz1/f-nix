package com.fenixasistente.app.activacion

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.fenixasistente.app.ajustes.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Al encender el teléfono: vuelve a programar los recordatorios pendientes y, si «Fénix, despierta» estaba activo,
 * deja un aviso para volver a activarlo con un toque. También cuando el usuario concede las alarmas exactas: los
 * recordatorios ya programados pasan a ser exactos.
 */
class ReceptorArranque : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val arranque = intent.action == Intent.ACTION_BOOT_COMPLETED
        if (!arranque && intent.action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) return
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching {
                    val app = context.applicationContext as com.fenixasistente.app.FenixApp
                    com.fenixasistente.app.herramientas.ProgramadorAndroid(context).reprogramar(app.baseDatos.recordatorios())
                }.onFailure { android.util.Log.w("Fenix", "No pude reprogramar los recordatorios", it) }
                if (arranque && Ajustes(context).despertarVoz.first()) {
                    Avisos.crearCanales(context)
                    Avisos.volverAEscuchar(context)
                }
            } finally {
                pendiente.finish()
            }
        }
    }
}

package com.fenixasistente.app.activacion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.fenixasistente.app.ajustes.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Al encender el teléfono: si «Fénix, despierta» estaba activo, deja un aviso para volver a activarlo con un toque. */
class ReceptorArranque : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (Ajustes(context).despertarVoz.first()) {
                    Avisos.crearCanales(context)
                    Avisos.volverAEscuchar(context)
                }
            } finally {
                pendiente.finish()
            }
        }
    }
}

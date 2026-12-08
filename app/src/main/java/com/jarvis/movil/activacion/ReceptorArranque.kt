package com.jarvis.movil.activacion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.movil.ajustes.Ajustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Al encender el teléfono: si «Oye Jarvis» estaba activo, deja un aviso para volver a activarlo con un toque. */
class ReceptorArranque : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (Ajustes(context).oyeJarvis.first()) {
                    Avisos.crearCanales(context)
                    Avisos.volverAEscuchar(context)
                }
            } finally {
                pendiente.finish()
            }
        }
    }
}

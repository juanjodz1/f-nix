package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.llm.Progreso
import com.fenixasistente.pc.motor.MENSAJE_SIN_SERVIDOR
import com.fenixasistente.pc.motor.textoProgreso

/** Tarjeta del globo cuando falta llama-server o el modelo (o se está descargando). */
@Composable
fun AvisoModelo(hayServidor: Boolean, hayModelo: Boolean, progreso: Progreso?, megas: Long, descargar: () -> Unit) {
    if (hayServidor && hayModelo && progreso == null) return
    Column(
        Modifier.fillMaxWidth().background(Colores.variante, RoundedCornerShape(12.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            !hayServidor -> Text(MENSAJE_SIN_SERVIDOR, color = Colores.texto, fontSize = 13.sp)
            progreso is Progreso.Bajando -> Text("Descargando el modelo… ${textoProgreso(progreso.bytes, progreso.total)}",
                color = Colores.texto, fontSize = 13.sp)
            progreso == Progreso.Verificando -> Text("Comprobando el modelo…", color = Colores.texto, fontSize = 13.sp)
            progreso is Progreso.Fallo -> {
                Text("La descarga falló: ${progreso.mensaje}", color = Colores.texto, fontSize = 13.sp)
                Boton("Reintentar", descargar, Colores.fuego)
            }
            else -> {
                Text("Para pensar necesito el modelo (%.1f GB, una sola vez).".format(megas / 1000.0), color = Colores.texto, fontSize = 13.sp)
                Boton("Descargar modelo", descargar, Colores.fuego)
            }
        }
    }
}

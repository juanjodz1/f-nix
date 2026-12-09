package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.pc.ajustes.AjustesPc

private val FORMA = RoundedCornerShape(16.dp)

/** Ajustes dentro del globo: nombre, ciudad, abrir con la sesión y cerrar Fénix. Cada cambio se guarda en el acto. */
@Composable
fun PantallaAjustes(ajustes: AjustesPc, cambiar: (AjustesPc) -> Unit, estadoModelo: String, volver: () -> Unit, salir: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Colores.fondo, FORMA).border(1.dp, Colores.borde, FORMA).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ajustes", color = Colores.texto, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Boton("Volver", volver, Colores.primario)
        }
        Campo("¿Cómo te llamo?", ajustes.nombre) { cambiar(ajustes.copy(nombre = it)) }
        Campo("Tu ciudad (para el clima)", ajustes.ciudad) { cambiar(ajustes.copy(ciudad = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Abrir Fénix al iniciar sesión", color = Colores.texto, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Boton(if (ajustes.arrancarConSesion) "Sí" else "No", { cambiar(ajustes.copy(arrancarConSesion = !ajustes.arrancarConSesion)) },
                if (ajustes.arrancarConSesion) Colores.fuego else Colores.suave)
        }
        Text("Modelo: $estadoModelo", color = Colores.suave, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Boton("Cerrar Fénix", salir, Colores.fuego)
    }
}

@Composable
private fun Campo(etiqueta: String, valor: String, cambiar: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(etiqueta, color = Colores.suave, fontSize = 12.sp)
        BasicTextField(
            valor, cambiar, singleLine = true,
            textStyle = TextStyle(color = Colores.texto, fontSize = 14.sp),
            cursorBrush = SolidColor(Colores.primario),
            modifier = Modifier.fillMaxWidth().background(Colores.superficie, RoundedCornerShape(10.dp)).padding(10.dp),
        )
    }
}

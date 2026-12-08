package com.fenixasistente.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tarjeta grande para acciones que no se pueden deshacer: se acepta con «sí» o con el botón. */
@Composable
fun TarjetaConfirmacion(resumen: String, alConfirmar: () -> Unit, alCancelar: () -> Unit) {
    val colores = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            .background(colores.surfaceVariant, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("¿Confirmas?", fontSize = 13.sp, color = colores.onSurfaceVariant)
        Text(resumen, fontSize = 18.sp, color = colores.onSurface)
        Text("Di «sí» o toca Confirmar. Cualquier otra cosa cancela.", fontSize = 13.sp, color = colores.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = alCancelar, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Cancelar", fontSize = 16.sp) }
            Button(onClick = alConfirmar, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("Confirmar", fontSize = 16.sp) }
        }
    }
}

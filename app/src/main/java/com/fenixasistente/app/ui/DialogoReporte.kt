package com.fenixasistente.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.fenixasistente.app.reporte.MotivoReporte
import com.fenixasistente.app.reporte.urlReporte

/** Pide el motivo y abre el reporte (issue de GitHub rellenado) de una respuesta de Fénix. */
@Composable
fun DialogoReporte(respuesta: String, alCerrar: () -> Unit) {
    val contexto = LocalContext.current
    var motivo by remember { mutableStateOf(MotivoReporte.OFENSIVA) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Reportar esta respuesta") },
        text = {
            Column {
                Text(
                    "Se abrirá un reporte en GitHub con esta respuesta de Fénix para que lo revises antes de enviarlo. " +
                        "El reporte es público. No incluye tu pregunta, pero la respuesta puede tener datos tuyos " +
                        "(tu nombre, tus notas): bórralos antes de enviarlo."
                )
                MotivoReporte.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = motivo == m, onClick = { motivo = m }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = motivo == m, onClick = null)
                        Text(m.texto.replaceFirstChar { it.uppercase() })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { abrirReporte(contexto, respuesta, motivo); alCerrar() }) { Text("Reportar") }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

private fun abrirReporte(contexto: Context, respuesta: String, motivo: MotivoReporte) {
    val version = runCatching {
        contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName
    }.getOrNull() ?: "?"
    try {
        contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(urlReporte(respuesta, motivo, version))))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(contexto, "No hay un navegador para abrir el reporte", Toast.LENGTH_LONG).show()
    }
}

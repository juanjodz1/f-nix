package com.fenixasistente.app.ui

import androidx.compose.animation.core.RepeatMode
import com.fenixasistente.app.conversacion.EstadoChat
import com.fenixasistente.app.conversacion.Mensaje
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pantalla principal: estado arriba, conversación en burbujas, texto y micrófono abajo. */
@Composable
fun PantallaChat(
    estado: EstadoChat,
    alEnviar: (String) -> Unit,
    alMicrofono: () -> Unit,
    alAjustes: () -> Unit,
    alConfirmar: () -> Unit = {},
    alCancelar: () -> Unit = {},
    /** Abre «Mi panel»; null si la función está apagada (entonces no se muestra el botón). */
    alPanel: (() -> Unit)? = null,
) {
    val colores = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(colores.background).safeDrawingPadding().imePadding()
    ) {
        // Encabezado
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Fénix", fontSize = 20.sp, color = colores.onBackground, modifier = Modifier.weight(1f))
            Text(estado.estado, fontSize = 14.sp, color = colores.onSurfaceVariant)
            if (alPanel != null) TextButton(onClick = alPanel) { Text("Mi panel", fontSize = 14.sp) }
            TextButton(onClick = alAjustes, modifier = Modifier.semantics { contentDescription = "Ajustes" }) {
                Text("⚙", fontSize = 20.sp)
            }
        }

        // Conversación
        val lista = rememberLazyListState()
        LaunchedEffect(estado.mensajes.size) {
            if (estado.mensajes.isNotEmpty()) lista.animateScrollToItem(estado.mensajes.lastIndex)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (estado.mensajes.isEmpty()) {
                Text(
                    "Toca el micrófono y habla, o escribe abajo.",
                    color = colores.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
            LazyColumn(
                state = lista,
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(estado.mensajes) { m -> Burbuja(m) }
            }
        }

        estado.confirmacion?.let { TarjetaConfirmacion(it.resumen, alConfirmar, alCancelar) }

        // Pie: campo de texto + micrófono
        var texto by remember { mutableStateOf("") }
        fun enviar() {
            if (texto.isNotBlank()) alEnviar(texto.trim())
            texto = ""
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it },
                placeholder = { Text("Escribe un mensaje") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { enviar() }),
                modifier = Modifier.weight(1f),
            )
            BotonMicrofono(escuchando = estado.escuchando, alPulsar = alMicrofono)
        }
    }
}

@Composable
private fun Burbuja(m: Mensaje) {
    val colores = MaterialTheme.colorScheme
    var reportando by remember { mutableStateOf(false) }
    if (reportando) DialogoReporte(m.texto) { reportando = false }
    // Mantener pulsada una respuesta de Fénix permite reportarla (política de Google Play para IA generativa).
    val pulsable = if (m.delUsuario) Modifier else Modifier.combinedClickable(
        onClickLabel = null, onLongClickLabel = "Reportar esta respuesta",
        onClick = {}, onLongClick = { reportando = true },
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.delUsuario) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 320.dp)
                .clip(RoundedCornerShape(16.dp))
                .then(pulsable)
                .background(if (m.delUsuario) colores.surfaceVariant else colores.surface, RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Text((if (m.delUsuario) "Tú" else "Fénix") + " · " + m.hora, fontSize = 12.sp, color = colores.onSurfaceVariant)
            Text(m.texto, fontSize = 16.sp, color = colores.onSurface)
        }
    }
}

/** Botón redondo de 64 dp; late suavemente mientras escucha. */
@Composable
private fun BotonMicrofono(escuchando: Boolean, alPulsar: () -> Unit) {
    val pulso = rememberInfiniteTransition(label = "pulso")
    val escala by pulso.animateFloat(
        initialValue = 1f, targetValue = if (escuchando) 1.12f else 1f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "escala",
    )
    Button(
        onClick = alPulsar,
        shape = CircleShape,
        modifier = Modifier.size(64.dp).scale(escala).semantics { contentDescription = "Hablar con Fénix" },
    ) {
        Text("🎙", fontSize = 24.sp)
    }
}

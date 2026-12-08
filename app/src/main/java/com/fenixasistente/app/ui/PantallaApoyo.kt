package com.fenixasistente.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.apoyo.ProductoApoyo
import com.fenixasistente.app.bolita.EstadoBolita
import com.fenixasistente.app.bolita.Orbe
import com.fenixasistente.app.bolita.PaletaBolita

private val NOMBRES = mapOf(
    "apoyo_cafe" to "Invítame un café",
    "apoyo_almuerzo" to "Invítame un almuerzo",
    "apoyo_grande" to "Un gran apoyo",
)

/** «Apoya el proyecto»: sin presión, sin funciones a cambio; solo colores de la bolita como agradecimiento. */
@Composable
fun PantallaApoyo(
    disponible: Boolean,
    apoyador: Boolean,
    productos: List<ProductoApoyo>,
    comprar: (String) -> Unit,
    volver: () -> Unit,
) {
    BackHandler(onBack = volver)
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(c.background).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = volver) { Text("← Volver") }
            Text("Apoya el proyecto", fontSize = 20.sp, color = c.onBackground)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            PaletaBolita.entries.filter { it.deApoyo }.forEach { Orbe(EstadoBolita.REPOSO, it, Modifier.size(72.dp)) }
        }
        if (apoyador) {
            Text("¡Gracias por apoyar a Fénix! 🔥", fontSize = 18.sp, color = c.primary)
            Text("Ya tienes todos los colores de la bolita. Elígelos en Ajustes → Color de la bolita.", color = c.onBackground)
        }
        Text(
            "Fénix es gratis y lo seguirá siendo: sin anuncios, sin suscripciones y sin mandar tus datos a ningún " +
                "servidor. Lo hace una sola persona en su tiempo libre.",
            color = c.onBackground,
        )
        Text(
            "Si te sirve y quieres apoyar que siga creciendo, puedes invitarme algo. A cambio, como agradecimiento, " +
                "se desbloquean los colores Zafiro, Esmeralda y Amatista para la bolita. Nada más cambia: Fénix " +
                "funciona igual de completo para todos.",
            color = c.onSurfaceVariant,
        )
        when {
            !disponible -> Text(
                "El apoyo solo está disponible en la versión de Google Play.",
                color = c.onSurfaceVariant, fontSize = 14.sp,
            )
            productos.isEmpty() -> Text("Cargando opciones…", color = c.onSurfaceVariant)
            else -> productos.forEach { p ->
                Button(onClick = { comprar(p.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("${NOMBRES[p.id] ?: p.titulo} · ${p.precio}")
                }
            }
        }
        Text("Es un pago único, procesado por Google Play. Fénix no ve tus datos de pago.",
            color = c.onSurfaceVariant, fontSize = 13.sp)
    }
}

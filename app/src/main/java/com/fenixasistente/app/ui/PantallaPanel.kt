package com.fenixasistente.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.panel.EstadoPanel
import com.fenixasistente.app.panel.Motivo
import com.fenixasistente.app.panel.Panel
import com.fenixasistente.app.panel.Seccion

// Blanco y negro, sin imágenes: el gris solo para lo secundario y las líneas finas.
private val Negro = Color(0xFF111111)
private val Gris = Color(0xFF666666)
private val Linea = Color(0xFFDDDDDD)
private val Blanco = Color.White
private val EsquemaPanel = lightColorScheme(
    primary = Negro, onPrimary = Blanco, background = Blanco, onBackground = Negro,
    surface = Blanco, onSurface = Negro, onSurfaceVariant = Gris, outline = Negro,
)
private val Recto = RoundedCornerShape(4.dp)

/**
 * «Mi panel»: lo de hoy (resumen, decisiones, avisos, publicaciones, proyectos e ideas) leído del borrador de Gmail.
 * Los agentes y marcar «resuelto» están en el panel completo, que se abre fuera de la app (sin WebView).
 */
@Composable
fun PantallaPanel(
    estado: EstadoPanel?,
    actualizando: Boolean,
    alActualizar: () -> Unit,
    alAbrirCompleto: (String) -> Unit,
    alAjustes: () -> Unit,
    volver: () -> Unit,
) {
    MaterialTheme(colorScheme = EsquemaPanel) {
        Column(Modifier.fillMaxSize().background(Blanco).safeDrawingPadding()) {
            TextButton(onClick = volver, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) { Text("← Volver", color = Negro) }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            ) {
                Text("Mi panel", fontFamily = FontFamily.Serif, fontSize = 34.sp, color = Negro,
                    modifier = Modifier.semantics { heading() })
                when (estado) {
                    null -> Explicacion("Buscando tu panel…")
                    EstadoPanel.SinCuenta -> Apagado(alAjustes)
                    is EstadoPanel.Nada -> {
                        Explicacion(when (estado.motivo) {
                            Motivo.SIN_RED -> "No hay internet y todavía no hay una copia guardada en el teléfono."
                            Motivo.CLAVE_RECHAZADA -> "Gmail no aceptó la contraseña de aplicación. Revísala en Ajustes, en «Mi panel»."
                            else -> "No encontré el borrador FENIX-PANEL en tu Gmail. La tarea de la mañana lo deja allí cada día."
                        })
                        Spacer(Modifier.height(20.dp))
                        BotonActualizar(actualizando, alActualizar, Modifier.fillMaxWidth())
                    }
                    is EstadoPanel.Hoy -> Contenido(estado.panel, null, actualizando, alActualizar, alAbrirCompleto)
                    is EstadoPanel.Viejo -> Contenido(estado.panel, avisoPanel(estado), actualizando, alActualizar, alAbrirCompleto)
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun Explicacion(t: String) {
    Spacer(Modifier.height(12.dp))
    Text(t, fontSize = 17.sp, lineHeight = 25.sp, color = Negro)
}

@Composable
private fun Apagado(alAjustes: () -> Unit) {
    Explicacion("«Mi panel» está apagado.")
    Spacer(Modifier.height(8.dp))
    Text("Para verlo aquí, actívalo con tu correo de Gmail y una contraseña de aplicación de Google. Fénix solo lee el " +
        "borrador del panel: no lo cambia ni lo envía.", fontSize = 15.sp, lineHeight = 22.sp, color = Gris)
    Spacer(Modifier.height(20.dp))
    Button(onClick = alAjustes, shape = Recto, modifier = Modifier.fillMaxWidth()) { Text("Ir a Ajustes") }
}

@Composable
private fun BotonActualizar(actualizando: Boolean, alActualizar: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = alActualizar, enabled = !actualizando, shape = Recto, border = BorderStroke(1.dp, if (actualizando) Linea else Negro),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Negro), contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = modifier,
    ) { Text(if (actualizando) "Actualizando…" else "Actualizar") }
}

@Composable
private fun Contenido(p: Panel, aviso: String?, actualizando: Boolean, alActualizar: () -> Unit, alAbrirCompleto: (String) -> Unit) {
    val vista = vistaDe(p)
    Text(fechaLarga(p.fecha), fontSize = 16.sp, color = Gris)
    Spacer(Modifier.height(20.dp))
    if (aviso != null) {
        Box(Modifier.fillMaxWidth().background(Negro, Recto).padding(16.dp)) {
            Text(aviso, color = Blanco, fontSize = 15.sp, lineHeight = 22.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        p.enlace?.let { enlace ->
            Button(onClick = { alAbrirCompleto(enlace) }, shape = Recto, contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.weight(1.45f)) { Text("Abrir panel completo") }
        }
        BotonActualizar(actualizando, alActualizar, Modifier.weight(1f))
    }

    Encabezado("Resumen", null)
    Text(vista.resumen, fontFamily = FontFamily.Serif, fontSize = 19.sp, lineHeight = 28.sp, color = Negro)

    vista.secciones.forEach { s -> BloqueSeccion(s) }

    Spacer(Modifier.height(28.dp))
    HorizontalDivider(thickness = 0.5.dp, color = Linea)
    Spacer(Modifier.height(12.dp))
    Text("Los agentes y marcar «resuelto» se usan en el panel completo.", fontSize = 13.sp, lineHeight = 19.sp, color = Gris)
}

@Composable
private fun Encabezado(titulo: String, cuantos: Int?) {
    Spacer(Modifier.height(30.dp))
    HorizontalDivider(thickness = 1.dp, color = Negro)
    Spacer(Modifier.height(10.dp))
    Row {
        Text(titulo.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, color = Negro,
            modifier = Modifier.weight(1f).semantics { heading() })
        if (cuantos != null) Text("$cuantos", fontSize = 12.sp, color = Gris)
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun BloqueSeccion(s: Seccion) {
    Encabezado(nombreSeccion(s), s.elementos.size)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        s.elementos.forEach { e ->
            val (cabeza, resto) = partirElemento(e)
            Row {
                Text("—", color = Gris, fontSize = 15.sp, lineHeight = 22.sp)
                Spacer(Modifier.width(10.dp))
                Text(
                    buildAnnotatedString {
                        if (cabeza != null) {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(cabeza) }
                            append("\n")
                        }
                        append(resto)
                    },
                    fontSize = 15.sp, lineHeight = 22.sp, color = Negro,
                )
            }
        }
    }
}

/**
 * Abre el panel completo en el navegador o en la app de Claude (la que el teléfono tenga para esos enlaces).
 * Solo enlaces de claude.ai/artifact; false si no hay ninguna app que lo abra.
 */
fun abrirEnlaceExterno(c: Context, url: String): Boolean {
    if (!url.startsWith("https://claude.ai/artifact/")) return false
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    if (c !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        c.startActivity(i); true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

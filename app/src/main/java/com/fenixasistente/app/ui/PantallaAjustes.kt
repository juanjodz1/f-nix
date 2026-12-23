package com.fenixasistente.app.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import com.fenixasistente.app.activacion.Sensibilidad

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.fenixasistente.app.bienvenida.AVISO_MICROFONO
import com.fenixasistente.app.bienvenida.PasoActivar
import com.fenixasistente.app.bienvenida.alCambiarDespertar
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.Progreso
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import com.fenixasistente.app.bolita.EstadoBolita
import com.fenixasistente.app.bolita.Orbe
import com.fenixasistente.app.bolita.PaletaBolita
import com.fenixasistente.app.bolita.paletaVisible
import kotlin.math.roundToInt
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.fenixasistente.app.panel.cuentaValida

data class AccionesAjustes(
    val volver: () -> Unit,
    val descargar: (ModeloInfo) -> Unit,
    val importar: (ModeloInfo) -> Unit,
    val cancelar: (ModeloInfo) -> Unit,
    val borrar: (ModeloInfo) -> Unit,
    val usar: (ModeloInfo) -> Unit,
    val probar: () -> Unit,
    val guardarCiudad: (String) -> Unit,
    val guardarNombre: (String) -> Unit = {},
    val faltaDetector: () -> Unit = {},
    val pedirPermisoContactos: () -> Unit = {},
    val guardarVelocidad: (Float) -> Unit,
    val guardarConversacion: (Int) -> Unit,
    val descargarDetector: () -> Unit = {},
    val importarDetector: () -> Unit = {},
    val cancelarDetector: () -> Unit = {},
    val borrarDetector: () -> Unit = {},
    val cambiarDespertar: (Boolean) -> Unit = {},
    val pedirPermisoOverlay: () -> Unit = {},
    val guardarSensibilidad: (Sensibilidad) -> Unit = {},
    val guardarPaleta: (PaletaBolita) -> Unit = {},
    /** Abre «Apoya el proyecto» (al tocar un color con candado). */
    val abrirApoyo: () -> Unit = {},
    val abrirAcercaDe: () -> Unit = {},
    /** «Mi panel»: guarda el correo y la contraseña de aplicación (cifrados) y enciende la función. */
    val guardarPanel: (String, String) -> Unit = { _, _ -> },
    /** «Mi panel»: borra la cuenta y la copia, y apaga la función. */
    val quitarPanel: () -> Unit = {},
)

@Composable
fun PantallaAjustes(
    filas: List<FilaModelo>,
    estadoMotor: EstadoMotor,
    ramMb: Long,
    prueba: String,
    ciudad: String,
    nombre: String = "",
    permisoContactos: Boolean = false,
    velocidad: Float,
    segundos: Int,
    a: AccionesAjustes,
    oye: EstadoDespertar = EstadoDespertar(),
    paleta: PaletaBolita = PaletaBolita.FUEGO,
    apoyador: Boolean = false,
    /** Sin Google Play ni enlace de donaciones no se muestra el botón «Apoya el proyecto». */
    apoyoDisponible: Boolean = false,
    /** APK de GitHub: el botón abre la página de donaciones en el navegador. */
    apoyoExterno: Boolean = false,
    /** «Mi panel» encendido (hay cuenta guardada). */
    panelActivo: Boolean = false,
    /** Hay una cuenta guardada que ya no se puede descifrar. */
    panelIlegible: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(c.background).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = a.volver) { Text("← Volver") }
            Text("Ajustes", fontSize = 20.sp, color = c.onBackground)
        }
        if (apoyoDisponible) {
            OutlinedButton(onClick = a.abrirApoyo, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        apoyoExterno -> "Apoya el proyecto con una donación ☕"
                        apoyador -> "Gracias por apoyar a Fénix 🔥"
                        else -> "Apoya el proyecto"
                    },
                )
            }
        }

        Titulo("Modelo")
        Text(lineaMotor(estadoMotor, ramMb), color = c.onSurfaceVariant, fontSize = 14.sp)
        filas.forEach { TarjetaModelo(it, a) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = a.probar, enabled = filas.any { it.enUso && it.descargado }) { Text("Probar modelo") }
        }
        if (prueba.isNotEmpty()) Text(prueba, color = c.onBackground)

        SeccionDespertar(oye, a)

        SeccionColores(paleta, apoyador, a)

        Titulo("Contactos y llamadas")
        Text(
            "Para llamar, preparar mensajes o escribir por WhatsApp con la voz, Fénix necesita ver tus contactos. " +
                "Los lee solo dentro del teléfono; no salen de él. Antes de llamar o escribir siempre te pregunta.",
            color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp,
        )
        if (permisoContactos) Text("✓ Permiso concedido", color = MaterialTheme.colorScheme.primary)
        else OutlinedButton(onClick = a.pedirPermisoContactos) { Text("Permitir contactos y llamadas") }

        Titulo("Tu nombre")
        var textoNombre by remember(nombre) { mutableStateOf(nombre) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(textoNombre, { textoNombre = it }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { a.guardarNombre(textoNombre) }) { Text("Guardar") }
        }

        Titulo("Ciudad para el clima")
        var textoCiudad by remember(ciudad) { mutableStateOf(ciudad) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(textoCiudad, { textoCiudad = it }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { a.guardarCiudad(textoCiudad) }) { Text("Guardar") }
        }

        Titulo("Velocidad de la voz: ${"%.1f".format(velocidad)}×")
        Slider(value = velocidad, onValueChange = a.guardarVelocidad, valueRange = 0.6f..1.8f, steps = 11)

        Titulo("Seguir escuchando tras responder: $segundos s")
        Slider(
            value = segundos.toFloat(), onValueChange = { a.guardarConversacion(it.roundToInt()) },
            valueRange = 0f..15f, steps = 14,
        )
        SeccionMiPanel(panelActivo, a.guardarPanel, a.quitarPanel, panelIlegible)

        OutlinedButton(onClick = a.abrirAcercaDe, modifier = Modifier.fillMaxWidth()) { Text("Acerca de Fénix") }
        Spacer(Modifier.height(24.dp))
    }
}

/** Color de la bolita: Fuego para todos; los demás, con candado hasta apoyar el proyecto. */
@Composable
private fun SeccionColores(elegida: PaletaBolita, apoyador: Boolean, a: AccionesAjustes) {
    val c = MaterialTheme.colorScheme
    Titulo("Color de la bolita")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaletaBolita.entries.forEach { p ->
            val bloqueada = p.deApoyo && !apoyador
            Column(
                Modifier.weight(1f).clickable { if (bloqueada) a.abrirApoyo() else a.guardarPaleta(p) }
                    .semantics { contentDescription = p.nombre + if (bloqueada) ", bloqueado" else "" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Orbe(EstadoBolita.REPOSO, p, Modifier.size(64.dp).alpha(if (bloqueada) 0.45f else 1f))
                    if (bloqueada) Text("🔒", fontSize = 18.sp)
                }
                Text(
                    p.nombre, fontSize = 13.sp,
                    color = if (p == paletaVisible(elegida, apoyador)) c.primary else c.onSurfaceVariant,
                )
            }
        }
    }
    if (!apoyador) Text("Los colores con candado son un agradecimiento para quien apoya el proyecto.",
        fontSize = 13.sp, color = c.onSurfaceVariant)
}

@Composable
private fun SeccionDespertar(o: EstadoDespertar, a: AccionesAjustes) {
    val c = MaterialTheme.colorScheme
    Titulo("Fénix, despierta")
    Column(
        Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 1. Modelo del detector
        Text("Detector sin internet (Vosk, español) · 40 MB", color = c.onSurface)
        when (val p = o.progreso) {
            is Progreso.Bajando -> {
                LinearProgressIndicator(progress = { (p.bytes.toFloat() / p.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("%d de %d MB".format(p.bytes / 1_000_000, p.total / 1_000_000), fontSize = 13.sp, color = c.onSurfaceVariant)
                OutlinedButton(onClick = a.cancelarDetector) { Text("Cancelar") }
            }
            Progreso.Verificando -> Text("Comprobando y descomprimiendo…", color = c.onSurfaceVariant)
            is Progreso.Fallo -> Text("Error: ${p.mensaje}", color = c.error)
            else -> {}
        }
        if (o.progreso !is Progreso.Bajando && o.progreso != Progreso.Verificando) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (o.detectorListo) OutlinedButton(onClick = a.borrarDetector) { Text("Borrar detector") }
                else {
                    Button(onClick = a.descargarDetector) { Text("Descargar") }
                    OutlinedButton(onClick = a.importarDetector) { Text("Importar archivo") }
                }
            }
        }

        // 2. Interruptor
        var avisoMicrofono by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Despertar con la voz", color = c.onSurface, modifier = Modifier.weight(1f))
            Switch(checked = o.activo, onCheckedChange = { encender ->
                when (alCambiarDespertar(encender, o.detectorListo)) {
                    PasoActivar.DESACTIVAR -> a.cambiarDespertar(false)
                    PasoActivar.FALTA_DETECTOR -> a.faltaDetector()
                    PasoActivar.MOSTRAR_AVISO -> avisoMicrofono = true
                }
            })
        }
        // Aviso destacado antes de escuchar en segundo plano, siempre (política de Google Play).
        if (avisoMicrofono) AlertDialog(
            onDismissRequest = { avisoMicrofono = false },
            title = { Text("Despertar con la voz") },
            text = { Text(AVISO_MICROFONO) },
            confirmButton = { TextButton(onClick = { avisoMicrofono = false; a.cambiarDespertar(true) }) { Text("Entiendo, activar") } },
            dismissButton = { TextButton(onClick = { avisoMicrofono = false }) { Text("Cancelar") } },
        )
        if (o.aviso.isNotEmpty()) Text(o.aviso, color = c.error, fontSize = 14.sp)

        // 3. Permiso para la bolita
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (o.permisoOverlay) "Bolita sobre otras apps: permitida" else "Bolita sobre otras apps: falta el permiso",
                color = c.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.weight(1f),
            )
            if (!o.permisoOverlay) OutlinedButton(onClick = a.pedirPermisoOverlay) { Text("Permitir") }
        }

        // 4. Sensibilidad
        Text("Sensibilidad", color = c.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sensibilidad.entries.forEach { s ->
                FilterChip(
                    selected = o.sensibilidad == s, onClick = { a.guardarSensibilidad(s) },
                    label = { Text(when (s) { Sensibilidad.BAJA -> "Baja"; Sensibilidad.MEDIA -> "Media"; Sensibilidad.ALTA -> "Alta" }) },
                )
            }
        }
        Text("Baja: casi no se activa sola. Alta: te oye mejor de lejos, pero puede activarse sin querer.",
            fontSize = 13.sp, color = c.onSurfaceVariant)

        // 5. Contadores
        o.contadores?.let {
            Text("Hoy: ${it.activaciones} activaciones, ${it.canceladas} sin pregunta", fontSize = 14.sp, color = c.onSurfaceVariant)
        }
    }
}

/**
 * «Mi panel»: apagado por defecto. Se enciende con el correo y una contraseña de aplicación de Google, que se guarda
 * cifrada y nunca se vuelve a mostrar. La contraseña escrita no se guarda en el estado de la pantalla (no `rememberSaveable`).
 */
@Composable
fun SeccionMiPanel(activo: Boolean, guardar: (String, String) -> Unit, quitar: () -> Unit, ilegible: Boolean = false) {
    val c = MaterialTheme.colorScheme
    var abierto by remember { mutableStateOf(false) }
    Titulo("Mi panel")
    Column(
        Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ver mi panel del día", color = c.onSurface, modifier = Modifier.weight(1f))
            Switch(
                checked = activo || abierto,
                onCheckedChange = { encender ->
                    abierto = encender
                    if (!encender && activo) quitar()
                },
                modifier = Modifier.testTag("interruptor-panel"),
            )
        }
        Text(
            "Muestra lo de hoy: resumen, decisiones, avisos, publicaciones, proyectos e ideas. Lo saca del borrador " +
                "FENIX-PANEL de tu Gmail, solo para leerlo: no lo marca, no lo cambia y no lo envía.",
            fontSize = 14.sp, color = c.onSurfaceVariant,
        )
        if (ilegible && !activo) Text(
            "La cuenta guardada ya no se puede leer (pasa al restaurar o cambiar de teléfono). Vuelve a guardar tu correo " +
                "y la contraseña de aplicación.",
            color = c.error, fontSize = 14.sp,
        )
        if (activo) {
            Text("✓ Activado. Ábrelo con el botón «Mi panel» de la pantalla principal o di «abre mi panel».", color = c.onSurface, fontSize = 14.sp)
            OutlinedButton(onClick = { abierto = false; quitar() }) { Text("Quitar") }
        } else if (abierto) {
            var correo by remember { mutableStateOf("") }
            var clave by remember { mutableStateOf("") }
            Text(
                "Necesitas una contraseña de aplicación de Google (no es la de siempre). Créala en myaccount.google.com → " +
                    "Seguridad → Contraseñas de aplicaciones. Hace falta tener activada la verificación en dos pasos.",
                fontSize = 13.sp, color = c.onSurfaceVariant,
            )
            OutlinedTextField(
                correo, { correo = it }, label = { Text("Tu correo de Gmail") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().testTag("correo-panel"),
            )
            OutlinedTextField(
                clave, { clave = it }, label = { Text("Contraseña de aplicación") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().testTag("clave-panel"),
            )
            Text("Se guarda cifrada, solo en este teléfono.", fontSize = 13.sp, color = c.onSurfaceVariant)
            Button(onClick = { guardar(correo.trim(), clave); clave = ""; abierto = false }, enabled = cuentaValida(correo, clave)) {
                Text("Guardar y activar")
            }
        }
    }
}

@Composable
private fun Titulo(t: String) = Text(t, fontSize = 17.sp, color = MaterialTheme.colorScheme.primary)

@Composable
private fun TarjetaModelo(f: FilaModelo, a: AccionesAjustes) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(f.modelo.nombre + if (f.enUso) "  · en uso" else "", color = c.onSurface)
        Text("%.1f GB".format(f.modelo.bytes / 1e9), color = c.onSurfaceVariant, fontSize = 13.sp)
        when (val p = f.progreso) {
            is Progreso.Bajando -> {
                LinearProgressIndicator(progress = { (p.bytes.toFloat() / p.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("%d de %d MB".format(p.bytes / 1_000_000, p.total / 1_000_000), fontSize = 13.sp, color = c.onSurfaceVariant)
                OutlinedButton(onClick = { a.cancelar(f.modelo) }) { Text("Cancelar") }
            }
            Progreso.Verificando -> Text("Comprobando el archivo…", color = c.onSurfaceVariant)
            is Progreso.Fallo -> Text("Error: ${p.mensaje}", color = c.error)
            else -> {}
        }
        if (f.progreso !is Progreso.Bajando && f.progreso != Progreso.Verificando) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f.descargado) {
                    if (!f.enUso) Button(onClick = { a.usar(f.modelo) }) { Text("Usar") }
                    OutlinedButton(onClick = { a.borrar(f.modelo) }) { Text("Borrar") }
                } else {
                    Button(onClick = { a.descargar(f.modelo) }) { Text("Descargar") }
                    OutlinedButton(onClick = { a.importar(f.modelo) }) { Text("Importar archivo") }
                }
            }
            if (!f.descargado && f.enUso) Text("Este es el elegido, pero falta descargarlo.", fontSize = 13.sp, color = c.onSurfaceVariant)
        }
    }
}

private fun lineaMotor(e: EstadoMotor, ramMb: Long): String = when (e) {
    EstadoMotor.SinModelo -> "Modelo sin cargar · RAM de la app: $ramMb MB"
    EstadoMotor.Cargando -> "Cargando el modelo…"
    is EstadoMotor.Listo -> "Cargado: ${e.modelo.nombre} · ${"%.1f".format(e.tokensPorSegundo)} tokens/s · RAM: $ramMb MB"
    is EstadoMotor.Fallo -> "Error: ${e.mensaje}"
}

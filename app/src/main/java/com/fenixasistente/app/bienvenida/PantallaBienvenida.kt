package com.fenixasistente.app.bienvenida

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.asistente.MAX_NOMBRE
import com.fenixasistente.app.bolita.EstadoBolita
import com.fenixasistente.app.bolita.Orbe
import com.fenixasistente.app.bolita.PaletaBolita
import com.fenixasistente.app.llm.Progreso
import com.fenixasistente.app.ui.EstadoDespertar
import com.fenixasistente.app.ui.FilaModelo

class AccionesBienvenida(
    val descargarModelo: () -> Unit,
    val importarModelo: () -> Unit,
    val descargarDetector: () -> Unit,
    /** Pide los permisos y enciende «Fénix, despierta» (el detector ya debe estar descargado). */
    val activarVoz: () -> Unit,
    val pedirPermisoOverlay: () -> Unit,
    val abrirBateria: () -> Unit,
    /** Guarda el nombre, marca la bienvenida como completa y va al chat. */
    val terminar: (String) -> Unit,
)

/** Bienvenida para quien instala Fénix: nombre, cerebro, voz, bolita y batería. Lo opcional se puede dejar para luego. */
@Composable
fun PantallaBienvenida(modelo: FilaModelo?, oye: EstadoDespertar, a: AccionesBienvenida) {
    var paso by rememberSaveable { mutableStateOf(PasoBienvenida.NOMBRE) }
    var nombre by rememberSaveable { mutableStateOf("") }
    val avanzar = {
        val sig = siguiente(paso)
        if (sig == PasoBienvenida.LISTO) a.terminar(nombre) else paso = sig
    }
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(c.background).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Paso ${paso.ordinal + 1} de ${PasoBienvenida.entries.size - 1}", color = c.onSurfaceVariant, fontSize = 13.sp)
        Orbe(if (paso == PasoBienvenida.VOZ) EstadoBolita.ESCUCHANDO else EstadoBolita.REPOSO, PaletaBolita.FUEGO, Modifier.size(140.dp))
        when (paso) {
            PasoBienvenida.NOMBRE -> {
                Titulo("Hola, soy Fénix")
                Parrafo("Tu asistente de voz. Funciono dentro de tu celular: lo que pienso y lo que te respondo se queda en él.")
                OutlinedTextField(
                    nombre, { if (it.codePointCount(0, it.length) <= MAX_NOMBRE) nombre = it },
                    label = { Text("¿Cómo te llamas?") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = avanzar, enabled = puedeAvanzar(paso, nombre), modifier = Modifier.fillMaxWidth()) { Text("Siguiente") }
            }
            PasoBienvenida.CEREBRO -> {
                Titulo("Mi cerebro")
                Parrafo("Para pensar sin internet necesito descargar mi modelo una sola vez: pesa 1,1 GB. Mejor con WiFi.")
                when {
                    modelo == null -> Unit
                    modelo.descargado -> Parrafo("¡Listo! Ya tengo mi cerebro.")
                    modelo.progreso != null && modelo.progreso !is Progreso.Fallo -> BarraProgreso(modelo.progreso)
                    else -> {
                        (modelo.progreso as? Progreso.Fallo)?.let { Parrafo("No se pudo: ${it.mensaje}. Prueba otra vez.") }
                        Button(onClick = a.descargarModelo, modifier = Modifier.fillMaxWidth()) { Text("Descargar (1,1 GB)") }
                        OutlinedButton(onClick = a.importarModelo, modifier = Modifier.fillMaxWidth()) { Text("Importar desde un archivo") }
                    }
                }
                Botones(listo = modelo?.descargado == true, avanzar = avanzar)
            }
            PasoBienvenida.VOZ -> {
                Titulo("Despiértame con la voz")
                Parrafo("Di «Fénix, despierta» y te escucho, aunque la pantalla esté apagada. Es opcional.")
                var aceptado by rememberSaveable { mutableStateOf(false) }
                if (!aceptado && !oye.activo) {
                    Text(AVISO_MICROFONO, color = c.onBackground, fontSize = 16.sp)
                    Button(onClick = { aceptado = true; if (!oye.detectorListo) a.descargarDetector() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Entiendo, activar")
                    }
                } else when {
                    oye.activo -> Parrafo("¡Listo! Prueba: «Fénix, despierta… ¿qué hora es?»")
                    oye.progreso != null && oye.progreso !is Progreso.Fallo && oye.progreso != Progreso.Listo ->
                        { Parrafo("Descargando el detector (40 MB)…"); BarraProgreso(oye.progreso) }
                    oye.detectorListo -> {
                        LaunchedEffect(Unit) { a.activarVoz() }
                        Button(onClick = a.activarVoz, modifier = Modifier.fillMaxWidth()) { Text("Activar") }
                    }
                    else -> {
                        (oye.progreso as? Progreso.Fallo)?.let { Parrafo("No se pudo: ${it.mensaje}. Prueba otra vez.") }
                        Button(onClick = a.descargarDetector, modifier = Modifier.fillMaxWidth()) { Text("Descargar el detector (40 MB)") }
                    }
                }
                if (oye.aviso.isNotEmpty()) Parrafo(oye.aviso)
                Botones(listo = oye.activo, avanzar = avanzar)
            }
            PasoBienvenida.BOLITA -> {
                Titulo("La bolita")
                Parrafo("Cuando me llames con la pantalla encendida apareceré como esta bolita encima de tus apps. " +
                    "Tócala para abrir el chat; deslízala hacia abajo para callarme. Necesito permiso para mostrarme sobre otras apps.")
                if (oye.permisoOverlay) Parrafo("¡Permiso concedido!")
                else Button(onClick = a.pedirPermisoOverlay, modifier = Modifier.fillMaxWidth()) { Text("Dar permiso") }
                Botones(listo = oye.permisoOverlay, avanzar = avanzar)
            }
            PasoBienvenida.BATERIA -> {
                Titulo("Batería")
                Parrafo("Algunos celulares (Motorola, Xiaomi, Samsung…) cierran las apps que trabajan en segundo plano. " +
                    "Para que «Fénix, despierta» funcione siempre, busca Fénix en la lista y elige «Sin restricciones» o «No optimizar».")
                OutlinedButton(onClick = a.abrirBateria, modifier = Modifier.fillMaxWidth()) { Text("Abrir ajustes de batería") }
                Button(onClick = avanzar, modifier = Modifier.fillMaxWidth()) { Text("Empezar a usar Fénix") }
            }
            PasoBienvenida.LISTO -> Unit
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Botones(listo: Boolean, avanzar: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!listo) TextButton(onClick = avanzar, modifier = Modifier.weight(1f)) { Text("Más tarde") }
        Button(onClick = avanzar, enabled = listo, modifier = Modifier.weight(1f)) { Text("Siguiente") }
    }
}

@Composable
private fun BarraProgreso(p: Progreso) {
    when (p) {
        is Progreso.Bajando -> {
            LinearProgressIndicator(progress = { (p.bytes.toFloat() / p.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Text("${p.bytes / 1_000_000} de ${p.total / 1_000_000} MB", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        Progreso.Verificando -> Parrafo("Comprobando que llegó completo…")
        else -> Unit
    }
}

@Composable
private fun Titulo(t: String) = Text(t, fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Parrafo(t: String) = Text(t, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)

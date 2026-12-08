package com.fenixasistente.app.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.bolita.EstadoBolita
import com.fenixasistente.app.bolita.Orbe
import com.fenixasistente.app.bolita.PaletaBolita

const val URL_PRIVACIDAD = "https://juanjodz1.github.io/fenix-web/privacidad.html"
const val URL_PAGINA = "https://juanjodz1.github.io/fenix-web/"

/** Versión, política de privacidad, página del proyecto y licencias de terceros. */
@Composable
fun PantallaAcercaDe(volver: () -> Unit) {
    var verLicencias by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (verLicencias) verLicencias = false else volver() }
    val contexto = LocalContext.current
    val c = MaterialTheme.colorScheme
    val version = remember {
        runCatching { contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val licencias = remember { runCatching { contexto.assets.open("licencias.txt").bufferedReader().readText() }.getOrDefault("") }
    val abrir = { url: String -> runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }; Unit }

    Column(
        Modifier.fillMaxSize().background(c.background).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { if (verLicencias) verLicencias = false else volver() }) { Text("← Volver") }
            Text(if (verLicencias) "Licencias" else "Acerca de Fénix", fontSize = 20.sp, color = c.onBackground)
        }
        if (verLicencias) {
            Text(licencias, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = c.onBackground)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Orbe(EstadoBolita.REPOSO, PaletaBolita.FUEGO, Modifier.size(120.dp))
            }
            Text("Fénix $version", fontSize = 18.sp, color = c.primary)
            Text(
                "Asistente de voz que funciona dentro de tu celular. Sin anuncios ni cuentas: tus conversaciones " +
                    "y notas se quedan en el teléfono.",
                color = c.onBackground,
            )
            Text(
                "¿Una respuesta ofensiva o peligrosa? Mantenla pulsada en el chat para reportarla.",
                fontSize = 14.sp, color = c.onSurfaceVariant,
            )
            OutlinedButton(onClick = { abrir(URL_PRIVACIDAD) }, modifier = Modifier.fillMaxWidth()) { Text("Política de privacidad") }
            OutlinedButton(onClick = { verLicencias = true }, modifier = Modifier.fillMaxWidth()) { Text("Licencias de terceros") }
            OutlinedButton(onClick = { abrir(URL_PAGINA) }, modifier = Modifier.fillMaxWidth()) { Text("Página de Fénix") }
        }
    }
}

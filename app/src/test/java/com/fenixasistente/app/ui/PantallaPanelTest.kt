package com.fenixasistente.app.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.fenixasistente.app.panel.EstadoPanel
import com.fenixasistente.app.panel.Motivo
import com.fenixasistente.app.panel.leerPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Un panel completo, todo inventado (el repositorio es público). */
val PANEL_DE_MUESTRA = leerPanel("""
    FECHA: 2026-12-23
    PANEL: AbCdEfGhIjKlMnOp

    PARA LEER:
    Hoy sale «La cinta» a las 6. Tienes dos decisiones pendientes.

    DATOS:
    Resumen: Hoy salen dos videos y queda una decisión por tomar antes del mediodía.

    Decisiones pendientes:
    - Proyecto Luna: ¿Cambiamos el título de «La cinta»? El actual es largo y en el teléfono se corta.
    - Proyecto Sol: ¿Subimos el corto el viernes o esperamos al lunes?

    Avisos:
    - Proyecto Sol: un video de la semana pasada sigue con muy pocas vistas.

    Publicaciones de hoy y los próximos días (hora de Bogotá):
    - 23/12 18:00 Proyecto Luna, TikTok e Instagram: «La cinta». Listo.
    - 24/12 09:00 Proyecto Sol, YouTube: «Cinco trucos de cocina». Falta la miniatura.
    - 26/12 12:00 Proyecto Luna, YouTube: «Detrás de la cinta». En edición.

    Proyectos:
    - Proyecto Luna: serie de misterio en video corto. Sigue: grabar el capítulo 4.
    - Proyecto Sol: recetas rápidas. Sigue: elegir el tema de enero.

    Ideas de video pendientes (Proyecto Luna):
    - Una casa vacía que guarda una sola cinta
    - El vecino que nunca apaga la luz
""".trimIndent())!!

private fun guardar(imagen: Bitmap, nombre: String) {
    // Fuera del repositorio: FENIX_CAPTURAS o la carpeta temporal del sistema.
    val carpeta = File(System.getenv("FENIX_CAPTURAS")?.takeIf { it.isNotBlank() } ?: (System.getProperty("java.io.tmpdir") + "/fenix-capturas"))
    carpeta.mkdirs()
    File(carpeta, nombre).outputStream().use { imagen.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h914dp-420dpi")
class PantallaPanelTest {
    @get:Rule val compose = createComposeRule()

    private var abierto: String? = null
    private var actualizado = 0
    private var ajustes = 0

    private fun mostrar(estado: EstadoPanel?, actualizando: Boolean = false) = compose.setContent {
        PantallaPanel(estado, actualizando, alActualizar = { actualizado++ }, alAbrirCompleto = { abierto = it },
            alAjustes = { ajustes++ }, volver = {})
    }

    @Test fun muestraLoDeHoyYAbreElPanelCompleto() {
        mostrar(EstadoPanel.Hoy(PANEL_DE_MUESTRA))
        compose.onNodeWithText("Mi panel").assertExists()
        compose.onNodeWithText("miércoles 23 de diciembre").assertExists()
        compose.onNodeWithText("Hoy salen dos videos y queda una decisión por tomar antes del mediodía.").assertExists()
        for (t in listOf("DECISIONES", "AVISOS", "PUBLICACIONES DE LA SEMANA", "PROYECTOS", "IDEAS · PROYECTO LUNA"))
            compose.onNodeWithText(t).performScrollTo().assertExists()
        compose.onNodeWithText("No es de hoy", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Abrir panel completo").performScrollTo().performClick()
        assertEquals("https://claude.ai/artifact/AbCdEfGhIjKlMnOp", abierto)
        compose.onNodeWithText("Actualizar").performScrollTo().performClick()
        assertEquals(1, actualizado)
    }

    @Test fun avisaSiNoEsDeHoy() {
        mostrar(EstadoPanel.Viejo(PANEL_DE_MUESTRA, Motivo.SIN_RED))
        compose.onNodeWithText("No es de hoy", substring = true).assertExists()
    }

    @Test fun sinEnlaceNoHayBoton() {
        mostrar(EstadoPanel.Hoy(PANEL_DE_MUESTRA.copy(enlace = null)))
        compose.onNodeWithText("Abrir panel completo").assertDoesNotExist()
    }

    @Test fun apagadoDiceComoActivarlo() {
        mostrar(EstadoPanel.SinCuenta)
        compose.onNodeWithText("está apagado", substring = true).assertExists()
        compose.onNodeWithText("Ir a Ajustes").performClick()
        assertEquals(1, ajustes)
    }

    @Test fun mientrasActualizaNoSeRepite() {
        mostrar(EstadoPanel.Hoy(PANEL_DE_MUESTRA), actualizando = true)
        compose.onNodeWithText("Actualizando…").performScrollTo().assertIsNotEnabled()
    }

    @Test fun abrirEnlaceSinNavegadorNoRompe() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).checkActivities(true)
        assertFalse(abrirEnlaceExterno(app, "https://claude.ai/artifact/AbCdEfGhIjKlMnOp"))
    }

    @Test fun captura() {
        mostrar(EstadoPanel.Hoy(PANEL_DE_MUESTRA))
        compose.waitForIdle()
        guardar(compose.onRoot().captureToImage().asAndroidBitmap(), "mi-panel.png")
    }

    @Test fun capturaNoEsDeHoy() {
        mostrar(EstadoPanel.Viejo(PANEL_DE_MUESTRA, Motivo.DE_OTRO_DIA))
        compose.waitForIdle()
        guardar(compose.onRoot().captureToImage().asAndroidBitmap(), "mi-panel-viejo.png")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h914dp-420dpi")
class SeccionMiPanelTest {
    @get:Rule val compose = createComposeRule()
    private var guardado: Pair<String, String>? = null
    private var quitado = 0

    private fun mostrar(activo: Boolean, ilegible: Boolean = false) = compose.setContent {
        TemaFenix {
            Column(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SeccionMiPanel(activo, guardar = { c, k -> guardado = c to k }, quitar = { quitado++ }, ilegible = ilegible)
            }
        }
    }

    @Test fun apagadoSeEnciendeYGuarda() {
        mostrar(activo = false)
        compose.onNodeWithTag("correo-panel").assertDoesNotExist()
        compose.onNodeWithTag("interruptor-panel").performClick()
        compose.onNodeWithText("Guardar y activar").assertIsNotEnabled()
        compose.onNodeWithTag("correo-panel").performTextInput("alguien@example.com")
        compose.onNodeWithTag("clave-panel").performTextInput("abcd efgh ijkl mnop")
        compose.onNodeWithTag("clave-panel").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        compose.onNodeWithText("Guardar y activar").assertIsEnabled().performClick()
        assertEquals("alguien@example.com" to "abcd efgh ijkl mnop", guardado)
    }

    @Test fun activoNoMuestraLaContrasenaYSeQuita() {
        mostrar(activo = true)
        compose.onNodeWithTag("clave-panel").assertDoesNotExist()
        compose.onNodeWithText("Activado", substring = true).assertExists()
        compose.onNodeWithText("Quitar").performClick()
        assertEquals(1, quitado)
        assertTrue(guardado == null)
    }

    @Test fun cuentaIlegibleNoSeMuestraActivada() {
        mostrar(activo = false, ilegible = true)
        compose.onNodeWithText("Activado", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Vuelve a guardar", substring = true).assertExists()
    }

    @Test fun captura() {
        mostrar(activo = false)
        compose.onNodeWithTag("interruptor-panel").performClick()
        compose.waitForIdle()
        guardar(compose.onRoot().captureToImage().asAndroidBitmap(), "mi-panel-ajustes.png")
    }
}

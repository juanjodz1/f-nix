package com.fenixasistente.pc.ventanas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenixasistente.app.activacion.Sensibilidad
import com.fenixasistente.pc.ajustes.MODELOS_NUBE
import com.fenixasistente.pc.ajustes.AjustesPc
import com.fenixasistente.pc.correo.Contacto
import com.fenixasistente.pc.correo.Contactos
import com.fenixasistente.pc.correo.DIRECCION
import com.fenixasistente.pc.correo.palabrasDeNombre
import java.time.LocalDate

private val FORMA = RoundedCornerShape(16.dp)

/**
 * Ajustes dentro del globo: nombre, ciudad, abrir con la sesión, voz, atajo de teclado y cerrar Fénix.
 * Cada cambio se guarda en el acto. [estadoVoz]: «lista» o qué falta; [avisoAtajo]: resultado del último intento.
 */
@Composable
fun PantallaAjustes(
    ajustes: AjustesPc,
    cambiar: (AjustesPc) -> Unit,
    estadoModelo: String,
    estadoVoz: String,
    crearAtajo: () -> Unit,
    avisoAtajo: String?,
    contactos: Contactos,
    volver: () -> Unit,
    salir: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(Colores.fondo, FORMA).border(1.dp, Colores.borde, FORMA).padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ajustes", color = Colores.texto, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Boton("Volver", volver, Colores.primario)
        }
        Campo("¿Cómo te llamo?", ajustes.nombre) { cambiar(ajustes.copy(nombre = it)) }
        Campo("Tu ciudad (para el clima)", ajustes.ciudad) { cambiar(ajustes.copy(ciudad = it)) }
        Campo("Carpeta de Obsidian (vault); vacío = ~/Obsidian/Fénix", ajustes.carpetaObsidian) { cambiar(ajustes.copy(carpetaObsidian = it)) }
        Campo("Carpeta de respaldo (en la USB); vacío = sin respaldo en USB", ajustes.carpetaRespaldo) { cambiar(ajustes.copy(carpetaRespaldo = it)) }
        SiNo("Abrir Fénix al iniciar sesión", ajustes.arrancarConSesion) { cambiar(ajustes.copy(arrancarConSesion = it)) }
        SiNo("Escuchar «Fénix, despierta»", ajustes.escucharFrase) { cambiar(ajustes.copy(escucharFrase = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sensibilidad", color = Colores.texto, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Sensibilidad.entries.forEach { s ->
                Boton(NOMBRE_SENSIBILIDAD.getValue(s), { cambiar(ajustes.copy(sensibilidad = s)) },
                    if (ajustes.sensibilidad == s) Colores.fuego else Colores.suave)
            }
        }
        SiNo("Responder en voz alta", ajustes.responderEnVoz) { cambiar(ajustes.copy(responderEnVoz = it)) }
        // Apagado: escritorio y navegador con Claude Code y el plan Pro (sin pagar aparte).
        SiNo("Usar clave de API para el escritorio y el navegador", ajustes.usarClaveApi) { cambiar(ajustes.copy(usarClaveApi = it)) }
        if (ajustes.usarClaveApi) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Claude (navegador)", color = Colores.texto, fontSize = 14.sp, modifier = Modifier.weight(1f))
            MODELOS_NUBE.forEach { (id, nombre) ->
                Boton(nombre, { cambiar(ajustes.copy(modeloNube = id)) }, if (ajustes.modeloNube == id) Colores.fuego else Colores.suave)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Atajo de teclado", color = Colores.texto, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Boton("Crear atajos Super+F y Super+J", crearAtajo, Colores.primario)
        }
        avisoAtajo?.let { Text(it, color = Colores.suave, fontSize = 12.sp) }
        SeccionContactos(contactos)
        Text("Modelo: $estadoModelo", color = Colores.suave, fontSize = 12.sp)
        Text("Voz: $estadoVoz", color = Colores.suave, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Boton("Cerrar Fénix", salir, Colores.fuego)
    }
}

/** La lista de contactos: se ven, se borran y se agregan escribiendo. */
@Composable
private fun SeccionContactos(contactos: Contactos) {
    var lista by remember { mutableStateOf(contactos.todos()) }
    var nombre by remember { mutableStateOf("") }
    var correo by remember { mutableStateOf("") }
    var aviso by remember { mutableStateOf<String?>(null) }
    fun cambiar(cambio: () -> Unit) {
        aviso = runCatching(cambio).exceptionOrNull()?.let { "No pude guardar los contactos: ${it.message}" }
        lista = contactos.todos()
    }
    Text("Contactos", color = Colores.texto, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    if (lista.isEmpty()) Text("Todavía no hay contactos.", color = Colores.suave, fontSize = 12.sp)
    lista.forEach { c ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.nombre, color = Colores.texto, fontSize = 14.sp)
                Text(c.correo, color = Colores.suave, fontSize = 12.sp)
            }
            Boton("Borrar", { cambiar { contactos.quitar(c.nombre) } }, Colores.suave)
        }
    }
    Campo("Nombre (p. ej. mamá)", nombre) { nombre = it }
    Campo("Correo", correo) { correo = it }
    Boton("Añadir", {
        val n = nombre.trim()
        val d = correo.trim()
        when {
            palabrasDeNombre(n).isEmpty() -> aviso = "Falta el nombre."
            !DIRECCION.matches(d) -> aviso = "Eso no parece una dirección de correo."
            else -> {
                cambiar { contactos.agregar(Contacto(n, d, LocalDate.now())) }
                if (aviso == null) { nombre = ""; correo = "" }
            }
        }
    }, Colores.primario)
    aviso?.let { Text(it, color = Colores.fuego, fontSize = 12.sp) }
}

private val NOMBRE_SENSIBILIDAD = mapOf(Sensibilidad.BAJA to "Baja", Sensibilidad.MEDIA to "Media", Sensibilidad.ALTA to "Alta")

@Composable
private fun SiNo(texto: String, valor: Boolean, cambiar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(texto, color = Colores.texto, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Boton(if (valor) "Sí" else "No", { cambiar(!valor) }, if (valor) Colores.fuego else Colores.suave)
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

package com.fenixasistente.pc.pantalla

import java.io.File
import java.net.URI

/** Cómo terminó el intento de tomar la foto de la pantalla. */
sealed interface ResultadoCaptura {
    class Ok(val png: ByteArray) : ResultadoCaptura
    /** Juan (o GNOME) no dio permiso, o se cerró el diálogo. */
    data object Negada : ResultadoCaptura
    data class Fallo(val mensaje: String) : ResultadoCaptura
}

/** Objeto `Request` que crea el portal para una petición con `handle_token` = [token] (así se escucha su respuesta). */
fun rutaSolicitud(nombreUnico: String, token: String): String =
    "/org/freedesktop/portal/desktop/request/${nombreUnico.removePrefix(":").replace('.', '_')}/$token"

fun archivoDeUri(uri: String): File? =
    runCatching { URI(uri) }.getOrNull()?.takeIf { it.scheme == "file" }?.let { File(it.path) }

/**
 * Señal `Response` del portal: 0 = listo (con la uri de la foto); 1 = cancelado; 2 = sin permiso (el usuario dijo
 * que no o cerró el aviso; GNOME lo recuerda y desde ahí responde 2 sin preguntar) o error del portal.
 * Devuelve el resultado final, o el archivo a leer si salió bien.
 */
fun interpretarRespuesta(codigo: Int, uri: String?): Pair<ResultadoCaptura?, File?> = when (codigo) {
    0 -> archivoDeUri(uri ?: "")?.let { null to it }
        ?: (ResultadoCaptura.Fallo("GNOME no me dijo dónde quedó la foto") to null)
    1, 2 -> ResultadoCaptura.Negada to null
    else -> ResultadoCaptura.Fallo("GNOME no pudo tomar la foto (código $codigo)") to null
}

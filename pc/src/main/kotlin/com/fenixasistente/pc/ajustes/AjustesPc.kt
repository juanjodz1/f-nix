package com.fenixasistente.pc.ajustes

import com.fenixasistente.app.activacion.Sensibilidad
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/** Ajustes de Fénix en el PC (~/.config/fenix/ajustes.json). */
data class AjustesPc(
    val nombre: String = "",
    val ciudad: String = "",
    val arrancarConSesion: Boolean = false,
    /** Escuchar «Fénix, despierta» todo el tiempo. */
    val escucharFrase: Boolean = true,
    val sensibilidad: Sensibilidad = Sensibilidad.MEDIA,
    /** Decir las respuestas en voz alta (si no, solo por escrito). */
    val responderEnVoz: Boolean = true,
)

/** Lee los ajustes; si no hay archivo o está dañado, los de fábrica. */
fun cargar(archivo: File): AjustesPc = runCatching {
    val o = Json.parseToJsonElement(archivo.readText()).jsonObject
    AjustesPc(
        nombre = o["nombre"]?.jsonPrimitive?.content.orEmpty(),
        ciudad = o["ciudad"]?.jsonPrimitive?.content.orEmpty(),
        arrancarConSesion = o["arrancarConSesion"]?.jsonPrimitive?.booleanOrNull ?: false,
        escucharFrase = o["escucharFrase"]?.jsonPrimitive?.booleanOrNull ?: true,
        sensibilidad = Sensibilidad.entries.firstOrNull { it.name == o["sensibilidad"]?.jsonPrimitive?.content }
            ?: Sensibilidad.MEDIA,
        responderEnVoz = o["responderEnVoz"]?.jsonPrimitive?.booleanOrNull ?: true,
    )
}.getOrDefault(AjustesPc())

fun guardar(archivo: File, a: AjustesPc) {
    archivo.parentFile?.mkdirs()
    archivo.writeText(buildJsonObject {
        put("nombre", a.nombre); put("ciudad", a.ciudad); put("arrancarConSesion", a.arrancarConSesion)
        put("escucharFrase", a.escucharFrase); put("sensibilidad", a.sensibilidad.name)
        put("responderEnVoz", a.responderEnVoz)
    }.toString())
}

/** El lanzador que GNOME ejecuta al iniciar sesión. */
fun archivoAutoarranque(home: File): File = File(home, ".config/autostart/fenix.desktop")

fun contenidoAutoarranque(repo: File): String = """
    [Desktop Entry]
    Type=Application
    Name=Fénix
    Comment=Asistente Fénix
    Exec=fish ${repo.path}/pc/fenix.fish
    X-GNOME-Autostart-enabled=true
""".trimIndent() + "\n"

/** Crea o borra el lanzador de inicio de sesión. */
fun aplicarAutoarranque(activo: Boolean, home: File, repo: File) {
    val f = archivoAutoarranque(home)
    if (activo) { f.parentFile.mkdirs(); f.writeText(contenidoAutoarranque(repo)) } else f.delete()
}

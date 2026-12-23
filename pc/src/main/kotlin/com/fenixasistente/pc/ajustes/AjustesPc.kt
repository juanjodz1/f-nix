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
    /** Modelo de Claude para el navegador (en la nube). */
    val modeloNube: String = MODELO_NUBE,
    /** Carpeta del vault de Obsidian con las notas y datos de Fénix; vacío = ~/Obsidian/Fénix. */
    val carpetaObsidian: String = "",
    /** Carpeta (en una USB) para las copias de los recuerdos; vacío = sin respaldo en USB. */
    val carpetaRespaldo: String = "",
    /** Escritorio y navegador con la clave de API (pagada aparte) en vez de Claude Code con el plan de Juan. */
    val usarClaveApi: Boolean = false,
)

/** La carpeta del vault: la de Ajustes (con ~ = casa) o ~/Obsidian/Fénix. */
fun carpetaVault(a: AjustesPc, casa: File): File {
    val c = a.carpetaObsidian.trim()
    return if (c.isEmpty()) File(casa, "Obsidian/Fénix") else carpetaEscrita(c, casa)
}

/** La carpeta de respaldo de Ajustes (con ~ = casa), o null si no hay ninguna elegida. */
fun carpetaRespaldo(a: AjustesPc, casa: File): File? =
    a.carpetaRespaldo.trim().takeIf { it.isNotEmpty() }?.let { carpetaEscrita(it, casa) }

private fun carpetaEscrita(c: String, casa: File): File = when {
    c == "~" -> casa
    c.startsWith("~/") -> File(casa, c.removePrefix("~/"))
    else -> File(c)
}

const val MODELO_NUBE = "claude-opus-5-5"

/** Modelos de Claude que se pueden elegir en Ajustes: id → nombre. */
val MODELOS_NUBE = linkedMapOf("claude-opus-5-5" to "Opus 5.5", "claude-sonnet-5-5" to "Sonnet 5.5", "claude-haiku-5-5" to "Haiku 5.5")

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
        modeloNube = o["modeloNube"]?.jsonPrimitive?.content?.takeIf { it in MODELOS_NUBE } ?: MODELO_NUBE,
        carpetaObsidian = o["carpetaObsidian"]?.jsonPrimitive?.content.orEmpty(),
        carpetaRespaldo = o["carpetaRespaldo"]?.jsonPrimitive?.content.orEmpty(),
        usarClaveApi = o["usarClaveApi"]?.jsonPrimitive?.booleanOrNull ?: false,
    )
}.getOrDefault(AjustesPc())

fun guardar(archivo: File, a: AjustesPc) {
    archivo.parentFile?.mkdirs()
    archivo.writeText(buildJsonObject {
        put("nombre", a.nombre); put("ciudad", a.ciudad); put("arrancarConSesion", a.arrancarConSesion)
        put("escucharFrase", a.escucharFrase); put("sensibilidad", a.sensibilidad.name)
        put("responderEnVoz", a.responderEnVoz); put("modeloNube", a.modeloNube)
        put("carpetaObsidian", a.carpetaObsidian); put("carpetaRespaldo", a.carpetaRespaldo)
        put("usarClaveApi", a.usarClaveApi)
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

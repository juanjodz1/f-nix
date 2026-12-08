package com.fenixasistente.app.herramientas

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.provider.MediaStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.Normalizer

/** Quita tildes, mayúsculas y espacios extra: «Cámara» → «camara». */
fun simplificar(t: String): String =
    Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().trim().replace(Regex("\\s+"), " ")

/**
 * Elige la app cuyo nombre encaja mejor: nombre exacto > empieza por > contiene.
 * @param apps pares (nombre visible, paquete).
 */
fun mejorCoincidencia(nombre: String, apps: List<Pair<String, String>>): String? {
    val q = simplificar(nombre).removePrefix("la ").removePrefix("el ").removePrefix("app de ").removePrefix("aplicacion de ")
        .removePrefix("la app de ").trim()
    if (q.isEmpty()) return null
    val s = apps.map { simplificar(it.first) to it.second }
    return s.firstOrNull { it.first == q }?.second
        ?: s.filter { it.first.startsWith(q) }.minByOrNull { it.first.length }?.second
        ?: s.filter { q in it.first }.minByOrNull { it.first.length }?.second
        ?: s.filter { it.first in q && it.first.length >= 3 }.maxByOrNull { it.first.length }?.second
}

/** «sí», «encender» → true; «no», «apagar» → false; otra cosa → null. */
fun interpretarSiNo(t: String): Boolean? = when (simplificar(t)) {
    "si", "encender", "enciende", "prender", "prende", "on", "true", "1" -> true
    "no", "apagar", "apaga", "off", "false", "0" -> false
    else -> null
}

private val PRENDER = setOf("enciende", "enciendeme", "encender", "prende", "prendeme", "prender", "activa", "activar")
private val APAGAR = setOf("apaga", "apagame", "apagar", "apague", "desactiva", "desactivar")

/** Orden corta de linterna: «prende la linterna» → true; «apágala» sin la palabra linterna o preguntas → null. */
fun atajoLinterna(t: String): Boolean? {
    val palabras = simplificar(t).split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
    if ("linterna" !in palabras || palabras.size > 7 || '?' in t) return null
    val prender = palabras.any { it in PRENDER }
    val apagar = palabras.any { it in APAGAR }
    return if (prender == apagar) null else prender
}

class HerramientaLinterna(private val context: Context) : Herramienta {
    override val nombre = "linterna"
    override val descripcion = "Enciende o apaga la linterna del teléfono."
    override val parametros = mapOf("encender" to "si o no")
    override val ejemplos = listOf("Apaga la linterna" to """{"encender": "no"}""")
    override fun atajo(texto: String) = argsAtajo(texto)

    companion object {
        fun argsAtajo(texto: String): JsonObject? =
            atajoLinterna(texto)?.let { JsonObject(mapOf("encender" to JsonPrimitive(if (it) "si" else "no"))) }
    }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val encender = interpretarSiNo(args.texto("encender") ?: "si") ?: true
        return try {
            val cm = context.getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                ?: return ResultadoHerramienta.Error("Este teléfono no tiene linterna.")
            cm.setTorchMode(id, encender)
            ResultadoHerramienta.Ok(if (encender) "Linterna encendida." else "Linterna apagada.")
        } catch (e: Exception) {
            ResultadoHerramienta.Error("No pude usar la linterna.")
        }
    }
}

private val ORDEN_ABRIR = Regex("^(?:f[eé]nix )?(?:abre|abreme|abrir|abri|abra|lanza|inicia) (?:(?:la|el) )?(?:(?:app|aplicacion) (?:de )?)?(.+?)(?: por favor)?$")

/** «Abre la cámara» → «camara». Preguntas, frases largas o con varias órdenes → null (decide el modelo). */
fun atajoAbrirApp(t: String): String? {
    if ('?' in t) return null
    val s = simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    val app = ORDEN_ABRIR.matchEntire(s)?.groupValues?.get(1)?.trim() ?: return null
    val palabras = app.split(" ")
    return if (app.isEmpty() || palabras.size > 3 || "y" in palabras) null else app
}

/** La cámara se abre con su intent propio: el nombre de la app cambia según la marca (Cámara, Camera, Moto Camera…). */
fun esCamara(nombre: String): Boolean =
    simplificar(nombre).removePrefix("la ").removePrefix("el ").trim() in setOf("camara", "camera", "camara de fotos")

/** Con la pantalla bloqueada no se abre nada (Android lo taparía con el bloqueo); se le pide al usuario que desbloquee. */
fun mensajeBloqueado(app: String) = "Desbloquea el celular para abrir $app."

class HerramientaAbrirApp(private val context: Context, private val bloqueado: () -> Boolean = { false }) : Herramienta {
    override val nombre = "abrir_app"
    override val descripcion = "Abre una aplicación instalada en el teléfono."
    override val parametros = mapOf("nombre" to "nombre de la app, p. ej. WhatsApp o Cámara")
    override val ejemplos = listOf("Abre YouTube" to """{"nombre": "YouTube"}""")
    override fun atajo(texto: String) = atajoAbrirApp(texto)?.let { JsonObject(mapOf("nombre" to JsonPrimitive(it))) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val nombre = args.texto("nombre") ?: return ResultadoHerramienta.Error("¿Qué aplicación abro?")
        if (bloqueado()) return ResultadoHerramienta.Error(mensajeBloqueado(if (esCamara(nombre)) "la cámara" else nombre))
        val pm = context.packageManager
        if (esCamara(nombre)) {
            val camara = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (camara.resolveActivity(pm) != null) return lanzar(camara, "la cámara")
        }
        val lanzables = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        val paquete = mejorCoincidencia(nombre, lanzables)
            ?: return ResultadoHerramienta.Error("No encontré la aplicación $nombre.")
        val intent = pm.getLaunchIntentForPackage(paquete)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return ResultadoHerramienta.Error("No pude abrir $nombre.")
        return lanzar(intent, lanzables.first { it.second == paquete }.first)
    }

    private fun lanzar(intent: Intent, etiqueta: String): ResultadoHerramienta = try {
        context.startActivity(intent)
        ResultadoHerramienta.Ok("Abriendo $etiqueta.")
    } catch (e: Exception) {
        ResultadoHerramienta.Error("No pude abrir $etiqueta: ${e.message ?: e.javaClass.simpleName}")
    }
}

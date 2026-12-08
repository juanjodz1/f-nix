package com.fenixasistente.app.voz

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.util.Log
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface ResultadoOido {
    data class Texto(val texto: String) : ResultadoOido
    data object Silencio : ResultadoOido
    data class Error(val mensaje: String) : ResultadoOido
}

/** Escucha una frase y la devuelve como texto. */
interface Oido {
    /** Si en [maxSilencioMs] no empieza a hablar nadie, devuelve [ResultadoOido.Silencio]. */
    suspend fun escuchar(maxSilencioMs: Long): ResultadoOido
    fun cancelar()
}

/** Usa el reconocimiento de voz de Android, pidiéndole que funcione sin internet. */
class OidoAndroid(private val context: Context) : Oido {
    private var reconocedor: SpeechRecognizer? = null
    private var instalados: List<String>? = null     // idiomas sin conexión que dice tener el teléfono
    private var consultado = false
    private var idiomaQueFunciona: String? = null

    /** Marca interna: este idioma no está disponible, hay que probar el siguiente. */
    private object IdiomaNoDisponible

    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = withContext<ResultadoOido>(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return@withContext ResultadoOido.Error("este teléfono no tiene reconocimiento de voz")
        }
        val sr = reconocedor ?: SpeechRecognizer.createSpeechRecognizer(context).also { reconocedor = it }
        if (!consultado) {
            instalados = consultarInstalados(sr)
            consultado = true
            Log.i("Fenix", "Idiomas de voz sin conexión: $instalados")
        }
        val candidatos = (listOfNotNull(idiomaQueFunciona) + candidatosIdioma(instalados)).distinct()
        for (idioma in candidatos) {
            val r = intentar(sr, idioma, maxSilencioMs)
            if (r === IdiomaNoDisponible) continue
            idiomaQueFunciona = idioma
            return@withContext r as ResultadoOido
        }
        pedirDescarga(sr)
        ResultadoOido.Error(
            "falta el español sin conexión (el teléfono tiene: ${instalados?.joinToString().orEmpty().ifEmpty { "ninguno" }}). " +
                "Conéctate a internet un momento y vuelve a intentarlo"
        )
    }

    /** Android 13+: pregunta qué idiomas puede reconocer sin conexión. */
    private suspend fun consultarInstalados(sr: SpeechRecognizer): List<String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return withTimeoutOrNull(2_000) {
            suspendCancellableCoroutine<List<String>?> { cont ->
                sr.checkRecognitionSupport(intentBase(null), context.mainExecutor, object : RecognitionSupportCallback {
                    override fun onSupportResult(soporte: RecognitionSupport) {
                        if (cont.isActive) cont.resume(soporte.installedOnDeviceLanguages)
                    }
                    override fun onError(error: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            }
        }
    }

    /** Android 13+: pide al sistema que descargue el español para usarlo sin conexión (necesita internet). */
    private fun pedirDescarga(sr: SpeechRecognizer) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching { sr.triggerModelDownload(intentBase("es-US")) }
            .onFailure { Log.w("Fenix", "No se pudo pedir la descarga del idioma", it) }
    }

    private fun intentBase(idioma: String?) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        if (idioma != null) putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }

    /** Un intento de escucha con un idioma. Devuelve un [ResultadoOido] o [IdiomaNoDisponible]. */
    private suspend fun intentar(sr: SpeechRecognizer, idioma: String, maxSilencioMs: Long): Any =
        suspendCancellableCoroutine<Any> { cont ->
            var vigilante: Job? = null
            fun terminar(r: Any) {
                vigilante?.cancel()
                if (cont.isActive) cont.resume(r)
            }
            // Si nadie empieza a hablar a tiempo, se corta y cuenta como silencio.
            vigilante = CoroutineScope(cont.context).launch {
                delay(maxSilencioMs)
                sr.cancel()
                terminar(ResultadoOido.Silencio)
            }
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onBeginningOfSpeech() { vigilante?.cancel() }
                override fun onResults(results: Bundle?) {
                    val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    terminar(if (t.isBlank()) ResultadoOido.Silencio else ResultadoOido.Texto(t))
                }
                override fun onError(error: Int) {
                    Log.i("Fenix", "Reconocedor ($idioma): error $error")
                    terminar(if (error in ERRORES_DE_IDIOMA) IdiomaNoDisponible else traducirError(error))
                }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            cont.invokeOnCancellation { vigilante?.cancel(); sr.cancel() }
            sr.startListening(intentBase(idioma))
        }

    override fun cancelar() {
        reconocedor?.cancel()
    }

    private fun traducirError(codigo: Int): ResultadoOido = when (codigo) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ResultadoOido.Silencio
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ResultadoOido.Error("necesito permiso de micrófono")
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            ResultadoOido.Error("el reconocimiento pidió internet; descarga el español sin conexión")
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> ResultadoOido.Error("el reconocedor está ocupado, intenta otra vez")
        SpeechRecognizer.ERROR_AUDIO -> ResultadoOido.Error("no pude usar el micrófono")
        else -> ResultadoOido.Error("el reconocimiento de voz falló (código $codigo)")
    }

    private companion object {
        val ERRORES_DE_IDIOMA = setOf(
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            // Sin paquete local, algunos reconocedores intentan ir a internet y fallan con error de red.
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        )
    }
}

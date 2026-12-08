package com.jarvis.movil.voz

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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

    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido = withContext<ResultadoOido>(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return@withContext ResultadoOido.Error("este teléfono no tiene reconocimiento de voz")
        }
        val sr = reconocedor ?: SpeechRecognizer.createSpeechRecognizer(context).also { reconocedor = it }
        suspendCancellableCoroutine<ResultadoOido> { cont ->
            var vigilante: Job? = null
            fun terminar(r: ResultadoOido) {
                vigilante?.cancel()
                if (cont.isActive) cont.resume(r)
            }
            // Si nadie empieza a hablar a tiempo, se corta y cuenta como silencio.
            vigilante = kotlinx.coroutines.CoroutineScope(cont.context).launch {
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
                override fun onError(error: Int) = terminar(traducirError(error))
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CO")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            cont.invokeOnCancellation { vigilante?.cancel(); sr.cancel() }
            sr.startListening(intent)
        }
    }

    override fun cancelar() {
        reconocedor?.cancel()
    }

    private fun traducirError(codigo: Int): ResultadoOido = when (codigo) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ResultadoOido.Silencio
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ResultadoOido.Error("necesito permiso de micrófono")
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            ResultadoOido.Error("el reconocimiento pidió internet; descarga el español sin conexión")
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            ResultadoOido.Error("falta el paquete de español sin conexión")
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> ResultadoOido.Error("el reconocedor está ocupado, intenta otra vez")
        SpeechRecognizer.ERROR_AUDIO -> ResultadoOido.Error("no pude usar el micrófono")
        else -> ResultadoOido.Error("el reconocimiento de voz falló (código $codigo)")
    }
}

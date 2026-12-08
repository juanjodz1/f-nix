package com.jarvis.movil.voz

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Habla frases en voz alta, una detrás de otra. */
interface Voz {
    fun decir(frase: String)
    /** Espera a que termine de hablar todo lo pendiente. */
    suspend fun esperarFin()
    fun callar()
    var velocidad: Float
}

/** Usa el texto a voz de Android. Prefiere español latino (es-US) y si no, español de España. */
class VozAndroid(context: Context) : Voz {
    private val pendientes = AtomicInteger(0)
    private val enEspera = mutableListOf<String>()   // frases pedidas antes de que el motor estuviera listo
    private var listo = false
    private var contador = 0

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { estado ->
        if (estado == TextToSpeech.SUCCESS) {
            configurarIdioma()
            listo = true
            synchronized(enEspera) { enEspera.forEach(::hablar); enEspera.clear() }
        } else {
            synchronized(enEspera) { pendientes.addAndGet(-enEspera.size); enEspera.clear() }
        }
    }

    override var velocidad: Float = 1f
        set(v) { field = v; tts.setSpeechRate(v) }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { bajar() }
            @Deprecated("Requerido por la API antigua")
            override fun onError(utteranceId: String?) { bajar() }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { bajar() }
        })
    }

    private fun configurarIdioma() {
        for (idioma in listOf(Locale.forLanguageTag("es-US"), Locale.forLanguageTag("es-ES"), Locale.forLanguageTag("es"))) {
            val r = tts.setLanguage(idioma)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) return
        }
    }

    override fun decir(frase: String) {
        pendientes.incrementAndGet()
        synchronized(enEspera) { if (!listo) { enEspera += frase; return } }
        hablar(frase)
    }

    private fun hablar(frase: String) {
        val r = tts.speak(frase, TextToSpeech.QUEUE_ADD, null, "f${contador++}")
        if (r != TextToSpeech.SUCCESS) bajar()
    }

    private fun bajar() { pendientes.updateAndGet { maxOf(0, it - 1) } }

    override suspend fun esperarFin() {
        while (pendientes.get() > 0) delay(50)
    }

    override fun callar() {
        synchronized(enEspera) { enEspera.clear() }
        tts.stop()
        pendientes.set(0)
    }
}

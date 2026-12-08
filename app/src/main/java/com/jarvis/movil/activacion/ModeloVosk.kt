package com.jarvis.movil.activacion

import com.jarvis.movil.llm.ModeloInfo

/** El modelo de Vosk que usa el detector de «Oye Jarvis» (Apache 2.0). Se descarga desde Ajustes. */
object ModeloVosk {
    val ES_PEQUENO = ModeloInfo(
        id = "vosk-es",
        nombre = "Detector «Oye Jarvis» (Vosk español)",
        archivo = "vosk-model-small-es-0.42.zip",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip",
        bytes = 39_817_833L,
        sha256 = "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f",
    )
}

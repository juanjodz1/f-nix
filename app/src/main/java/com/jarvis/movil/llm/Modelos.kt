package com.jarvis.movil.llm

/** Un modelo GGUF que la app sabe usar. */
data class ModeloInfo(
    val id: String,
    val nombre: String,
    val archivo: String,
    val url: String,
    val bytes: Long,
    val sha256: String,
)

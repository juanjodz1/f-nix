package com.fenixasistente.app.llm

/** Un modelo GGUF que la app sabe usar. */
data class ModeloInfo(
    val id: String,
    val nombre: String,
    val archivo: String,
    val url: String,
    val bytes: Long,
    val sha256: String,
)

/**
 * Los modelos que la app usa: probados con la plantilla ChatML y la gramática de herramientas.
 * Solo el 1.5B (Apache 2.0): el 3B tiene licencia no comercial y Fénix tiene compras de apoyo.
 */
object CatalogoModelos {
    val QWEN_1_5B = ModeloInfo(
        id = "qwen2.5-1.5b",
        nombre = "Qwen2.5 1.5B (rápido, recomendado)",
        archivo = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        bytes = 1_117_320_736L,
        sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
    )
    val todos = listOf(QWEN_1_5B)
    val predeterminado = QWEN_1_5B
    fun porId(id: String): ModeloInfo? = todos.firstOrNull { it.id == id }
}

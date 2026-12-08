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

/** Los únicos modelos que la app usa: probados con la plantilla ChatML y la gramática de herramientas. */
object CatalogoModelos {
    val QWEN_1_5B = ModeloInfo(
        id = "qwen2.5-1.5b",
        nombre = "Qwen2.5 1.5B (rápido, recomendado)",
        archivo = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        bytes = 1_117_320_736L,
        sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
    )
    val QWEN_3B = ModeloInfo(
        id = "qwen2.5-3b",
        nombre = "Qwen2.5 3B (más listo, más lento)",
        archivo = "qwen2.5-3b-instruct-q4_k_m.gguf",
        url = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
        bytes = 2_104_932_768L,
        sha256 = "626b4a6678b86442240e33df819e00132d3ba7dddfe1cdc4fbb18e0a9615c62d",
    )
    val todos = listOf(QWEN_1_5B, QWEN_3B)
    val predeterminado = QWEN_1_5B
    fun porId(id: String): ModeloInfo? = todos.firstOrNull { it.id == id }
}

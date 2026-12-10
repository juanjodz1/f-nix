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
    /**
     * Solo para Fénix en el PC (no sale en los Ajustes del celular): ve imágenes y cabe en 8 GB de VRAM.
     * Apache 2.0. Para ver imágenes necesita además [QWEN_VL_7B_VISION].
     */
    val QWEN_VL_7B = ModeloInfo(
        id = "qwen2.5-vl-7b",
        nombre = "Qwen2.5-VL 7B",
        archivo = "Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf",
        url = "https://huggingface.co/ggml-org/Qwen2.5-VL-7B-Instruct-GGUF/resolve/main/Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf",
        bytes = 4_683_072_032L,
        sha256 = "9258bf05b12686d097ff3b6b18d968ab393649780aa2b3cd67fec43d50554392",
    )
    /** El «proyector de visión» (mmproj) de [QWEN_VL_7B]: con él, el modelo puede mirar la pantalla. Solo PC. */
    val QWEN_VL_7B_VISION = ModeloInfo(
        id = "qwen2.5-vl-7b-vision",
        nombre = "Visión de Qwen2.5-VL 7B",
        archivo = "mmproj-Qwen2.5-VL-7B-Instruct-Q8_0.gguf",
        url = "https://huggingface.co/ggml-org/Qwen2.5-VL-7B-Instruct-GGUF/resolve/main/mmproj-Qwen2.5-VL-7B-Instruct-Q8_0.gguf",
        bytes = 853_119_712L,
        sha256 = "2ddb555391bae966e412deab9e07b58afa18bcc06930ba0f1c78a3695ab9e506",
    )
    val todos = listOf(QWEN_1_5B)
    val predeterminado = QWEN_1_5B
    fun porId(id: String): ModeloInfo? = todos.firstOrNull { it.id == id }
}

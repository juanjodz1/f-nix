package com.fenixasistente.app.llm

/** Recibe cada trozo de texto generado (bytes UTF-8 completos). Devuelve false para cortar la generación. */
fun interface ReceptorToken {
    fun recibir(bytes: ByteArray): Boolean
}

/** Lo que necesitamos de llama.cpp. Es una interfaz para poder probar el motor sin la librería nativa. */
interface Nativo {
    /** Carga el modelo. Devuelve un puntero opaco, o 0 si falló. */
    fun cargar(ruta: String, hilos: Int, contexto: Int): Long

    /** Genera texto para [prompt]; si hay [gramatica] (GBNF), la salida la respeta. Devuelve tokens generados (<0 = error). */
    fun generar(ptr: Long, prompt: String, gramatica: String?, maxTokens: Int, receptor: ReceptorToken): Int

    fun liberar(ptr: Long)
}

/** Puente JNI hacia `libfenix_llama.so` (código C++ en app/src/main/cpp/fenix_llama.cpp). */
object LlamaNativo : Nativo {
    init {
        System.loadLibrary("fenix_llama")
    }

    override fun cargar(ruta: String, hilos: Int, contexto: Int): Long = nCargar(ruta, hilos, contexto)
    override fun generar(ptr: Long, prompt: String, gramatica: String?, maxTokens: Int, receptor: ReceptorToken): Int =
        nGenerar(ptr, prompt, gramatica, maxTokens, receptor)
    override fun liberar(ptr: Long) = nLiberar(ptr)

    private external fun nCargar(ruta: String, hilos: Int, contexto: Int): Long
    private external fun nGenerar(ptr: Long, prompt: String, gramatica: String?, maxTokens: Int, receptor: ReceptorToken): Int
    private external fun nLiberar(ptr: Long)
}

package com.fenixasistente.app.voz


/** Habla frases en voz alta, una detrás de otra. */
interface Voz {
    fun decir(frase: String)
    /** Espera a que termine de hablar todo lo pendiente. */
    suspend fun esperarFin()
    fun callar()
    var velocidad: Float
}

/**
 * Si el volumen multimedia está en 0, en vez de hablar vibra (una vez por respuesta) para avisar que Fénix contestó;
 * la respuesta queda escrita en el chat.
 */
class VozConAviso(
    private val base: Voz,
    private val volumenMultimedia: () -> Int,
    private val vibrar: () -> Unit,
) : Voz {
    private var avisado = false

    override fun decir(frase: String) {
        if (volumenMultimedia() > 0) { base.decir(frase); return }
        if (!avisado) { avisado = true; vibrar() }
    }

    override suspend fun esperarFin() {
        base.esperarFin()
        avisado = false
    }

    override fun callar() {
        base.callar()
        avisado = false
    }

    override var velocidad: Float
        get() = base.velocidad
        set(v) { base.velocidad = v }
}

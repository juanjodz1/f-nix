package com.fenixasistente.pc.voz

import java.io.File

/** Piper y su voz para las pruebas de integración (FENIX_PIPER = binario, FENIX_VOZ = .onnx); null si faltan. */
val piperDePrueba: Pair<File, File>? = run {
    val p = System.getenv("FENIX_PIPER")?.let(::File)
    val v = System.getenv("FENIX_VOZ")?.let(::File)
    if (p?.canExecute() == true && v?.isFile == true) p to v else null
}

/** Dice [texto] con Piper y lo devuelve a 16 kHz (de 22 050 Hz, interpolación lineal). */
fun decirConPiper(texto: String): ShortArray {
    val (piper, voz) = piperDePrueba!!
    val p = ProcessBuilder(piper.path, "--model", voz.path, "--output_raw", "-q")
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
    p.outputStream.use { it.write((texto + "\n").toByteArray()) }
    val b = p.inputStream.readBytes()
    p.waitFor()
    val origen = ShortArray(b.size / 2) { ((b[2 * it].toInt() and 0xFF) or (b[2 * it + 1].toInt() shl 8)).toShort() }
    return remuestrear(origen, 22_050, 16_000)
}

fun remuestrear(m: ShortArray, de: Int, a: Int): ShortArray {
    val n = (m.size.toLong() * a / de).toInt()
    return ShortArray(n) { i ->
        val x = i.toDouble() * de / a
        val j = x.toInt().coerceAtMost(m.size - 2)
        val f = x - j
        (m[j] * (1 - f) + m[j + 1] * f).toInt().toShort()
    }
}

package com.fenixasistente.pc.voz

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Muestras PCM de 16 bits, mono, como archivo WAV (cabecera de 44 bytes). */
fun wav(muestras: ShortArray, hz: Int = 16_000): ByteArray {
    val datos = muestras.size * 2
    val b = ByteBuffer.allocate(44 + datos).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + datos).put("WAVE".toByteArray())
    b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(hz).putInt(hz * 2).putShort(2).putShort(16)
    b.put("data".toByteArray()).putInt(datos)
    for (m in muestras) b.putShort(m)
    return b.array()
}

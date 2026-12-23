package com.fenixasistente.app.panel

// Todo inventado: el repositorio es público.
const val BORRADOR_PRUEBA = "FECHA: 2026-12-23\r\nPANEL: AbCdEfGhIjKlMnOp\r\n\r\nPARA LEER:\r\nHoy sale «La cinta»\r\n a las 6. Nada urgente.\r\n\r\n" +
    "DATOS:\r\nResumen: Hoy salen dos videos.\r\n\r\nAvisos:\r\n- Proyecto B: un video sigue con 0 vistas.\r\n"

fun borradorDel(dia: Int) = BORRADOR_PRUEBA.replace("2026-12-23", "2026-12-%02d".format(dia))

/** Cifrador de mentira para las pruebas (Android Keystore no existe fuera del teléfono): invierte y suma 1. */
class CifradorFalso : Cifrador {
    override fun cifrar(datos: ByteArray) = datos.reversedArray().map { (it + 1).toByte() }.toByteArray()
    override fun descifrar(datos: ByteArray) = datos.map { (it - 1).toByte() }.toByteArray().reversedArray()
}

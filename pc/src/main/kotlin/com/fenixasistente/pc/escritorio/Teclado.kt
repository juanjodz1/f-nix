package com.fenixasistente.pc.escritorio

import java.util.Locale

/** Teclas con nombre (como las escribe Claude: «Return», «ctrl», «Page_Down») → keysym de X11. */
private val NOMBRES: Map<String, Int> = buildMap {
    put("return", 0xff0d); put("enter", 0xff0d); put("tab", 0xff09); put("escape", 0xff1b); put("esc", 0xff1b)
    put("backspace", 0xff08); put("delete", 0xffff); put("del", 0xffff); put("home", 0xff50); put("end", 0xff57)
    put("left", 0xff51); put("up", 0xff52); put("right", 0xff53); put("down", 0xff54)
    put("page_up", 0xff55); put("prior", 0xff55); put("pageup", 0xff55)
    put("page_down", 0xff56); put("next", 0xff56); put("pagedown", 0xff56)
    put("insert", 0xff63); put("space", 0x20); put("menu", 0xff67); put("print", 0xff61)
    for (i in 1..12) put("f$i", 0xffbe + i - 1)
    for (n in listOf("ctrl", "control", "control_l")) put(n, 0xffe3)
    for (n in listOf("shift", "shift_l")) put(n, 0xffe1)
    for (n in listOf("alt", "alt_l")) put(n, 0xffe9)
    for (n in listOf("super", "super_l", "meta", "win", "cmd")) put(n, 0xffeb)
}

/** Keysym X11 de una tecla con nombre o de un solo carácter ASCII (letras en minúscula); null si no se conoce. */
fun keysymTecla(nombre: String): Int? {
    NOMBRES[nombre.lowercase(Locale.ROOT)]?.let { return it }
    if (nombre.length == 1 && nombre[0].code in 0x21..0x7e) return nombre[0].lowercaseChar().code
    return null
}

/** «ctrl+shift+s» → [Control_L, Shift_L, s]; null si alguna parte no se conoce. «ctrl++» = ctrl y «+». */
fun combo(texto: String): List<Int>? {
    val t = texto.trim()
    if (t.isEmpty()) return null
    val partes = if (t == "+") listOf("+") else if (t.endsWith("++")) t.dropLast(2).split('+') + "+" else t.split('+')
    return partes.map { keysymTecla(it.trim()) ?: return null }
}

/** Un pedazo de texto para escribir: con teclas (ASCII) o pegado por el portapapeles (lo demás). */
sealed interface Trozo {
    data class Teclas(val keysyms: List<Int>) : Trozo
    data class Pegar(val texto: String) : Trozo
}

/** ASCII imprimible, \n (Return) y \t (Tab) van como teclas; cada tramo seguido de no-ASCII va como [Trozo.Pegar]. */
fun trozosDeTexto(texto: String): List<Trozo> {
    val res = mutableListOf<Trozo>()
    val teclas = mutableListOf<Int>()
    val pegar = StringBuilder()
    fun cerrarTeclas() { if (teclas.isNotEmpty()) { res += Trozo.Teclas(teclas.toList()); teclas.clear() } }
    fun cerrarPegar() { if (pegar.isNotEmpty()) { res += Trozo.Pegar(pegar.toString()); pegar.clear() } }
    for (c in texto) {
        val k = when {
            c == '\n' -> 0xff0d
            c == '\t' -> 0xff09
            c.code in 0x20..0x7e -> c.code
            else -> null
        }
        if (k != null) { cerrarPegar(); teclas += k } else { cerrarTeclas(); pegar.append(c) }
    }
    cerrarTeclas(); cerrarPegar()
    return res
}

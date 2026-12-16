package com.fenixasistente.pc.escritorio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TecladoTest {
    private fun ks(s: String) = s.map { it.code }

    @Test fun comboCtrlS() = assertEquals(listOf(0xffe3, 0x73), combo("ctrl+s"))
    @Test fun comboAltTab() = assertEquals(listOf(0xffe9, 0xff09), combo("alt+Tab"))
    @Test fun comboMayusculasYAlias() {
        assertEquals(listOf(0xffe3, 0xffe1, 0x74), combo("Control+Shift+T"))
        assertEquals(listOf(0xffeb), combo("super"))
        assertEquals(listOf(0xff0d), combo("enter"))
    }
    @Test fun comboDesconocido() = assertNull(combo("ctrl+nada"))
    @Test fun teclasConNombre() {
        assertEquals(0xff0d, keysymTecla("Return"))
        assertEquals(0xffc2, keysymTecla("F5"))
        assertEquals(0xff56, keysymTecla("Page_Down"))
        assertEquals(0x61, keysymTecla("A"))
        assertNull(keysymTecla("Nada"))
    }
    @Test fun trozosSoloAscii() =
        assertEquals(listOf(Trozo.Teclas(ks("Hola 1") + 0xff0d)), trozosDeTexto("Hola 1\n"))
    @Test fun trozosConTildes() = assertEquals(
        listOf(Trozo.Teclas(ks("ma")), Trozo.Pegar("ñ"), Trozo.Teclas(ks("ana s")), Trozo.Pegar("í")),
        trozosDeTexto("mañana sí"),
    )
    @Test fun trozoEmoji() = assertEquals(listOf(Trozo.Teclas(ks("ok ")), Trozo.Pegar("🔥")), trozosDeTexto("ok 🔥"))
    @Test fun tabulador() = assertEquals(listOf(Trozo.Teclas(listOf(0x61, 0xff09))), trozosDeTexto("a\t"))
}

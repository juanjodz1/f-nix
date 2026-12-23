package com.fenixasistente.app.panel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class CuentaPanelTest {
    private val contexto: Context = ApplicationProvider.getApplicationContext()
    private val prefs = contexto.getSharedPreferences(ARCHIVO_CUENTA_PANEL, Context.MODE_PRIVATE)

    @Test fun apagadaPorDefecto() {
        val c = CuentaPanel(prefs, CifradorFalso())
        assertFalse(c.activa)
        assertNull(c.leer())
    }

    @Test fun guardaCifradoYLoRecupera() {
        val c = CuentaPanel(prefs, CifradorFalso())
        c.guardar("  alguien@example.com ", "abcd efgh ijkl mnop")
        assertTrue(c.activa)
        assertEquals(CuentaCorreo("alguien@example.com", "abcdefghijklmnop"), c.leer())
        // En disco no queda ni el correo ni la contraseña en claro.
        val guardado = prefs.all.values.joinToString() + File(contexto.dataDir, "shared_prefs").walk().filter { it.isFile }
            .joinToString { it.readText() }
        assertFalse(guardado, "alguien" in guardado)
        assertFalse(guardado, "abcdefghijklmnop" in guardado || "abcd" in guardado)
    }

    @Test fun borrarLaApaga() {
        val c = CuentaPanel(prefs, CifradorFalso())
        c.guardar("alguien@example.com", "abcdefghijklmnop")
        c.borrar()
        assertFalse(c.activa)
        assertNull(c.leer())
    }

    @Test fun siNoSePuedeDescifrarEsComoSiNoHubiera() {
        CuentaPanel(prefs, CifradorFalso()).guardar("alguien@example.com", "abcdefghijklmnop")
        val rota = object : Cifrador {
            override fun cifrar(datos: ByteArray) = datos
            override fun descifrar(datos: ByteArray): ByteArray = throw javax.crypto.AEADBadTagException()
        }
        val c = CuentaPanel(prefs, rota)
        assertNull(c.leer())
        // Una sola idea de «activa»: la que se puede descifrar. La guardada que ya no se lee se avisa aparte.
        assertFalse(c.activa)
        assertTrue(c.ilegible)
        assertFalse(CuentaPanel(prefs, CifradorFalso()).ilegible)
    }

    @Test fun laCuentaNoSeMuestraEnRegistros() {
        val texto = CuentaCorreo("alguien@example.com", "abcdefghijklmnop").toString()
        assertFalse(texto, "abcdefghijklmnop" in texto || "alguien" in texto)
    }

    @Test fun validaLoQueSeEscribe() {
        assertTrue(cuentaValida("alguien@example.com", "abcd efgh ijkl mnop"))
        assertFalse(cuentaValida("sin-arroba", "abcdefghijklmnop"))
        assertFalse(cuentaValida("alguien@example.com", "corta"))
        assertFalse(cuentaValida("alguien@example.com", ""))
    }
}

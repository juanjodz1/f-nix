package com.fenixasistente.pc.sistema

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AtajoGnomeTest {
    private val esquema = "org.gnome.settings-daemon.plugins.media-keys"

    @Test fun agregaLaRuta() {
        assertEquals("['$RUTA_ATAJO']", agregarRuta("@as []", RUTA_ATAJO))
        assertEquals("['/a/', '$RUTA_ATAJO']", agregarRuta("['/a/']", RUTA_ATAJO))
        assertEquals("['/a/', '/b/', '$RUTA_ATAJO']", agregarRuta("['/a/', '/b/']\n", RUTA_ATAJO))
        assertEquals("['/a/', '$RUTA_ATAJO']", agregarRuta("['/a/', '$RUTA_ATAJO']", RUTA_ATAJO))
    }

    @Test fun creaElAtajo() = runBlocking {
        val c = ComandosFalsos(mapOf("gsettings get $esquema custom-keybindings" to ok("@as []")))
        val llamadas = c.llamadas
        val conOk = object : Comandos {
            override suspend fun correr(vararg args: String): Salida {
                c.correr(*args)
                return if (args[1] == "get") ok("@as []") else ok()
            }
        }
        assertTrue(crearAtajo(conOk))
        val sets = llamadas.filter { it[1] == "set" }
        assertTrue(sets.toString(), sets.any { it == listOf("gsettings", "set", esquema, "custom-keybindings", "['$RUTA_ATAJO', '$RUTA_ATAJO_GRANDE']") })
        val propio = "$esquema.custom-keybinding:$RUTA_ATAJO"
        assertTrue(sets.any { it == listOf("gsettings", "set", propio, "binding", "<Super>f") })
        assertTrue(sets.any { it == listOf("gsettings", "set", propio, "name", "Hablar con Fénix") })
        assertTrue(sets.any { it == listOf("gsettings", "set", propio, "command", COMANDO_ATAJO) })
    }

    @Test fun creaElAtajoDeLaPantallaGrande() = runBlocking {
        val llamadas = mutableListOf<List<String>>()
        val conOk = object : Comandos {
            override suspend fun correr(vararg args: String): Salida {
                llamadas += args.toList()
                return if (args[1] == "get") ok("['/otro/']") else ok()
            }
        }
        assertTrue(crearAtajo(conOk))
        val propio = "$esquema.custom-keybinding:$RUTA_ATAJO_GRANDE"
        assertTrue(llamadas.any { it == listOf("gsettings", "set", propio, "binding", "<Super>j") })
        assertTrue(llamadas.any { it == listOf("gsettings", "set", propio, "name", "Pantalla grande de Fénix") })
        val comando = llamadas.single { it.take(4) == listOf("gsettings", "set", propio, "command") }[4]
        assertTrue(comando, comando.contains("fenix/grande"))
        assertTrue(llamadas.any { it == listOf("gsettings", "set", esquema, "custom-keybindings", "['/otro/', '$RUTA_ATAJO', '$RUTA_ATAJO_GRANDE']") })
    }

    @Test fun sinGsettingsFalla() = runBlocking {
        assertFalse(crearAtajo(ComandosFalsos()))
    }
}

package com.fenixasistente.pc.herramientas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SteamTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun manifiesto(biblioteca: File, appid: String, nombre: String) {
        File(biblioteca, "steamapps").mkdirs()
        File(biblioteca, "steamapps/appmanifest_$appid.acf").writeText(
            "\"AppState\"\n{\n\t\"appid\"\t\t\"$appid\"\n\t\"universe\"\t\t\"1\"\n\t\"name\"\t\t\"$nombre\"\n}\n",
        )
    }

    private fun dosBibliotecas(): File {
        val a = tmp.newFolder("raiz")
        val b = tmp.newFolder("disco2")
        manifiesto(a, "730", "Counter-Strike 2")
        manifiesto(b, "1145360", "Hades")
        File(a, "steamapps/libraryfolders.vdf").writeText(
            "\"libraryfolders\"\n{\n\t\"0\"\n\t{\n\t\t\"path\"\t\t\"${a.path}\"\n\t}\n\t\"1\"\n\t{\n\t\t\"path\"\t\t\"${b.path}\"\n\t}\n}\n",
        )
        return a
    }

    @Test fun leeJuegosDeVariasBibliotecas() {
        assertEquals(
            setOf(JuegoSteam("730", "Counter-Strike 2"), JuegoSteam("1145360", "Hades")),
            leerJuegosSteam(listOf(dosBibliotecas())).toSet(),
        )
    }

    @Test fun descartaHerramientasDeSteam() {
        val a = dosBibliotecas()
        manifiesto(a, "2805730", "Proton 9.0")
        manifiesto(a, "1628350", "Steam Linux Runtime 3.0 (sniper)")
        manifiesto(a, "228980", "Steamworks Common Redistributables")
        assertEquals(setOf("730", "1145360"), leerJuegosSteam(listOf(a)).map { it.appid }.toSet())
    }

    @Test fun sinDuplicadosNiErrores() {
        val a = dosBibliotecas()
        File(a, "steamapps/appmanifest_99.acf").writeText("")
        val juegos = leerJuegosSteam(listOf(a, a, File(tmp.root, "no-existe")))
        assertEquals(listOf("1145360", "730"), juegos.map { it.appid }.sorted())
    }

    @Test fun carpetasSteamSoloLasQueExisten() {
        val home = tmp.newFolder("home")
        val flatpak = File(home, ".var/app/com.valvesoftware.Steam/.local/share/Steam").apply { mkdirs() }
        assertEquals(listOf(flatpak), carpetasSteam(home.path))
    }

    @Test fun buscaIgnorandoSignosYTildes() {
        val j = listOf(JuegoSteam("730", "Counter-Strike 2"), JuegoSteam("1", "Pokémon Legends"), JuegoSteam("2", "Hades"))
        assertEquals("730", buscarJuego("counter strike", j)?.appid)
        assertEquals("1", buscarJuego("pokemon legends", j)?.appid)
        assertEquals("2", buscarJuego("HADES", j)?.appid)
        assertNull(buscarJuego("minecraft", j))
    }
}

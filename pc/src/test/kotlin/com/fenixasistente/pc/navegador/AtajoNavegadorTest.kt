package com.fenixasistente.pc.navegador

import com.fenixasistente.app.idioma.Idioma
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AtajoNavegadorTest {
    private fun tarea(t: String, i: Idioma) = atajoNavegador(t, i)?.get("tarea")?.jsonPrimitive?.content

    @Test fun coincidenEnCuatroIdiomas() {
        val si = mapOf(
            Idioma.ES to listOf("usa el navegador para buscar vuelos a Bogotá", "entra a wikipedia y busca Cali", "navega a youtube.com",
                "juega 2048", "Fénix, juega al ajedrez", "entra a la página de la DIAN y busca el RUT", "juega wordle"),
            Idioma.IT to listOf("usa il browser per cercare voli", "gioca a 2048"),
            Idioma.FR to listOf("utilise le navigateur pour chercher un vol", "joue à 2048"),
            Idioma.EN to listOf("use the browser to find flights", "go to wikipedia and search Cali", "play 2048", "go to amazon.com and find a mouse", "play chess online"),
        )
        for ((i, frases) in si) for (f in frases) assertEquals(f, f.removePrefix("Fénix, "), tarea(f, i))
    }

    @Test fun noRobaOtrasOrdenes() {
        val no = mapOf(
            Idioma.ES to listOf("pon música", "abre firefox", "busca vuelos a Bogotá", "juega el América hoy?", "navega",
                "ve a mis descargas y borra el zip", "entra a la carpeta documentos y busca la factura", "juega 3 veces"),
            Idioma.EN to listOf("play", "play some music", "play the next song", "go to sleep", "play Maroon 5", "play Blink 182",
                "play 50 Cent", "play U2", "play track 3", "go to my downloads and delete the installer"),
            Idioma.IT to listOf("riproduci", "gioca la Juve oggi?"),
            Idioma.FR to listOf("joue de la musique", "joue Maroon 5"),
        )
        for ((i, frases) in no) for (f in frases) assertNull(f, tarea(f, i))
    }
}

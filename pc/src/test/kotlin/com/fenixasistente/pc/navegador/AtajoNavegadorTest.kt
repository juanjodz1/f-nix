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
                "juega 2048", "Fénix, juega al ajedrez"),
            Idioma.IT to listOf("usa il browser per cercare voli", "gioca a 2048"),
            Idioma.FR to listOf("utilise le navigateur pour chercher un vol", "joue à 2048"),
            Idioma.EN to listOf("use the browser to find flights", "go to wikipedia and search Cali", "play 2048"),
        )
        for ((i, frases) in si) for (f in frases) assertEquals(f, f.removePrefix("Fénix, "), tarea(f, i))
    }

    @Test fun noRobaOtrasOrdenes() {
        val no = mapOf(
            Idioma.ES to listOf("pon música", "abre firefox", "busca vuelos a Bogotá", "juega el América hoy?", "navega"),
            Idioma.EN to listOf("play", "play some music", "play the next song", "go to sleep"),
            Idioma.IT to listOf("riproduci", "gioca la Juve oggi?"),
            Idioma.FR to listOf("joue de la musique"),
        )
        for ((i, frases) in no) for (f in frases) assertNull(f, tarea(f, i))
    }
}

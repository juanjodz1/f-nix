package com.fenixasistente.pc

import com.fenixasistente.app.asistente.Asistente
import com.fenixasistente.app.asistente.EventoTurno
import com.fenixasistente.app.herramientas.ClienteRed
import com.fenixasistente.app.herramientas.HerramientaCalcular
import com.fenixasistente.app.herramientas.HerramientaClima
import com.fenixasistente.app.herramientas.HerramientaRecordatorio
import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.llm.CatalogoModelos
import com.fenixasistente.pc.datos.AlmacenJson
import com.fenixasistente.pc.herramientas.HerramientaAbrirApp
import com.fenixasistente.pc.herramientas.HerramientaMusica
import com.fenixasistente.pc.herramientas.HerramientaVolumen
import com.fenixasistente.pc.motor.LanzadorReal
import com.fenixasistente.pc.motor.MotorServidor
import com.fenixasistente.pc.sistema.ComandosFalsos
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * El asistente del PC con llama-server y el modelo de verdad. Se salta sin las variables:
 *   FENIX_SERVIDOR=~/.local/share/fenix/llama/llama-server
 *   FENIX_MODELO_PC=~/.local/share/fenix/modelos/Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf
 * Las herramientas no hacen nada (y sin atajos): solo se comprueba qué elige el MODELO.
 */
class AsistentePcIntegracionTest {
    companion object {
        private val servidor = System.getenv("FENIX_SERVIDOR")
        private val modelo = System.getenv("FENIX_MODELO_PC")
        private val motor by lazy {
            MotorServidor({ File(servidor!!) }, { File(modelo!!) }, { null }, { CatalogoModelos.QWEN_VL_7B },
                LanzadorReal(Files.createTempFile("llama", ".log").toFile()), OkHttpClient(), GlobalScope)
        }

        @JvmStatic @AfterClass fun apagar() { if (!servidor.isNullOrEmpty()) motor.liberar(); Thread.sleep(500) }
    }

    /** La herramienta real (nombre, descripción, ejemplos) pero sin efectos ni atajo. */
    private class SinEfecto(real: Herramienta) : Herramienta by real {
        override fun atajo(texto: String): JsonObject? = null
        override suspend fun ejecutar(args: JsonObject) = ResultadoHerramienta.Ok("hecho")
    }

    private val herramientas by lazy {
        val c = ComandosFalsos()
        val almacen = AlmacenJson(Files.createTempFile("datos", ".json").toFile().apply { delete() })
        listOf(
            HerramientaVolumen(c), HerramientaAbrirApp({ emptyList() }, c), HerramientaMusica(c), HerramientaCalcular(),
            HerramientaRecordatorio(almacen.recordatorios, { true }), HerramientaClima(ClienteRed(), { "" }),
        ).map(::SinEfecto)
    }

    /** Qué herramienta usó el modelo para [frase] (null = respondió sin herramienta) y cuánto tardó. */
    private fun elegida(frase: String): Pair<String?, Long> = runBlocking {
        assumeTrue(!servidor.isNullOrEmpty() && !modelo.isNullOrEmpty())
        val inicio = System.currentTimeMillis()
        val eventos = Asistente(motor, herramientas, memoria = { emptyList() }, hayInternet = { true }).turno(frase).toList()
        val ms = System.currentTimeMillis() - inicio
        val nombre = eventos.filterIsInstance<EventoTurno.UsandoHerramienta>().firstOrNull()?.nombre
        println("«$frase» → ${nombre ?: "(sin herramienta)"} en $ms ms")
        nombre to ms
    }

    @Test fun volumen() {
        val (h, ms) = elegida("sube el volumen")
        assertEquals("volumen", h)
        println("Tiempo de «sube el volumen» por el modelo: $ms ms (objetivo < 3000 en la GTX 1070)")
        assertEquals("volumen", elegida("pon el volumen al 40").first)
    }
    @Test fun abrirApp() = assertEquals("abrir_app", elegida("abre Firefox").first)
    @Test fun musica() {
        assertEquals("musica", elegida("pausa la música").first)
        assertEquals("musica", elegida("¿qué canción suena?").first)
    }
    @Test fun recordatorio() = assertEquals("recordatorio", elegida("recuérdame en 20 minutos apagar la estufa").first)
    @Test fun calcular() = assertEquals("calcular", elegida("cuánto es 15 por 23").first)
    @Test fun clima() = assertEquals("clima", elegida("¿qué clima hace en Cali?").first)
    @Test fun charla() = assertEquals(null, elegida("hola, ¿cómo estás?").first)
}

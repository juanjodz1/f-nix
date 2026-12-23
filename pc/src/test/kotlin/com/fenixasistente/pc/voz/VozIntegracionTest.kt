package com.fenixasistente.pc.voz

import com.fenixasistente.app.voz.ResultadoOido
import com.fenixasistente.pc.motor.LanzadorWhisper
import com.fenixasistente.pc.motor.ServidorLocal
import com.fenixasistente.pc.sistema.CanalAudio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * De punta a punta con los programas de verdad: Piper dice «sube el volumen», whisper-server lo transcribe.
 * Se salta sin FENIX_WHISPER, FENIX_WHISPER_MODELO, FENIX_PIPER y FENIX_VOZ.
 */
class VozIntegracionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun piperDiceYWhisperEntiende() = runBlocking {
        val whisper = System.getenv("FENIX_WHISPER")?.let(::File)
        val modelo = System.getenv("FENIX_WHISPER_MODELO")?.let(::File)
        assumeTrue(whisper?.canExecute() == true && modelo?.isFile == true && piperDePrueba != null)

        var t = System.currentTimeMillis()
        fun parcial(que: String) { val ahora = System.currentTimeMillis(); println("$que: ${ahora - t} ms"); t = ahora }

        val voz = decirConPiper("Sube el volumen.")
        parcial("piper")
        val audio = silencio(0.5) + voz + silencio(2.0)
        val fuente = FuenteFalsa(audio)
        val canal = object : CanalAudio {
            override suspend fun leer(buffer: ShortArray) = fuente.leer(buffer)
            override fun close() {}
        }
        val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val cliente = OkHttpClient()
        val ruta = com.fenixasistente.pc.motor.rutaSecreta()
        val servidor = ServidorLocal(
            "whisper-server",
            LanzadorWhisper(whisper!!, modelo!!, File(tmp.root, "whisper.log"), File(tmp.root, "whisper.pid"), ruta),
            cliente, alcance, esperaArranqueMs = 120_000, prefijo = ruta,
        )
        try {
            servidor.asegurar()
            parcial("arranque de whisper-server")
            val r = OidoWhisper({ canal }, servidor, cliente).escuchar(3000)
            parcial("grabar + transcribir")
            println("whisper oyó: $r")
            assertTrue("$r", r is ResultadoOido.Texto && r.texto.lowercase().contains("volumen"))
        } finally {
            servidor.liberar()
            alcance.cancel()
        }
    }
}

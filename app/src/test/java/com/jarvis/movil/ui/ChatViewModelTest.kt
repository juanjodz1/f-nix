package com.jarvis.movil.ui

import com.jarvis.movil.asistente.EventoTurno
import com.jarvis.movil.voz.Oido
import com.jarvis.movil.voz.ResultadoOido
import com.jarvis.movil.voz.Voz
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oído falso: devuelve resultados guionados y apunta con qué tiempo de silencio se le llamó. */
class OidoFalso(vararg resultados: ResultadoOido) : Oido {
    private val cola = ArrayDeque(resultados.toList())
    val llamadas = mutableListOf<Long>()
    override suspend fun escuchar(maxSilencioMs: Long): ResultadoOido {
        llamadas += maxSilencioMs
        return cola.removeFirstOrNull() ?: ResultadoOido.Silencio
    }
    override fun cancelar() {}
}

class VozFalsa : Voz {
    val dicho = mutableListOf<String>()
    override var velocidad: Float = 1f
    override fun decir(frase: String) { dicho += frase }
    override suspend fun esperarFin() {}
    override fun callar() {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private fun crear(oido: Oido, voz: Voz, alcance: TestScope) = ChatViewModel(
        oido = oido, voz = voz,
        responder = { t -> flowOf(EventoTurno.Fragmento("Dijiste: "), EventoTurno.Fragmento("$t."), EventoTurno.Fin) },
        segundosConversacion = { 7 },
        alcance = alcance.backgroundScope,
    )

    @Test
    fun respondeYSigueEscuchando7Segundos() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso(ResultadoOido.Texto("hola"), ResultadoOido.Silencio)
        val voz = VozFalsa()
        val vm = crear(oido, voz, this)
        vm.microfono(); advanceUntilIdle()
        assertEquals(listOf("Dijiste: hola."), voz.dicho)
        assertEquals(7000L, oido.llamadas[1])
        assertEquals(listOf(true, false), vm.estado.value.mensajes.map { it.deJuan })
    }

    @Test
    fun silencioTrasRespuestaVuelveAListo() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso(ResultadoOido.Texto("hola"), ResultadoOido.Silencio)
        val vm = crear(oido, VozFalsa(), this)
        vm.microfono(); advanceUntilIdle()
        assertEquals("listo", vm.estado.value.estado)
        assertEquals(2, oido.llamadas.size)
        assertFalse(vm.estado.value.escuchando)
    }

    @Test
    fun errorDelReconocedorSeMuestraYNoQuedaEscuchando() = runTest(UnconfinedTestDispatcher()) {
        val vm = crear(OidoFalso(ResultadoOido.Error("sin red")), VozFalsa(), this)
        vm.microfono(); advanceUntilIdle()
        assertTrue(vm.estado.value.estado.contains("sin red"))
        assertFalse(vm.estado.value.escuchando)
    }

    @Test
    fun silencioAlPrimerIntentoDiceNoTeEscuche() = runTest(UnconfinedTestDispatcher()) {
        val vm = crear(OidoFalso(ResultadoOido.Silencio), VozFalsa(), this)
        vm.microfono(); advanceUntilIdle()
        assertEquals("no te escuché", vm.estado.value.estado)
    }

    @Test
    fun textoEscritoSeRespondeSinVolverAEscuchar() = runTest(UnconfinedTestDispatcher()) {
        val oido = OidoFalso()
        val voz = VozFalsa()
        val vm = crear(oido, voz, this)
        vm.enviarTexto("qué tal"); advanceUntilIdle()
        assertEquals(listOf("Dijiste: qué tal."), voz.dicho)
        assertEquals(0, oido.llamadas.size)
    }

    @Test
    fun muestraLaHerramientaQueEstaUsando() = runTest(UnconfinedTestDispatcher()) {
        val seguir = CompletableDeferred<Unit>()
        val vm = ChatViewModel(
            oido = OidoFalso(), voz = VozFalsa(),
            responder = {
                flow {
                    emit(EventoTurno.UsandoHerramienta("calcular"))
                    seguir.await()
                    emit(EventoTurno.Fragmento("Listo."))
                    emit(EventoTurno.Fin)
                }
            },
            segundosConversacion = { 7 }, alcance = backgroundScope,
        )
        vm.enviarTexto("15 por 23")
        assertEquals("usando calcular…", vm.estado.value.estado)
        seguir.complete(Unit); advanceUntilIdle()
        assertEquals("listo", vm.estado.value.estado)
    }

    @Test
    fun permisoDenegadoLoDice() = runTest(UnconfinedTestDispatcher()) {
        val vm = crear(OidoFalso(), VozFalsa(), this)
        vm.permisoDenegado()
        assertEquals("necesito permiso de micrófono", vm.estado.value.estado)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelSinModeloTest {
    @Test
    fun sinModeloAvisaQueFaltaDescargarlo() = runTest(UnconfinedTestDispatcher()) {
        val vm = ChatViewModel(
            oido = OidoFalso(), voz = VozFalsa(), responder = { flowOf() }, segundosConversacion = { 7 },
            faltaModelo = { true }, alcance = backgroundScope,
        )
        assertEquals("falta descargar el modelo (toca ⚙)", vm.estado.value.estado)
    }

    @Test
    fun alVolverConElModeloYaDescargadoQuitaElAviso() = runTest(UnconfinedTestDispatcher()) {
        var falta = true
        val vm = ChatViewModel(
            oido = OidoFalso(), voz = VozFalsa(), responder = { flowOf() }, segundosConversacion = { 7 },
            faltaModelo = { falta }, alcance = backgroundScope,
        )
        falta = false
        vm.revisarModelo()
        assertEquals("listo", vm.estado.value.estado)
    }
}

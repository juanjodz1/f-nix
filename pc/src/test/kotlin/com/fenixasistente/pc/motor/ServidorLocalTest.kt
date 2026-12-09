package com.fenixasistente.pc.motor

import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServidorLocalTest {
    private val web = MockWebServer()
    private var sano = true

    private class ProcesoFalso(override val puerto: Int) : ProcesoServidor {
        @Volatile override var vivo = true
        override fun detener() { vivo = false }
    }

    private val procesos = mutableListOf<ProcesoFalso>()

    private fun servidor(inactividadMs: Long = 60_000) = ServidorLocal(
        "prueba", { _ -> ProcesoFalso(web.port).also { procesos += it } }, OkHttpClient(), GlobalScope,
        sondeoMs = 10, esperaArranqueMs = 300, inactividadMs = inactividadMs,
    )

    init {
        web.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (sano) MockResponse().setBody("{\"status\":\"ok\"}") else MockResponse().setResponseCode(503)
        }
    }

    @After fun cerrar() = web.shutdown()

    @Test fun arrancaYDevuelveElPuerto() = runBlocking {
        val s = servidor()
        assertEquals(web.port, s.asegurar())
        assertEquals(web.port, s.asegurar())
        assertEquals(1, procesos.size)
        assertTrue(s.vivo)
    }

    @Test fun sinSaludDevuelveNullYDetiene() = runBlocking {
        sano = false
        val s = servidor()
        assertNull(s.asegurar())
        assertFalse(procesos.single().vivo)
    }

    @Test fun cancelarMientrasArrancaNoDejaHuerfano() = runBlocking {
        sano = false // nunca responde: sigue «cargando el modelo»
        val s = servidor()
        val espera = launch { s.asegurar() }
        while (procesos.isEmpty()) delay(5)
        delay(50)
        espera.cancelAndJoin()
        assertFalse("el whisper-server a medio arrancar se detiene", procesos.single().vivo)
    }

    @Test fun procesoMuertoSeReemplaza() = runBlocking {
        val s = servidor()
        s.asegurar()
        procesos[0].vivo = false
        assertEquals(web.port, s.asegurar())
        assertEquals(2, procesos.size)
    }

    @Test fun seLiberaTrasInactividad() = runBlocking {
        val s = servidor(inactividadMs = 200)
        s.asegurar()
        delay(800)
        assertFalse(procesos.single().vivo)
        assertFalse(s.vivo)
    }

    @Test fun usadoAplazaLaLiberacion() = runBlocking {
        val s = servidor(inactividadMs = 400)
        s.asegurar()
        repeat(4) { delay(200); s.usado() }
        assertTrue(procesos.single().vivo)
        delay(900)
        assertFalse(procesos.single().vivo)
    }
}

package com.fenixasistente.app.herramientas

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactosTest {
    private val anaL = Contacto("Ana López", "+57 300 111 2233")
    private val anaR = Contacto("Ana Ruiz", "301 444 5566")
    private val juana = Contacto("Juana", "302 777 8899")
    private val todos = listOf(anaL, anaR, juana)

    private val mama = Contacto("Mamá", "300 000 0001")
    private val miAmor = Contacto("Mi Amor", "300 000 0002")
    @Test fun miMamaEncuentraMama() = assertEquals(BusquedaContacto.Uno(mama), buscarContacto("mi mamá", todos + mama))
    @Test fun aMiMama() = assertEquals(BusquedaContacto.Uno(mama), buscarContacto("a mi mamá", todos + mama))
    @Test fun contactoQueEmpiezaPorMi() = assertEquals(BusquedaContacto.Uno(miAmor), buscarContacto("mi amor", todos + miAmor))

    @Test fun ambiguoDaVarios() = assertEquals(BusquedaContacto.Varios(listOf(anaL, anaR)), buscarContacto("ana", todos))
    @Test fun nombreCompletoGana() = assertEquals(BusquedaContacto.Uno(anaL), buscarContacto("ana lopez", todos))
    @Test fun sinTildesNiMayusculas() = assertEquals(BusquedaContacto.Uno(anaL), buscarContacto("ANA LÓPEZ", todos))
    @Test fun quitaLaA() = assertEquals(BusquedaContacto.Uno(juana), buscarContacto("a Juana", todos))
    @Test fun inexistente() = assertEquals(BusquedaContacto.Ninguno, buscarContacto("pedro", todos))
    @Test fun vacioEsNinguno() = assertEquals(BusquedaContacto.Ninguno, buscarContacto("  ", todos))
    @Test fun mismoContactoRepetidoEsUno() =
        assertEquals(BusquedaContacto.Uno(juana), buscarContacto("juana", todos + Contacto("Juana", "302-777-8899")))

    @Test fun numeroEnVoz() = assertEquals("más 5 7 3 0 0 1 2 3", Confirmaciones.numeroEnVoz("+57 300 123"))

    @Test fun enlaceWhatsapp() = assertEquals(
        "https://wa.me/573001112233?text=ya%20voy%20%26%20llego",
        enlaceWhatsapp("+57 300 111 2233", "ya voy & llego"),
    )

    @Test fun atajoLlamar() {
        assertEquals("mamá", atajoLlamar("Llama a mamá"))
        assertEquals("Ana López", atajoLlamar("Fénix, llámale a Ana López."))
        assertEquals(null, atajoLlamar("¿Me llamó alguien?"))
        assertEquals(null, atajoLlamar("llama a mamá y dile que ya voy"))
    }

    @Test fun atajoWhatsapp() {
        assertEquals("Pedro" to "ya voy", atajoWhatsapp("Escríbele por WhatsApp a Pedro que ya voy"))
        assertEquals("Ana López" to "llego tarde", atajoWhatsapp("Fénix, mándale un whatsapp a Ana López que diga llego tarde."))
        assertEquals("mamá" to "te quiero", atajoWhatsapp("Envíale a mamá por WhatsApp: te quiero"))
        assertEquals(null, atajoWhatsapp("Mándale un mensaje a Pedro que ya voy"))
        assertEquals(null, atajoWhatsapp("¿Me escribió Pedro por WhatsApp?"))
        assertEquals(null, atajoWhatsapp("Abre WhatsApp"))
    }
}

class ComunicacionTest {
    private val ana = Contacto("Ana López", "+57 300 111")
    private val hechos = mutableListOf<String>()
    private val acciones = object : AccionesComunicacion {
        override fun llamar(numero: String) = "Llamando.".also { hechos += "llamar $numero" }
        override fun abrirSms(numero: String, mensaje: String) = "sms".also { hechos += "sms $numero $mensaje" }
        override fun abrirWhatsapp(numero: String, mensaje: String) = "wa".also { hechos += "wa $numero $mensaje" }
    }
    private fun lector(vararg c: Contacto) = LectorContactos { c.toList() }
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })

    @Test fun llamarUnoPideConfirmacionYNoLlamaAntes() = runTest {
        val r = HerramientaLlamar(lector(ana), acciones).ejecutar(args("contacto" to "ana"))
        assertTrue(r is ResultadoHerramienta.Confirmar)
        val a = (r as ResultadoHerramienta.Confirmar).accion
        assertEquals("¿Llamo a Ana López, al más 5 7 3 0 0 1 1 1?", a.lectura)
        assertEquals(emptyList<String>(), hechos)
        a.ejecutar()
        assertEquals(listOf("llamar +57 300 111"), hechos)
    }

    @Test fun llamarConVariosPreguntaCual() = runTest {
        val r = HerramientaLlamar(lector(ana, Contacto("Ana Ruiz", "1")), acciones).ejecutar(args("contacto" to "ana"))
        assertEquals(ResultadoHerramienta.Ok("Tengo varios: Ana López, Ana Ruiz. ¿Cuál?"), r)
    }

    @Test fun llamarANadie() = runTest {
        assertEquals(ResultadoHerramienta.Ok("No encontré a pedro en tus contactos."),
            HerramientaLlamar(lector(ana), acciones).ejecutar(args("contacto" to "pedro")))
    }

    @Test fun sinPermisoDeContactos() = runTest {
        val r = HerramientaLlamar(LectorContactos { null }, acciones).ejecutar(args("contacto" to "ana"))
        assertTrue(r is ResultadoHerramienta.Error && r.mensaje.contains("Ajustes"))
    }

    @Test fun smsAbreLaAppDeMensajes() = runTest {
        val a = (HerramientaSms(lector(ana), acciones).ejecutar(args("contacto" to "ana", "mensaje" to "hola")) as ResultadoHerramienta.Confirmar).accion
        assertEquals("¿Abro tus mensajes para escribirle a Ana López, al más 5 7 3 0 0 1 1 1, el mensaje: hola? Tendrás que tocar enviar.", a.lectura)
        a.ejecutar()
        assertEquals(listOf("sms +57 300 111 hola"), hechos)
    }

    @Test fun whatsappSinMensajePregunta() = runTest {
        val r = HerramientaWhatsapp(lector(ana), acciones).ejecutar(args("contacto" to "ana"))
        assertEquals(ResultadoHerramienta.Error("¿Qué mensaje le escribo?"), r)
    }

    @Test fun whatsappUno() = runTest {
        val a = (HerramientaWhatsapp(lector(ana), acciones).ejecutar(args("contacto" to "ana", "mensaje" to "ya voy")) as ResultadoHerramienta.Confirmar).accion
        assertEquals("¿Abro WhatsApp con Ana López y el mensaje: ya voy? Tendrás que tocar enviar.", a.lectura)
        a.ejecutar()
        assertEquals(listOf("wa +57 300 111 ya voy"), hechos)
    }

    @Test fun bloqueadoNoHaceNada() = runTest {
        val r = HerramientaLlamar(lector(ana), acciones, bloqueado = { true }).ejecutar(args("contacto" to "ana"))
        assertTrue(r is ResultadoHerramienta.Error)
    }
}

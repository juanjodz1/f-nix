package com.fenixasistente.pc.correo

import com.fenixasistente.app.herramientas.AccionPendiente
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.SinPreguntar
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class HerramientaContactosTest {
    @get:Rule val tmp = TemporaryFolder()
    private val contactos by lazy { Contactos(File(tmp.root, "contactos.json")) }
    private fun idioma(i: Idioma = Idioma.ES) = IdiomaActual(Idioma.entries.toSet()).also { it.valor = i }
    private fun herramienta(recuerdos: List<String> = emptyList()) = HerramientaContactos(contactos, idioma()) { recuerdos }
    private fun args(vararg p: Pair<String, String>) = JsonObject(p.associate { it.first to JsonPrimitive(it.second) })
    private fun confirmar(r: ResultadoHerramienta): AccionPendiente = (r as ResultadoHerramienta.Confirmar).accion

    private fun atajo(t: String, i: Idioma = Idioma.ES) = herramienta().atajoEn(t, setOf(i))?.args
        ?.mapValues { it.value.jsonPrimitive.content }

    @Test fun atajoParaGuardar() {
        assertEquals(
            mapOf("accion" to "guardar", "nombre" to "mamá", "correo" to "mamá arroba gmail punto com"),
            atajo("Fénix, guarda el correo de mamá: mamá arroba gmail punto com"),
        )
        assertEquals("ana@ejemplo.com", atajo("guarda el correo de Ana que es ana@ejemplo.com.")!!["correo"])
        assertEquals("mi jefe", atajo("Guarda el correo de mi jefe, jefe arroba ejemplo punto com")!!["nombre"])
        assertEquals("mom", atajo("save mom's email: mom at example dot com", Idioma.EN)!!["nombre"])
        assertEquals("mom", atajo("save the email of mom which is mom@example.com", Idioma.EN)!!["nombre"])
        assertEquals("maman", atajo("enregistre l'e-mail de maman : maman arobase exemple point fr", Idioma.FR)!!["nombre"])
        assertEquals("mamma", atajo("salva l'email di mamma che è mamma chiocciola esempio punto it", Idioma.IT)!!["nombre"])
        assertNull(atajo("guarda una nota: comprar pan"))
        assertNull(atajo("escríbele a mamá que la quiero"))
    }

    @Test fun atajoParaImportar() {
        for ((f, i) in listOf("Fénix, pasa los correos a contactos" to Idioma.ES, "pasa los correos a mis contactos." to Idioma.ES,
            "move the emails to my contacts" to Idioma.EN, "passe les e-mails dans les contacts" to Idioma.FR,
            "passa le email nei contatti" to Idioma.IT)) assertEquals(f, "importar", atajo(f, i)?.get("accion"))
    }

    @Test fun elAtajoDeEscribirCorreoNoSeLoQueda() {
        for (f in listOf("guarda el correo de mamá: mamá arroba gmail punto com", "pasa los correos a contactos")) {
            assertNull(f, atajoCorreo(f, Idioma.ES))
        }
    }

    @Test fun guardarPreguntaSiempreYDeletrea() = runBlocking {
        val a = confirmar(herramienta().ejecutar(args("accion" to "guardar", "nombre" to "mamá", "correo" to "mamá arroba gmail punto com")))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
        assertTrue(a.lectura, a.lectura.contains("mama arroba gmail punto com"))
        assertTrue(a.resumen, a.resumen.contains("mama@gmail.com"))
        assertTrue("nada antes del sí", contactos.todos().isEmpty())
        a.ejecutar()
        assertEquals(listOf(Contacto("mamá", "mama@gmail.com", LocalDate.now())), contactos.todos())
    }

    @Test fun guardarAvisaSiReemplaza() = runBlocking {
        contactos.agregar(Contacto("mamá", "vieja@ejemplo.com", LocalDate.now()))
        val a = confirmar(herramienta().ejecutar(args("accion" to "guardar", "nombre" to "mamá", "correo" to "nueva@ejemplo.com")))
        assertTrue(a.resumen, a.resumen.contains("vieja@ejemplo.com"))
        assertTrue(a.lectura, a.lectura.contains("vieja arroba ejemplo punto com"))
    }

    @Test fun direccionInvalidaOSinNombreEsError() = runBlocking {
        val h = herramienta()
        for (a in listOf(args("accion" to "guardar", "nombre" to "mamá", "correo" to "hola"),
            args("accion" to "guardar", "nombre" to "mamá"), args("accion" to "guardar", "correo" to "a@ejemplo.com"),
            args("accion" to "guardar", "nombre" to "mi", "correo" to "a@ejemplo.com"), args("accion" to "otra"))) {
            assertTrue(a.toString(), h.ejecutar(a) is ResultadoHerramienta.Error)
        }
    }

    @Test fun importarListaYAgregaTodos() = runBlocking {
        val recuerdos = listOf("Vive en Cali", "el correo de mi jefe es Jefe@ejemplo.com.",
            "El correo de mamá es mamá arroba ejemplo punto com", "my email is yo@ejemplo.com")
        val a = confirmar(herramienta(recuerdos).ejecutar(args("accion" to "importar")))
        assertEquals(SinPreguntar.NUNCA, a.sinPreguntar)
        assertTrue(a.lectura, a.lectura.contains("jefe arroba ejemplo punto com"))
        assertTrue(a.lectura, a.lectura.contains("mama arroba ejemplo punto com"))
        assertTrue(contactos.todos().isEmpty())
        a.ejecutar()
        assertEquals(listOf("mi jefe" to "jefe@ejemplo.com", "mamá" to "mama@ejemplo.com"), contactos.todos().map { it.nombre to it.correo })
    }

    @Test fun importarNoPisaContactosNiAdivina() = runBlocking {
        contactos.agregar(Contacto("mamá", "buena@ejemplo.com", LocalDate.now()))
        val recuerdos = listOf("El correo de mamá es mala@ejemplo.com", "El correo de Ana es a@ejemplo.com",
            "el correo de ana es b@ejemplo.com", "El correo de Luis es l@ejemplo.com o m@ejemplo.com")
        val r = herramienta(recuerdos).ejecutar(args("accion" to "importar"))
        assertTrue(r.toString(), r is ResultadoHerramienta.Ok)
        assertEquals(listOf("buena@ejemplo.com"), contactos.todos().map { it.correo })
    }

    @Test fun importarEntiendeLosOtrosIdiomas() {
        val hallados = correosEnRecuerdos(listOf("Mom's email is mom@example.com", "the email of dad is dad@example.com",
            "l'e-mail de maman est maman@exemple.fr", "l'email di mamma è mamma@esempio.it"))
        assertEquals(listOf("Mom", "dad", "maman", "mamma"), hallados.map { it.first })
    }

    @Test fun avisoDeLaPrimeraVezSoloUnaVez() = runBlocking {
        val marca = File(tmp.root, "datos/contactos-aviso")
        val recuerdos: suspend () -> List<String> = { listOf("El correo de mamá es m@ejemplo.com", "Vive en Cali") }
        val aviso = avisoContactos(contactos, marca, recuerdos, idioma())
        assertEquals("Encontré 1 correo en tus notas. Di «pasa los correos a contactos» para guardarlo en tu lista.", aviso)
        assertNull(avisoContactos(contactos, marca, recuerdos, idioma()))
    }

    @Test fun sinCorreosOConListaNoAvisa() = runBlocking {
        val marca = File(tmp.root, "contactos-aviso")
        assertNull(avisoContactos(contactos, marca, { listOf("Vive en Cali") }, idioma()))
        assertTrue("sin aviso no hay marca", !marca.exists())
        contactos.agregar(Contacto("x", "x@ejemplo.com", LocalDate.now()))
        assertNull(avisoContactos(contactos, marca, { listOf("El correo de mamá es m@ejemplo.com") }, idioma()))
    }
}

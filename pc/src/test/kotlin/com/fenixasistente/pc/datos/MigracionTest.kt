package com.fenixasistente.pc.datos

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.Nota
import com.fenixasistente.pc.archivos.PapeleraFalsa
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MigracionTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun json() = File(tmp.root, "datos.json")
    private fun vault() = VaultObsidian({ File(tmp.root, "vault") }, PapeleraFalsa(File(tmp.root, "papelera")))

    private suspend fun almacenConCosas(): AlmacenJson = AlmacenJson(json()).apply {
        notas.insertar(Nota(texto = "comprar leche", creada = 1_000_000L))
        notas.insertar(Nota(texto = "llamar a mamá", creada = 2_000_000L))
        datos.insertar(Dato(texto = "tengo un perro", creado = 3_000_000L))
    }

    @Test fun migraNotasYDatos() = runBlocking {
        val v = vault()
        assertEquals(3, migrarAObsidian(almacenConCosas(), json(), v))
        assertEquals(listOf("llamar a mamá", "comprar leche"), v.notas.todos().map { it.texto })
        assertEquals(listOf(2_000_000L, 1_000_000L), v.notas.todos().map { it.creada })
        assertEquals(listOf("tengo un perro"), v.datos.todos().map { it.texto })
        assertTrue(File(tmp.root, "datos.json.antes-de-obsidian").exists())
    }

    @Test fun migrarUnaSolaVez() = runBlocking {
        val v = vault()
        val a = almacenConCosas()
        migrarAObsidian(a, json(), v)
        assertEquals(0, migrarAObsidian(a, json(), v))
        assertEquals(2, v.notas.todos().size)
        assertEquals(1, v.datos.todos().size)
    }

    @Test fun migraSinTocarLoQueYaHabia() = runBlocking {
        File(tmp.root, "vault").mkdirs()
        File(tmp.root, "vault/Sobre mí.md").writeText("- ya estaba\n")
        val v = vault()
        assertEquals(3, migrarAObsidian(almacenConCosas(), json(), v))
        assertEquals("- ya estaba\n- tengo un perro\n", File(tmp.root, "vault/Sobre mí.md").readText())
    }

    @Test fun migracionCortadaSigueLaProximaVez() = runBlocking {
        var llamadas = 0
        var romper = true
        val dir = File(tmp.root, "vault")
        val v = VaultObsidian({ if (romper && ++llamadas > 1) throw java.io.IOException("disco lleno") else dir },
            PapeleraFalsa(File(tmp.root, "papelera")))
        val a = AlmacenJson(json()).apply {
            notas.insertar(Nota(texto = "comprar leche", creada = 1_000_000L))
            datos.insertar(Dato(texto = "tengo un perro", creado = 2_000_000L))
        }
        runCatching { migrarAObsidian(a, json(), v) }
        romper = false
        assertEquals(1, migrarAObsidian(a, json(), v))
        assertEquals(listOf("comprar leche"), v.notas.todos().map { it.texto })
        assertEquals(listOf("tengo un perro"), v.datos.todos().map { it.texto })
    }

    @Test fun sinNadaQueMigrar() = runBlocking {
        val v = vault()
        assertEquals(0, migrarAObsidian(AlmacenJson(json()), json(), v))
        assertTrue(v.vacio())
    }
}

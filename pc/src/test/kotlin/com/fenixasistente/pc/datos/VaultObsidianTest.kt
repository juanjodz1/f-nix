package com.fenixasistente.pc.datos

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.Nota
import com.fenixasistente.pc.archivos.PapeleraFalsa
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class VaultObsidianTest {
    @get:Rule val tmp = TemporaryFolder()

    private val carpeta by lazy { File(tmp.root, "Obsidian/Fénix") }
    private val papelera by lazy { PapeleraFalsa(File(tmp.root, "papelera")) }
    private val vault by lazy { VaultObsidian({ carpeta }, papelera) }
    private val dia = LocalDate.of(2026, 12, 16).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val notasDir get() = File(carpeta, "Notas")
    private val sobreMi get() = File(carpeta, "Sobre mí.md")

    @Test fun anotarCreaArchivo() = runBlocking {
        vault.notas.insertar(Nota(texto = "comprar leche", creada = dia))
        val f = File(notasDir, "2026-12-16 comprar leche.md")
        assertTrue(f.exists())
        assertEquals("comprar leche", f.readText().trim())
        assertEquals(listOf("comprar leche"), vault.notas.todos().map { it.texto })
    }

    @Test fun nombreRepetido() = runBlocking {
        repeat(2) { vault.notas.insertar(Nota(texto = "comprar leche", creada = dia)) }
        assertTrue(File(notasDir, "2026-12-16 comprar leche.md").exists())
        assertTrue(File(notasDir, "2026-12-16 comprar leche 2.md").exists())
        assertEquals(2, vault.notas.todos().size)
    }

    @Test fun nombreSeguro() = runBlocking {
        val texto = "a/b: ¿qué? 🔥 " + "x".repeat(300)
        vault.notas.insertar(Nota(texto = texto, creada = dia))
        val f = notasDir.listFiles()!!.single()
        assertTrue(f.name, f.name.endsWith(".md"))
        assertFalse(f.name, f.name.any { it in "/\\:*?\"<>|" })
        assertTrue(f.name, f.name.removeSuffix(".md").length <= 60)
        assertEquals(texto, f.readText().trim())
    }

    @Test fun notaHechaAMano() = runBlocking {
        notasDir.mkdirs()
        val f = File(notasDir, "idea.md").apply { writeText("una idea mía\n") }
        f.setLastModified(dia)
        val n = vault.notas.todos().single()
        assertEquals("una idea mía", n.texto)
        assertEquals(dia, n.creada)
    }

    @Test fun ordenMasRecientePrimero() = runBlocking {
        vault.notas.insertar(Nota(texto = "vieja", creada = dia))
        vault.notas.insertar(Nota(texto = "nueva", creada = dia + 2 * 86_400_000L))
        assertEquals(listOf("nueva", "vieja"), vault.notas.todos().map { it.texto })
    }

    @Test fun borrarNotaVaALaPapelera() = runBlocking {
        vault.notas.insertar(Nota(texto = "comprar leche", creada = dia))
        val n = vault.notas.todos().single()
        vault.notas.borrar(n.id)
        assertTrue(vault.notas.todos().isEmpty())
        assertEquals(listOf("2026-12-16 comprar leche.md"), papelera.mandados.map { it.name })
    }

    @Test fun idEstableAunqueCambienOtras() = runBlocking {
        vault.notas.insertar(Nota(texto = "uno", creada = dia))
        vault.notas.insertar(Nota(texto = "dos", creada = dia + 1000))
        val leidas = vault.notas.todos()
        val dos = leidas.first { it.texto == "dos" }
        File(notasDir, "0000 a mano.md").writeText("otra")
        File(notasDir, "zzz.md").writeText("más")
        vault.notas.borrar(dos.id)
        assertEquals(setOf("uno", "otra", "más"), vault.notas.todos().map { it.texto }.toSet())
    }

    @Test fun datoAlFinal() = runBlocking {
        vault.datos.insertar(Dato(texto = "uno", creado = dia))
        vault.datos.insertar(Dato(texto = "dos", creado = dia))
        assertEquals("- uno\n- dos\n", sobreMi.readText())
        assertEquals(listOf("dos", "uno"), vault.datos.todos().map { it.texto })
    }

    @Test fun datosEditadosAMano() = runBlocking {
        carpeta.mkdirs()
        sobreMi.writeText("# Sobre mí\n\ntexto suelto\n- tengo un perro\n")
        assertEquals(listOf("tengo un perro"), vault.datos.todos().map { it.texto })
    }

    @Test fun borrarDatoConservaLoDemas() = runBlocking {
        carpeta.mkdirs()
        sobreMi.writeText("# Sobre mí\n\ntexto suelto\n- tengo un perro\n- vivo en Cali\n")
        val perro = vault.datos.todos().first { it.texto == "tengo un perro" }
        vault.datos.borrar(perro.id)
        assertEquals("# Sobre mí\n\ntexto suelto\n- vivo en Cali\n", sobreMi.readText())
    }

    @Test fun carpetaNuevaVacia() = runBlocking {
        assertTrue(vault.notas.todos().isEmpty())
        assertTrue(vault.datos.todos().isEmpty())
        assertTrue(vault.vacio())
        vault.datos.insertar(Dato(texto = "hola", creado = dia))
        assertTrue(sobreMi.exists())
        assertFalse(vault.vacio())
    }
}

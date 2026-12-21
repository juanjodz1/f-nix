package com.fenixasistente.pc.mejora

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class CajasMejoraTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var home: File
    private lateinit var repo: File
    private lateinit var carpeta: File
    private lateinit var copia: File
    private lateinit var dist: File
    private lateinit var programa: File
    private val id = "20261221-101500"

    @Before fun preparar() {
        home = tmp.newFolder("home")
        repo = File(home, "f-nix").apply { File(this, ".git").mkdirs() }
        File(repo, ".git/config").writeText("[core]\n")
        carpeta = File(home, ".local/share/fenix/mejoras").apply { mkdirs() }
        copia = File(carpeta, id).apply { mkdirs() }
        File(home, ".gradle/caches/modules-2").mkdirs()
        dist = File(home, ".gradle/wrapper/dists/gradle-9.9.3-bin/abc123").apply { mkdirs() }
        File(dist, "gradle-9.9.3").mkdirs()
        File(dist, "gradle-9.9.3-bin.zip.ok").writeText("")
        File(home, ".claude").mkdirs()
        File(home, ".claude/settings.json").writeText("""{"hooks":{}}""")
        File(home, ".claude.json").writeText("""{"real":true}""")
        programa = File(home, ".local/share/claude/versiones").apply { mkdirs() }
    }

    private fun cajas(entorno: Map<String, String> = mapOf("PATH" to "/usr/bin:/bin", "HOME" to home.path)) =
        CajasMejora(repo, home, carpeta, id, entorno)

    /** Pares (origen, destino) de una opción de bwrap, en orden. */
    private fun pares(a: List<String>, opcion: String) =
        a.indices.filter { a[it] == opcion && it + 2 < a.size }.map { a[it + 1] to a[it + 2] }

    private fun montajes(a: List<String>) =
        a.indices.filter { a[it] == "--bind" || a[it] == "--ro-bind" }.map { Triple(a[it], a[it + 1], a[it + 2]) }

    private fun variable(a: List<String>, nombre: String) =
        a.indices.firstOrNull { a[it] == "--setenv" && a[it + 1] == nombre }?.let { a[it + 2] }

    @Test fun cajaDeClaude() {
        val a = cajas(mapOf("PATH" to "/usr/bin:/bin", "HOME" to home.path, "ANTHROPIC_API_KEY" to "sk-falsa"))
            .paraClaude(listOf("claude", "-p", "x"), copia, listOf(programa))
        val m = montajes(a)
        val rw = pares(a, "--bind")
        val ro = pares(a, "--ro-bind")
        assertFalse(a.contains("--unshare-net"))
        // Nada de ~/.gradle con escritura; la caché de dependencias, solo lectura.
        assertTrue(rw.toString(), rw.none { (o, _) -> o == "$home/.gradle" || o.startsWith("$home/.gradle/") && !o.endsWith(".lck") })
        assertTrue(ro.contains("$home/.gradle/caches" to "$home/.gradle/caches"))
        assertEquals("$home/.gradle/caches", variable(a, "GRADLE_RO_DEP_CACHE"))
        assertEquals("$carpeta/gradle", variable(a, "GRADLE_USER_HOME"))
        // La distribución de Gradle, solo lectura, con un cerrojo propio con escritura encima.
        val dists = m.indexOf(Triple("--ro-bind", "$home/.gradle/wrapper/dists", "$carpeta/gradle/wrapper/dists"))
        assertTrue(a.toString(), dists >= 0)
        val cerrojo = m.indexOfFirst { it.first == "--bind" && it.third == "$carpeta/gradle/wrapper/dists/gradle-9.9.3-bin/abc123/gradle-9.9.3-bin.zip.lck" }
        assertTrue(a.toString(), cerrojo > dists)
        assertTrue(File(m[cerrojo].second).path.startsWith("$carpeta/$id-cerrojos/"))
        assertTrue(File(dist, "gradle-9.9.3-bin.zip.lck").exists())
        // .git con escritura y, encima, hooks y config solo lectura.
        val git = m.indexOf(Triple("--bind", "$repo/.git", "$repo/.git"))
        assertTrue(git >= 0)
        assertTrue(m.indexOf(Triple("--ro-bind", "$repo/.git/hooks", "$repo/.git/hooks")) > git)
        assertTrue(m.indexOf(Triple("--ro-bind", "$repo/.git/config", "$repo/.git/config")) > git)
        assertTrue(File(repo, ".git/hooks").isDirectory)
        assertTrue(rw.contains(copia.path to copia.path))
        // ~/.claude con escritura, pero lo que podría ejecutar algo fuera de la caja, solo lectura.
        val claude = m.indexOf(Triple("--bind", "$home/.claude", "$home/.claude"))
        assertTrue(claude >= 0)
        for (n in listOf("settings.json", "settings.local.json", "CLAUDE.md", "hooks", "commands", "agents", "skills", "plugins")) {
            assertTrue(n, m.indexOf(Triple("--ro-bind", "$home/.claude/$n", "$home/.claude/$n")) > claude)
            assertTrue(n, File(home, ".claude/$n").exists())
        }
        assertEquals("""{"hooks":{}}""", File(home, ".claude/settings.json").readText())
        assertEquals("{}", File(home, ".claude/settings.local.json").readText())
        // ~/.claude.json: una copia que se tira.
        val json = File(carpeta, "$id-claude.json")
        assertTrue(rw.contains(json.path to "$home/.claude.json"))
        assertEquals("""{"real":true}""", json.readText())
        assertFalse(rw.any { it.first == "$home/.claude.json" })
        // El programa de Claude, solo lectura y en el PATH.
        assertTrue(ro.contains(programa.path to programa.path))
        assertTrue(variable(a, "PATH")!!.startsWith(programa.path + ":"))
        assertEquals(home.path, variable(a, "HOME"))
        assertNull(variable(a, "ANTHROPIC_API_KEY"))
        // Nunca la carpeta de datos ni el home enteros.
        assertTrue(m.none { it.second == home.path || it.second == File(home, ".local/share/fenix").path || it.second == repo.path })
    }

    @Test fun cajaDeClaudeSinClaudeJson() {
        File(home, ".claude.json").delete()
        val a = cajas().paraClaude(listOf("claude"), copia, emptyList())
        assertTrue(pares(a, "--bind").none { it.second == "$home/.claude.json" })
        assertFalse(File(carpeta, "$id-claude.json").exists())
    }

    @Test fun cajaDePruebas() {
        val a = cajas().paraPruebas(listOf("./gradlew", "--offline"), copia)
        val m = montajes(a)
        assertTrue(a.contains("--unshare-net"))
        assertEquals("$carpeta/$id-gradle", variable(a, "GRADLE_USER_HOME"))
        assertEquals("$home/.gradle/caches", variable(a, "GRADLE_RO_DEP_CACHE"))
        assertTrue(m.contains(Triple("--bind", copia.path, copia.path)))
        assertTrue(m.contains(Triple("--ro-bind", "$home/.gradle/caches", "$home/.gradle/caches")))
        assertTrue(m.contains(Triple("--ro-bind", "$home/.gradle/wrapper/dists", "$carpeta/$id-gradle/wrapper/dists")))
        // Ni Claude ni el .git del repo: las pruebas no los necesitan.
        assertTrue(m.toString(), m.none { it.second.startsWith("$home/.claude") || it.second.startsWith("$repo/.git") })
        assertTrue(m.none { it.first == "--bind" && (it.second == "$home/.gradle" || it.second == "$carpeta/gradle") })
        assertEquals(listOf("./gradlew", "--offline"), a.takeLast(2))
    }

    @Test fun buscaElProgramaReal() {
        val bin = tmp.newFolder("bin")
        val real = File(programa, "2.1.0").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
        Files.createSymbolicLink(File(bin, "claude").toPath(), real.toPath())
        val hallado = buscarPrograma("claude", "/no/existe:${bin.path}")
        assertNotNull(hallado)
        assertEquals(real.canonicalFile, hallado!!.canonicalFile)
        assertNull(buscarPrograma("no-existe-xyz", bin.path))
    }

    @Test fun borrarNoSigueEnlaces() {
        val fuera = tmp.newFolder("fuera").apply { File(this, "importante.txt").writeText("x") }
        val dentro = tmp.newFolder("dentro")
        Files.createSymbolicLink(File(dentro, "enlace").toPath(), fuera.toPath())
        borrarSinSeguirEnlaces(dentro)
        assertFalse(dentro.exists())
        assertTrue(File(fuera, "importante.txt").exists())
    }

    /** Con bwrap de verdad: Claude puede escribir en la copia, pero no plantar nada que se ejecute fuera. */
    @Test fun cajaRealNoDejaEscaparEscrituras() {
        Assume.assumeTrue(File("/usr/bin/bwrap").canExecute())
        val guion = listOf(
            "echo malo > $home/.claude/settings.json",
            "mkdir $home/.claude/hooks/x",
            "echo malo > $home/.claude.json",
            "echo malo > $repo/.git/hooks/pre-commit",
            "echo malo >> $repo/.git/config",
            "echo malo > $home/.gradle/caches/x",
            "echo malo > $home/.gradle/wrapper/dists/x",
            "echo malo > $home/.bashrc",
            "echo bien > $copia/ok",
            "echo bien > $home/.claude/notas",
        ).joinToString("; ")
        val a = cajas().paraClaude(listOf("sh", "-c", guion), copia, emptyList())
        val fin = runBlocking { LanzadorReal().correr(a, copia, mapOf("PATH" to "/usr/bin:/bin"), 20_000) }
        assertTrue(fin.salida, fin.salida.isNotEmpty())
        assertEquals("""{"hooks":{}}""", File(home, ".claude/settings.json").readText())
        assertFalse(File(home, ".claude/hooks/x").exists())
        assertEquals("""{"real":true}""", File(home, ".claude.json").readText())
        assertFalse(File(repo, ".git/hooks/pre-commit").exists())
        assertEquals("[core]\n", File(repo, ".git/config").readText())
        assertFalse(File(home, ".gradle/caches/x").exists())
        assertFalse(File(home, ".gradle/wrapper/dists/x").exists())
        assertFalse(File(home, ".bashrc").exists())
        assertEquals("bien\n", File(copia, "ok").readText())
        assertEquals("bien\n", File(home, ".claude/notas").readText())
    }
}

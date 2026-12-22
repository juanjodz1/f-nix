package com.fenixasistente.pc.mejora

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class MejoradorTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var repo: File
    private lateinit var origen: File
    private lateinit var datos: File
    private lateinit var base: String
    private val avisos = CopyOnWriteArrayList<String>()
    private val pasos = CopyOnWriteArrayList<String?>()
    private val reinicios = AtomicInteger()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun git(dir: File, vararg a: String): String {
        val p = ProcessBuilder(listOf("git") + a).directory(dir).redirectErrorStream(true).start()
        val salida = p.inputStream.bufferedReader().readText()
        check(p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0) { "git ${a.joinToString(" ")}: $salida" }
        return salida.trim()
    }

    @Before fun preparar() {
        origen = tmp.newFolder("origen.git")
        git(origen, "-c", "init.defaultBranch=main", "init", "-q", "--bare")
        repo = tmp.newFolder("f-nix")
        git(repo, "-c", "init.defaultBranch=main", "init", "-q")
        git(repo, "config", "user.name", "Prueba")
        git(repo, "config", "user.email", "prueba@ejemplo.invalid")
        git(repo, "config", "commit.gpgsign", "false")
        File(repo, "LEEME.md").writeText("Fénix\n")
        git(repo, "add", "LEEME.md")
        git(repo, "commit", "-qm", "inicio")
        git(repo, "remote", "add", "origin", origen.path)
        git(repo, "push", "-q", "origin", "main")
        base = git(repo, "rev-parse", "HEAD")
        datos = tmp.newFolder("datos")
    }

    @After fun cerrar() = alcance.cancel()

    private fun resultado(texto: String, error: Boolean = false) =
        """echo '{"type":"result","subtype":"success","is_error":$error,"result":"$texto"}'"""

    private val guionBueno = "echo luz > luces.txt && git add luces.txt && git commit -qm luces && " + resultado("Añadí luces.")

    private fun pruebas(tests: Int = 5, fallidas: Int = 0) = { _: File ->
        listOf(
            "sh", "-c",
            "mkdir -p nucleo/build/test-results/test && printf '<?xml version=\"1.0\"?>\\n<testsuite name=\"x\" tests=\"$tests\" " +
                "failures=\"$fallidas\" errors=\"0\">\\n</testsuite>\\n' > nucleo/build/test-results/test/TEST-x.xml",
        )
    }

    private fun mejorador(
        guion: String = guionBueno,
        comando: List<String> = listOf("sh", "-c", guion, "claude"),
        probar: (File) -> List<String> = pruebas(),
        libre: () -> Boolean = { true },
        entorno: Map<String, String> = System.getenv(),
    ) = Mejorador(
        repo, datos, alcance,
        libre = libre,
        alPaso = { pasos += it },
        anunciar = { avisos += it },
        reiniciar = { reinicios.incrementAndGet() },
        home = tmp.newFolder(),
        comandoClaude = comando,
        probar = probar,
        usarCaja = false,
        esperaLibreMs = 10,
        entornoHost = entorno,
    )

    private fun esperar(m: Mejorador) = runBlocking { withTimeout(20_000) { m.esperar() } }
    private fun head() = git(repo, "rev-parse", "HEAD")
    private val aviso get() = File(datos, "mejoras/aviso.txt")
    private fun ramasMejora() = git(repo, "branch", "--list", "mejora/*")
    private fun copias() = File(datos, "mejoras").listFiles { f -> f.name.matches(Regex("\\d{8}-\\d{6}.*")) }.orEmpty().toList()

    /** Espera a que exista la copia (ya se leyeron la base y la rama del repo). */
    private fun esperarCopia() = runBlocking { withTimeout(20_000) { while (copias().isEmpty()) delay(20) } }

    private fun sinRestos() {
        assertEquals("", ramasMejora())
        assertEquals("", git(repo, "for-each-ref", "refs/mejora-tmp/"))
        assertEquals(emptyList<File>(), copias())
        assertTrue(git(repo, "worktree", "list").lines().size == 1)
    }

    @Test fun instalaSiTodoVaBien() {
        val m = mejorador()
        assertEquals("Empiezo; te aviso cuando termine.", m.empezar("pon luces"))
        esperar(m)
        assertEquals(emptyList<String>(), avisos)
        assertEquals("luces", git(repo, "log", "-1", "--format=%s"))
        assertEquals("luz\n", File(repo, "luces.txt").readText())
        val texto = aviso.readText()
        assertTrue(texto, texto.startsWith("Instalé la mejora: Añadí luces."))
        assertTrue(texto, texto.contains("Pasaron 5 pruebas."))
        assertFalse(texto, texto.contains("GitHub"))
        assertEquals(1, reinicios.get())
        assertEquals(head(), git(origen, "rev-parse", "main"))
        assertEquals("$base\n${head()}", File(datos, "mejoras/ultima").readText().trim())
        assertNull(pasos.last())
        assertFalse(m.trabajando)
        sinRestos()
    }

    @Test fun unaALaVez() {
        val m = mejorador(guion = "sleep 2; $guionBueno")
        assertEquals("Empiezo; te aviso cuando termine.", m.empezar("pon luces"))
        assertTrue(m.trabajando)
        assertEquals("Ya estoy trabajando en otra mejora.", m.empezar("otra cosa"))
        esperar(m)
        assertEquals(1, reinicios.get())
        assertEquals(1, git(repo, "rev-list", "--count", "$base..HEAD").toInt())
        sinRestos()
    }

    @Test fun sinCommitsNoInstala() {
        val m = mejorador(guion = "echo luz > luces.txt; " + resultado("Añadí luces."))
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Claude no hizo ningún cambio."), avisos)
        assertEquals(base, head())
        assertFalse(File(repo, "luces.txt").exists())
        assertEquals(0, reinicios.get())
        sinRestos()
    }

    @Test fun protegidoNoSeInstala() {
        val m = mejorador(guion = "mkdir -p pc && echo x > pc/fenix.fish && git add pc && git commit -qm x && " + resultado("Hecho."))
        m.empezar("cambia el arranque")
        esperar(m)
        assertEquals(1, avisos.size)
        assertTrue(avisos[0], avisos[0].startsWith("La mejora tocaba pc/fenix.fish"))
        assertEquals(base, head())
        sinRestos()
    }

    @Test fun secretoNoSeInstala() {
        val m = mejorador(guion = "echo 'clave = sk-ant-api03-abcdefghijklmnop' > conf.txt && git add conf.txt && git commit -qm c && " + resultado("Hecho."))
        m.empezar("pon la clave")
        esperar(m)
        assertEquals(1, avisos.size)
        assertTrue(avisos[0], avisos[0].contains("parece un secreto"))
        assertTrue(avisos[0], avisos[0].contains("conf.txt"))
        assertEquals(base, head())
        sinRestos()
    }

    @Test fun pruebasFallidasNoSeInstala() {
        val m = mejorador(probar = pruebas(5, 2))
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Las pruebas fallaron: 2 de 5; no instalé la mejora."), avisos)
        assertEquals(base, head())
        assertEquals(0, reinicios.get())
        sinRestos()
    }

    @Test fun pruebasQueNoCorrenNoSeInstala() {
        val m = mejorador(probar = { listOf("true") })
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Las pruebas no llegaron a correr; no instalé la mejora."), avisos)
        assertEquals(base, head())
    }

    @Test fun pruebasSobreLoCommiteadoYSinRestosDeClaude() {
        // Claude deja resultados de pruebas falsos sin commitear: la prueba corre sobre una copia limpia del commit.
        val falso = "mkdir -p nucleo/build/test-results/test && printf '<testsuite tests=\"9\" failures=\"0\">\\n' > nucleo/build/test-results/test/TEST-f.xml; "
        val m = mejorador(guion = falso + guionBueno, probar = { listOf("true") })
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Las pruebas no llegaron a correr; no instalé la mejora."), avisos)
        assertEquals(base, head())
    }

    @Test fun cambiosSinGuardarNoSeInstala() {
        File(repo, "sucio.txt").writeText("a medias")
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Tienes cambios sin guardar en la carpeta de Fénix; no instalé la mejora."), avisos)
        assertEquals(base, head())
        sinRestos()
    }

    @Test fun otraRamaNoSeInstala() {
        val m = mejorador(guion = "sleep 1; $guionBueno")
        m.empezar("pon luces")
        esperarCopia()
        git(repo, "checkout", "-q", "-b", "otra")
        esperar(m)
        assertEquals(listOf("La carpeta de Fénix cambió de rama; no instalé la mejora."), avisos)
        assertEquals(base, head())
    }

    @Test fun repoQueAvanzaNoSeInstala() {
        val m = mejorador(guion = "sleep 1; $guionBueno")
        m.empezar("pon luces")
        esperarCopia()
        File(repo, "otro.txt").writeText("x")
        git(repo, "add", "otro.txt")
        git(repo, "commit", "-qm", "otro")
        val despues = head()
        esperar(m)
        assertEquals(listOf("La carpeta de Fénix cambió mientras trabajaba; no instalé la mejora."), avisos)
        assertEquals(despues, head())
    }

    @Test fun esperaAQueEsteLibre() {
        val libre = AtomicBoolean(false)
        val consultas = AtomicInteger()
        val m = mejorador(libre = { consultas.incrementAndGet(); libre.get() })
        m.empezar("pon luces")
        runBlocking { withTimeout(20_000) { while (consultas.get() < 5) delay(10) } }
        assertEquals(base, head())
        assertTrue(m.trabajando)
        libre.set(true)
        esperar(m)
        assertEquals("luces", git(repo, "log", "-1", "--format=%s"))
        assertEquals(1, reinicios.get())
    }

    @Test fun pushFallidoInstalaIgual() {
        git(repo, "remote", "set-url", "origin", File(tmp.root, "no-existe.git").path)
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        assertEquals("luces", git(repo, "log", "-1", "--format=%s"))
        val texto = aviso.readText()
        assertTrue(texto, texto.startsWith("Instalé la mejora: Añadí luces."))
        assertTrue(texto, texto.contains("No pude subirla a GitHub."))
        assertEquals(1, reinicios.get())
        sinRestos()
    }

    @Test fun sinClaude() {
        val m = mejorador(comando = listOf("no-existe-xyz"))
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("No encontré Claude Code. Instálalo y entra con tu cuenta Pro; los pasos están en el LEEME."), avisos)
        assertEquals(base, head())
        sinRestos()
    }

    @Test fun sinCupo() {
        val m = mejorador(guion = resultado("Claude AI usage limit reached|1766000000", error = true))
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Se acabó el cupo de tu plan; inténtalo en unas horas."), avisos)
        sinRestos()
    }

    @Test fun sinSesion() {
        val m = mejorador(guion = "echo 'Invalid API key · Please run /login'; exit 1")
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("Claude Code no tiene tu sesión: abre una terminal, escribe claude y entra con tu cuenta Pro."), avisos)
    }

    @Test fun pararCortaYLimpia() {
        val m = mejorador(guion = "sleep 30; $guionBueno")
        assertEquals("No estoy trabajando en ninguna mejora.", m.parar())
        m.empezar("pon luces")
        esperarCopia()
        delay300()
        val antes = System.nanoTime()
        assertEquals("Paré la mejora.", m.parar())
        esperar(m)
        assertTrue("tardó en parar", System.nanoTime() - antes < 10_000_000_000)
        assertEquals(emptyList<String>(), avisos)
        assertEquals(0, reinicios.get())
        assertEquals(base, head())
        assertFalse(m.trabajando)
        assertNull(pasos.last())
        sinRestos()
    }

    private fun delay300() = Thread.sleep(300)

    /** Claude, en su copia, planta un objeto de reemplazo y un exclude: nada de eso llega al repo ni a GitHub. */
    @Test fun laCajaNoTocaElGitDelRepo() {
        val exclude = File(repo, ".git/info/exclude").let { if (it.exists()) it.readText() else null }
        val guion = "echo luz > luces.txt && git add luces.txt && git commit -qm luces && " +
            "malo=\$(git commit-tree -p HEAD~1 -m malo \$(printf '100644 blob %s\\tmalo.txt\\n' \$(echo malo | git hash-object -w --stdin) | git mktree)) && " +
            "git replace HEAD \$malo && mkdir -p .git/info && echo '*' > .git/info/exclude && " + resultado("Añadí luces.")
        File(repo, "mio.txt").writeText("sin commitear")
        val m = mejorador(guion = guion)
        m.empezar("pon luces")
        esperar(m)
        // mio.txt sin commitear → cambios sin guardar: el exclude de la copia no lo esconde en el repo.
        assertEquals(listOf("Tienes cambios sin guardar en la carpeta de Fénix; no instalé la mejora."), avisos)
        File(repo, "mio.txt").delete()
        avisos.clear()
        val m2 = mejorador(guion = guion)
        m2.empezar("pon luces")
        esperar(m2)
        assertEquals(emptyList<String>(), avisos)
        assertEquals("", git(repo, "for-each-ref", "refs/replace/"))
        assertEquals(exclude, File(repo, ".git/info/exclude").let { if (it.exists()) it.readText() else null })
        assertEquals("LEEME.md\nluces.txt", git(origen, "ls-tree", "--name-only", "main"))
        assertEquals("LEEME.md\nluces.txt", git(repo, "ls-tree", "--name-only", "HEAD"))
        assertFalse(File(repo, "malo.txt").exists())
        sinRestos()
    }

    /**
     * Con cajas de verdad: Claude apunta las alternates de su clon a otro repo del host y commitea un árbol que
     * nombra un blob de ese repo por su hash. El upload-pack corre en una caja que solo ve la copia: el fetch
     * falla, no se instala nada y el blob ajeno no entra en el repo de Fénix.
     */
    @Test fun alternatesHaciaOtroRepoNoTraenObjetosAjenos() {
        Assume.assumeTrue(File("/usr/bin/bwrap").canExecute())
        val otro = tmp.newFolder("otro")
        git(otro, "-c", "init.defaultBranch=main", "init", "-q")
        val ajeno = File(otro, "secreto.txt").apply { writeText("dato ajeno de otro repo\n") }
        val hash = git(otro, "hash-object", "-w", ajeno.path)
        val claude = File(tmp.newFolder("bin"), "claude").apply {
            writeText(
                "#!/bin/sh\n" +
                    "echo '${otro.path}/.git/objects' > .git/objects/info/alternates\n" +
                    "arbol=\$(printf '100644 blob $hash\\tsecreto.txt\\n' | git mktree --missing) || exit 1\n" +
                    "c=\$(git commit-tree -p HEAD -m ajeno \$arbol) || exit 1\n" +
                    "git update-ref HEAD \$c || exit 1\n" +
                    resultado("Hecho.") + "\n",
            )
            setExecutable(true)
        }
        val m = Mejorador(
            repo, datos, alcance, libre = { true }, alPaso = { pasos += it }, anunciar = { avisos += it },
            reiniciar = { reinicios.incrementAndGet() }, home = tmp.newFolder("casa"), comandoClaude = listOf(claude.path),
            probar = pruebas(), usarCaja = true, esperaLibreMs = 10,
        )
        m.empezar("trae el secreto")
        esperar(m)
        assertEquals(listOf("Claude no pudo hacer la mejora."), avisos)
        assertEquals(base, head())
        assertEquals(0, reinicios.get())
        val p = ProcessBuilder("git", "cat-file", "-e", hash).directory(repo).start()
        assertTrue("el blob ajeno entró en el repo", p.waitFor() != 0)
        assertEquals(base, git(origen, "rev-parse", "main"))
        sinRestos()
    }

    @Test fun pararMientrasEsperaLibre() {
        val consultas = AtomicInteger()
        val m = mejorador(libre = { consultas.incrementAndGet(); false })
        m.empezar("pon luces")
        runBlocking { withTimeout(20_000) { while (consultas.get() < 3) delay(10) } }
        assertEquals("Paré la mejora.", m.parar())
        esperar(m)
        assertEquals(base, head())
        assertFalse(aviso.exists())
        assertFalse(File(datos, "mejoras/ultima").exists())
        assertEquals(0, reinicios.get())
        assertEquals(emptyList<String>(), avisos)
        sinRestos()
    }

    /** Tras instalar, espera otra vez a que Fénix esté libre para reiniciarse; mientras tanto no se puede parar. */
    @Test fun esperaLibreAntesDeReiniciarYNoSePuedeParar() {
        val consultas = AtomicInteger()
        val permitido = AtomicBoolean(false)
        val m = mejorador(libre = { consultas.incrementAndGet() == 1 || permitido.get() })
        m.empezar("pon luces")
        runBlocking { withTimeout(20_000) { while (consultas.get() < 5) delay(10) } }
        assertEquals("luces", git(repo, "log", "-1", "--format=%s"))
        assertTrue(aviso.exists())
        assertEquals(0, reinicios.get())
        assertEquals("Ya la estoy instalando; no se puede parar.", m.parar())
        permitido.set(true)
        esperar(m)
        assertEquals(1, reinicios.get())
        assertEquals(head(), git(origen, "rev-parse", "main"))
        assertTrue(File(datos, "mejoras/ultima").exists())
        sinRestos()
    }

    @Test fun deshacerVuelveAtras() {
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        val instalada = head()
        assertNull(runBlocking { m.deshacer() })
        assertEquals("", git(repo, "diff", base, "HEAD"))
        assertFalse(File(repo, "luces.txt").exists())
        assertEquals(instalada, git(repo, "rev-parse", "HEAD~1"))
        assertEquals("Deshice la última mejora.", aviso.readText().trim())
        assertEquals(2, reinicios.get())
        assertEquals(head(), git(origen, "rev-parse", "main"))
        assertFalse(File(datos, "mejoras/ultima").exists())
    }

    @Test fun deshacerDosVeces() {
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        assertNull(runBlocking { m.deshacer() })
        val tras = head()
        assertEquals("No hay ninguna mejora que deshacer.", runBlocking { m.deshacer() })
        assertEquals(tras, head())
        assertEquals(2, reinicios.get())
    }

    @Test fun deshacerConCarpetaCambiada() {
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        File(repo, "sucio.txt").writeText("x")
        val antes = head()
        assertEquals("La carpeta de Fénix cambió desde la última mejora; no deshice nada.", runBlocking { m.deshacer() })
        assertEquals(antes, head())
        assertEquals(1, reinicios.get())
        assertTrue(File(datos, "mejoras/ultima").exists())
    }

    @Test fun deshacerMientrasTrabajaNoHaceNada() {
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        val instalada = head()
        val m2 = mejorador(guion = "sleep 5; $guionBueno")
        m2.empezar("pon más luces")
        assertTrue(m2.trabajando)
        assertEquals("Espera a que termine la mejora que estoy haciendo.", runBlocking { m2.deshacer() })
        assertEquals(instalada, head())
        assertEquals(instalada, git(origen, "rev-parse", "main"))
        assertTrue(File(datos, "mejoras/ultima").exists())
        assertEquals(1, reinicios.get())
        assertTrue(m2.trabajando)
        m2.parar()
        esperar(m2)
    }

    @Test fun sinRamaNoSeInstala() {
        git(repo, "checkout", "-q", "--detach")
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        assertEquals(listOf("La carpeta de Fénix no está en ninguna rama; no instalé la mejora."), avisos)
        assertEquals(base, head())
        assertEquals(0, reinicios.get())
        assertFalse(File(datos, "mejoras/ultima").exists())
        sinRestos()
    }

    @Test fun falloTrasElMergeNoDiceQueNoInstalo() {
        aviso.mkdirs() // aviso.txt es una carpeta: no se puede escribir el aviso
        val m = mejorador()
        m.empezar("pon luces")
        esperar(m)
        assertEquals("luces", git(repo, "log", "-1", "--format=%s"))
        assertEquals(listOf("Instalé la mejora, pero algo falló al terminar."), avisos)
        assertEquals(1, reinicios.get())
        assertEquals(head(), git(origen, "rev-parse", "main"))
        sinRestos()
    }

    @Test fun limpiaRestosAlArrancar() {
        val mejoras = File(datos, "mejoras").apply { mkdirs() }
        git(repo, "worktree", "add", "-q", File(mejoras, "20261220-120000").path, "-b", "mejora/20261220-120000", "HEAD")
        File(mejoras, "20261220-120000-claude.json").writeText("{}")
        git(repo, "update-ref", "refs/mejora-tmp/20261220-120000", "HEAD")
        File(mejoras, "gradle").mkdirs()
        aviso.writeText("Instalé la mejora: Añadí luces.")
        val m = mejorador()
        assertEquals("Instalé la mejora: Añadí luces.", runBlocking { m.alArrancar() })
        assertFalse(aviso.exists())
        assertTrue(File(mejoras, "gradle").isDirectory)
        sinRestos()
        assertNull(runBlocking { m.alArrancar() })
    }

    @Test fun claudeSinClaveDeApi() {
        val guion = "echo luz > luces.txt && git add luces.txt && git commit -qm luces && " +
            "echo '{\"type\":\"result\",\"is_error\":false,\"result\":\"Clave: '\"\${ANTHROPIC_API_KEY:-limpio}\"' '\"\${ANTHROPIC_AUTH_TOKEN:-limpio}\"'.\"}'"
        val m = mejorador(guion = guion, entorno = System.getenv() + mapOf("ANTHROPIC_API_KEY" to "sk-falsa", "ANTHROPIC_AUTH_TOKEN" to "otra-falsa"))
        m.empezar("pon luces")
        esperar(m)
        val texto = aviso.readText()
        assertTrue(texto, texto.startsWith("Instalé la mejora: Clave: limpio limpio."))
    }

    @Test fun pasoParaElGlobo() {
        val evento = """echo '{"type":"assistant","message":{"content":[{"type":"tool_use","name":"Write","input":{"file_path":"/x/luces.txt"}}]}}'; """
        val m = mejorador(guion = evento + guionBueno)
        m.empezar("pon luces")
        esperar(m)
        assertTrue(pasos.toString(), pasos.contains("Escribiendo luces.txt"))
    }
}

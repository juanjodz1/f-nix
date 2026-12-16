package com.fenixasistente.pc.navegador

import com.microsoft.playwright.BrowserContext
import com.microsoft.playwright.BrowserType
import com.microsoft.playwright.Locator
import com.microsoft.playwright.Mouse
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import com.microsoft.playwright.PlaywrightException
import com.microsoft.playwright.options.KeyboardModifier
import com.microsoft.playwright.options.LoadState
import com.microsoft.playwright.options.MouseButton
import com.microsoft.playwright.options.ScreenshotType
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.text.Normalizer
import java.util.concurrent.Executors

/**
 * El Chromium de Fénix, que entiende las acciones de `browser_toolset_20260801`.
 * Usa un perfil temporal vacío (sin las cuentas de Juan) que se borra al cerrar.
 * Todo Playwright corre en un solo hilo: Playwright no se puede usar desde varios hilos a la vez.
 */
class NavegadorPlaywright(
    private val ejecutable: Path? = buscarChromium(),
    private val visible: Boolean = true,
) : Navegador {
    private val hiloExec = Executors.newSingleThreadExecutor { r -> Thread(r, "fenix-navegador").apply { isDaemon = true } }
    private val hilo = hiloExec.asCoroutineDispatcher()

    private var playwright: Playwright? = null
    private var contexto: BrowserContext? = null
    private var perfil: Path? = null
    private var cerradoPorFuera = false

    private val pestanas = LinkedHashMap<String, Page>()
    /** Un solo contador para todas las pestañas: una ref nunca se repite, así no se hace clic en otra pestaña. */
    private var siguienteRef = 1
    private var activa: String? = null
    private var numeroPestana = 0
    private val abiertasAhora = mutableListOf<String>()

    override suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion = withContext(hilo) {
        if (cerradoPorFuera) return@withContext cerrado()
        if (contexto == null) abrir()
        abiertasAhora.clear()
        try {
            val antes = huella()
            val r = hacer(accion, entrada)
            if (cerradoPorFuera) return@withContext cerrado()
            if (r.pestanas == null && !r.error && (huella() != antes || abiertasAhora.isNotEmpty()))
                ResultadoAccion(r.texto, r.png, inventario(), abiertasAhora.toList())
            else r
        } catch (e: CancellationException) {
            throw e
        } catch (e: NavegadorNoArranca) {
            throw e
        } catch (e: Exception) {
            // Cualquier cosa rara (entrada mal formada, pestaña cerrada a medias) es un error que Claude puede ver.
            if (cerradoPorFuera || contexto == null || e is PlaywrightException && !vivo()) cerrado()
            else ResultadoAccion(texto = "Error: " + (e.message ?: e.javaClass.simpleName).lineSequence().first().take(300), error = true)
        }
    }

    /** La ventana se cerró desde fuera: se limpia todo para que la próxima acción abra un navegador nuevo. */
    private fun cerrado(): ResultadoAccion {
        limpiar()
        cerradoPorFuera = false
        return ResultadoAccion(texto = CERRADO, error = true)
    }

    private fun vivo(): Boolean = try { contexto?.pages(); contexto?.browser()?.isConnected ?: (contexto != null) } catch (_: Exception) { false }

    /** Cierra el navegador y borra el perfil temporal. */
    override fun cerrar() {
        runBlocking(hilo) { limpiar() }
    }

    /** Para pruebas: mata Chromium desde fuera (como cerrar la ventana mientras Claude piensa). */
    internal fun matarParaPrueba() {
        val dir = perfil ?: return
        ProcessBuilder("pkill", "-f", dir.toString()).start().waitFor()
        Thread.sleep(1500)
    }

    /** Para pruebas: cierra la ventana como si Juan la cerrara. */
    internal fun cerrarParaPrueba() {
        runBlocking(hilo) { contexto?.close() }
    }

    // ---------- abrir y cerrar ----------

    private fun abrir() {
        val exe = ejecutable ?: throw NavegadorNoArranca("No encontré Chromium. Instálalo con: sudo pacman -S chromium")
        try {
            val pw = playwright ?: Playwright.create(
                Playwright.CreateOptions().setEnv(mapOf("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD" to "1")),
            ).also { playwright = it }
            val dir = Files.createTempDirectory("fenix-navegador").also { perfil = it }
            val ctx = pw.chromium().launchPersistentContext(
                dir,
                BrowserType.LaunchPersistentContextOptions()
                    .setExecutablePath(exe)
                    .setHeadless(!visible)
                    .setViewportSize(ANCHO, ALTO)
                    .setDeviceScaleFactor(1.0)
                    .setAcceptDownloads(false),
            )
            contexto = ctx
            ctx.onPage { registrar(it) }
            ctx.onClose { if (contexto === it) cerradoPorFuera = true }
            ctx.pages().forEach { registrar(it) }
            if (pestanas.isEmpty()) ctx.newPage()
            abiertasAhora.clear()
            activa = pestanas.keys.first()
        } catch (e: PlaywrightException) {
            limpiar()
            throw NavegadorNoArranca("No pude abrir Chromium: " + (e.message ?: "").lineSequence().first())
        }
    }

    private fun registrar(p: Page) {
        if (pestanas.containsValue(p)) return
        val id = "tab-" + (++numeroPestana)
        pestanas[id] = p
        abiertasAhora += id
        p.onClose { cerrada ->
            val i = pestanas.entries.firstOrNull { it.value === cerrada }?.key ?: return@onClose
            pestanas.remove(i)
            if (activa == i) activa = pestanas.keys.lastOrNull()
        }
    }

    private fun limpiar() {
        val ctx = contexto
        contexto = null
        try { ctx?.close() } catch (_: Exception) {}
        try { playwright?.close() } catch (_: Exception) {}
        playwright = null
        pestanas.clear(); siguienteRef = 1; activa = null; numeroPestana = 0
        perfil?.toFile()?.deleteRecursively()
        perfil = null
    }

    // ---------- estado de pestañas ----------

    private fun pagina(entrada: JsonObject): Page {
        val id = entrada.txt("tab_id") ?: activa ?: throw PlaywrightException("no hay pestañas abiertas")
        return pestanas[id] ?: throw PlaywrightException("la pestaña $id no existe")
    }

    private fun idDe(p: Page) = pestanas.entries.first { it.value === p }.key

    // Copia: leer el título puede disparar el cierre de una pestaña, que la quita del mapa.
    private fun inventario(): List<Pestana> = pestanas.entries.toList().map { (id, p) ->
        Pestana(id, limpio(seguro { p.title() } ?: ""), limpio(seguro { p.url() } ?: ""), id == activa)
    }

    private fun huella(): String = inventario().joinToString("|") { "${it.id} ${it.url} ${it.titulo} ${it.activa}" }

    private fun limpio(s: String) = s.filter { it >= ' ' && it != ' ' && it != ' ' }.take(4096)

    private fun <T> seguro(f: () -> T): T? = try { f() } catch (_: Exception) { null }

    // ---------- acciones ----------

    private fun hacer(accion: String, e: JsonObject): ResultadoAccion = when (accion) {
        "navigate" -> navegar(pagina(e), e.txt("url") ?: "")
        "screenshot" -> ResultadoAccion(png = pagina(e).screenshot(Page.ScreenshotOptions().setType(ScreenshotType.PNG)))
        "zoom" -> zoom(pagina(e), e)
        "left_click" -> clic(pagina(e), e, MouseButton.LEFT, 1)
        "right_click" -> clic(pagina(e), e, MouseButton.RIGHT, 1)
        "middle_click" -> clic(pagina(e), e, MouseButton.MIDDLE, 1)
        "double_click" -> clic(pagina(e), e, MouseButton.LEFT, 2)
        "triple_click" -> clic(pagina(e), e, MouseButton.LEFT, 3)
        "hover" -> objetivo(pagina(e), e["target"]?.jsonObject,
            { it.hover(); ok("Hovered.") }, { p, x, y -> p.mouse().move(x, y); ok("Hovered.") })
        "left_click_drag" -> {
            val p = pagina(e); val (x0, y0) = coordenada(e["from"]?.jsonObject); val (x1, y1) = coordenada(e["target"]?.jsonObject)
            p.mouse().move(x0, y0); p.mouse().down(); p.mouse().move(x1, y1, Mouse.MoveOptions().setSteps(10)); p.mouse().up()
            esperar(p); ok("Dragged.")
        }
        "left_mouse_down" -> { val p = pagina(e); val (x, y) = coordenada(e["target"]?.jsonObject); p.mouse().move(x, y); p.mouse().down(); ok("Mouse down.") }
        "left_mouse_up" -> { val p = pagina(e); val (x, y) = coordenada(e["target"]?.jsonObject); p.mouse().move(x, y); p.mouse().up(); esperar(p); ok("Mouse up.") }
        "mouse_move" -> { val p = pagina(e); val (x, y) = coordenada(e["target"]?.jsonObject); p.mouse().move(x, y); ok("Mouse moved.") }
        "scroll" -> {
            val p = pagina(e); val (x, y) = coordenada(e["target"]?.jsonObject)
            val n = (e.ent("scroll_amount") ?: 3).coerceIn(1, 10) * 100.0
            val (dx, dy) = when (e.txt("scroll_direction")) {
                "up" -> 0.0 to -n; "down" -> 0.0 to n; "left" -> -n to 0.0; "right" -> n to 0.0
                else -> return error("scroll_direction must be up, down, left or right")
            }
            p.mouse().move(x, y); p.mouse().wheel(dx, dy); p.waitForTimeout(300.0); ok("Scrolled.")
        }
        "scroll_to" -> { porRef(pagina(e), e["target"]?.jsonObject) { it.scrollIntoViewIfNeeded(); ok("Scrolled to element.") } }
        "type" -> { val p = pagina(e); p.keyboard().type(e.txt("text") ?: ""); ok("Typed.") }
        "key" -> {
            val p = pagina(e); val veces = (e.ent("repeat") ?: 1).coerceIn(1, 100)
            val teclas = teclasPlaywright(e.txt("text") ?: "")
            if (teclas.isEmpty()) return error("text is required")
            repeat(veces) { teclas.forEach { p.keyboard().press(it) } }
            esperar(p); ok("Pressed ${e.txt("text")}.")
        }
        "hold_key" -> {
            val p = pagina(e); val seg = (e.num("duration") ?: 0.0).coerceIn(0.0, 30.0)
            val teclas = teclasPlaywright(e.txt("text") ?: "").firstOrNull() ?: return error("text is required")
            val partes = teclas.split("+")
            partes.forEach { p.keyboard().down(it) }; p.waitForTimeout(seg * 1000); partes.reversed().forEach { p.keyboard().up(it) }
            ok("Held ${e.txt("text")}.")
        }
        "wait" -> { val p = pagina(e); p.waitForTimeout((e.num("duration") ?: 1.0).coerceIn(0.0, 30.0) * 1000); ok("Waited.") }
        "read_page" -> leer(pagina(e), e.txt("filter"), e.ent("depth") ?: 15, e.txt("ref"))
        "find" -> buscar(pagina(e), e.txt("query") ?: "")
        "get_page_text" -> {
            val t = pagina(e).evaluate("() => (document.querySelector('main') || document.body)?.innerText || ''") as String
            ok(if (t.length > LIMITE) t.take(LIMITE) + "\n[Text truncated at $LIMITE characters.]" else t)
        }
        "form_input" -> formulario(pagina(e), e)
        "new_tab" -> {
            val ctx = contexto!!; val p = ctx.newPage()
            activa = idDe(p); p.bringToFront()
            ResultadoAccion(pestanas = inventario(), abiertas = listOf(activa!!))
        }
        "list_tabs" -> ResultadoAccion(pestanas = inventario())
        "switch_tab" -> {
            val id = e.txt("tab_id"); val p = pestanas[id] ?: return error("tab $id does not exist")
            activa = id; p.bringToFront(); ResultadoAccion(pestanas = inventario())
        }
        "close_tab" -> {
            val id = e.txt("tab_id"); val p = pestanas[id] ?: return error("tab $id does not exist")
            if (pestanas.size == 1) { p.navigate("about:blank"); ResultadoAccion(pestanas = inventario()) }
            else { p.close(); ResultadoAccion(pestanas = inventario()) }
        }
        else -> error("$accion is not available in this browser.")
    }

    private fun ok(t: String) = ResultadoAccion(texto = t)
    private fun error(t: String) = ResultadoAccion(texto = "Error: $t", error = true)

    private fun navegar(p: Page, url: String): ResultadoAccion {
        val opciones = Page.NavigateOptions().setTimeout(30_000.0)
        when (url) {
            "back" -> p.goBack(Page.GoBackOptions().setTimeout(30_000.0))
            "forward" -> p.goForward(Page.GoForwardOptions().setTimeout(30_000.0))
            "reload" -> p.reload(Page.ReloadOptions().setTimeout(30_000.0))
            else -> {
                val u = urlParaNavegar(url) ?: return error("only http and https URLs are allowed.")
                p.navigate(u, opciones)
            }
        }
        return ResultadoAccion(texto = "Navigated to ${p.url()}", pestanas = inventario(), abiertas = abiertasAhora.toList())
    }

    private fun zoom(p: Page, e: JsonObject): ResultadoAccion {
        val r = e["region"]?.jsonArray?.map { it.jsonPrimitive.doubleOrNull ?: 0.0 } ?: return error("region is required")
        if (r.size != 4 || r[2] <= r[0] || r[3] <= r[1]) return error("region must be [x0, y0, x1, y1]")
        val clip = com.microsoft.playwright.options.Clip(r[0], r[1], r[2] - r[0], r[3] - r[1])
        return ResultadoAccion(png = p.screenshot(Page.ScreenshotOptions().setType(ScreenshotType.PNG).setClip(clip)))
    }

    private fun clic(p: Page, e: JsonObject, boton: MouseButton, veces: Int): ResultadoAccion {
        val mods = (e.txt("modifiers") ?: "").split("+").mapNotNull { m ->
            when (m.trim().lowercase()) {
                "shift" -> KeyboardModifier.SHIFT; "ctrl", "control" -> KeyboardModifier.CONTROL
                "alt", "option" -> KeyboardModifier.ALT; "cmd", "meta", "super", "win" -> KeyboardModifier.META
                else -> null
            }
        }
        val r = objetivo(p, e["target"]?.jsonObject,
            { it.click(Locator.ClickOptions().setButton(boton).setClickCount(veces).setModifiers(mods).setTimeout(10_000.0)); ok("Clicked.") },
            { pg, x, y ->
                val teclas = mods.map { it.nombreTecla() }
                teclas.forEach { pg.keyboard().down(it) }
                pg.mouse().click(x, y, Mouse.ClickOptions().setButton(boton).setClickCount(veces))
                teclas.reversed().forEach { pg.keyboard().up(it) }
                ok("Clicked.")
            })
        if (!r.error) esperar(p)
        return r
    }

    private fun KeyboardModifier.nombreTecla() = when (this) {
        KeyboardModifier.SHIFT -> "Shift"; KeyboardModifier.CONTROL -> "Control"; KeyboardModifier.ALT -> "Alt"
        else -> "Meta"
    }

    /** Ejecuta sobre una ref (`{"type":"ref"}`) o sobre una coordenada (`{"type":"coordinate"}`). */
    private fun objetivo(
        p: Page, t: JsonObject?,
        conRef: (Locator) -> ResultadoAccion,
        conPunto: (Page, Double, Double) -> ResultadoAccion,
    ): ResultadoAccion = when (t?.txt("type")) {
        "ref" -> porRef(p, t, conRef)
        "coordinate" -> { val (x, y) = coordenada(t); conPunto(p, x, y) }
        else -> error("target must be a ref or a coordinate.")
    }

    private fun porRef(p: Page, t: JsonObject?, f: (Locator) -> ResultadoAccion): ResultadoAccion {
        val ref = t?.txt("ref") ?: return error("target must be a ref.")
        val loc = p.locator("[data-fenix-ref=\"${ref.replace("\"", "")}\"]")
        if (loc.count() == 0) return ResultadoAccion(
            texto = "Error: $ref is stale or not found on the current page. Re-read the page to get fresh references.", error = true,
        )
        return f(loc.first())
    }

    private fun coordenada(t: JsonObject?): Pair<Double, Double> {
        if (t?.txt("type") != "coordinate") throw PlaywrightException("target must be a coordinate")
        val x = t.num("x") ?: throw PlaywrightException("x is required")
        val y = t.num("y") ?: throw PlaywrightException("y is required")
        return x to y
    }

    /** Tras un clic o una tecla, espera un poco a que la página cargue si navegó. */
    private fun esperar(p: Page) {
        try { p.waitForLoadState(LoadState.DOMCONTENTLOADED, Page.WaitForLoadStateOptions().setTimeout(5_000.0)) } catch (_: PlaywrightException) {}
    }

    private fun arbol(p: Page, filtro: String?, profundidad: Int, raiz: String?): String? {
        @Suppress("UNCHECKED_CAST")
        val r = p.evaluate(SCRIPT_ARBOL, mapOf(
            "inicio" to siguienteRef, "filtro" to filtro, "profundidad" to profundidad.coerceAtLeast(1), "raiz" to raiz,
        )) as Map<String, Any?>
        siguienteRef = (r["siguiente"] as Number).toInt()
        return r["texto"] as String?
    }

    private fun leer(p: Page, filtro: String?, profundidad: Int, ref: String?): ResultadoAccion {
        val t = arbol(p, filtro, profundidad, ref)
            ?: return ResultadoAccion(texto = "Error: $ref is stale or not found on the current page. Re-read the page to get fresh references.", error = true)
        val texto = if (t.isBlank()) "(no visible elements)" else t
        return ok(if (texto.length > LIMITE) texto.take(LIMITE) + "\n[Output truncated at $LIMITE characters. Use a smaller depth or a ref to narrow it.]" else texto)
    }

    private fun buscar(p: Page, consulta: String): ResultadoAccion {
        val palabras = sinTildes(consulta).split(Regex("\\W+")).filter { it.length >= 3 }
        if (palabras.isEmpty()) return error("query is required")
        val lineas = (arbol(p, "all", 40, null) ?: "").lines()
        val mejores = lineas.map { it to palabras.count { w -> w in sinTildes(it) } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(20).map { it.first.trim() }
        return ok(if (mejores.isEmpty()) "No matching elements found." else mejores.joinToString("\n"))
    }

    private fun formulario(p: Page, e: JsonObject): ResultadoAccion {
        val valor = e["value"]?.jsonPrimitive ?: return error("value is required")
        return porRef(p, e["target"]?.jsonObject) { loc ->
            val etiqueta = (loc.evaluate("el => el.tagName + ':' + (el.type || '')") as String).lowercase()
            when {
                etiqueta.startsWith("select") -> loc.selectOption(valor.content)
                etiqueta.endsWith(":checkbox") || etiqueta.endsWith(":radio") ->
                    loc.setChecked(valor.booleanOrNull ?: (valor.content.lowercase() == "true"))
                else -> loc.fill(valor.content)
            }
            ok("Set value.")
        }
    }

    companion object {
        const val ANCHO = 1280
        const val ALTO = 720
        private const val LIMITE = 50_000
        private val SCRIPT_ARBOL: String by lazy {
            NavegadorPlaywright::class.java.getResource("/navegador/arbol.js")!!.readText()
        }

        private fun sinTildes(s: String) =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    }
}

/** El Chromium del sistema: `$FENIX_CHROMIUM`, luego `/usr/bin/chromium`, luego Google Chrome. null si no hay. */
fun buscarChromium(): Path? =
    listOfNotNull(System.getenv("FENIX_CHROMIUM"), "/usr/bin/chromium", "/usr/bin/chromium-browser", "/usr/bin/google-chrome-stable")
        .map { Paths.get(it) }.firstOrNull { Files.isExecutable(it) }

private fun JsonObject.txt(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.ent(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull ?: (this[k] as? JsonPrimitive)?.doubleOrNull?.toInt()
private fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.doubleOrNull

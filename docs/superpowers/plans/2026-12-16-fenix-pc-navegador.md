# Navegador manejado por Claude · Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Herramienta `usar_navegador(tarea)`: Fénix abre su Chromium, Claude lo maneja con `browser_toolset_20260801` hasta terminar y Fénix dice el resultado.

**Architecture:** `NavegadorPlaywright` ejecuta las acciones del toolset (31 miembros, 27 activos) en un Chromium visible. `AgenteNavegador` hace el bucle de mensajes con el SDK de Java (espacio beta, para `fallbacks`), pide permiso por voz con una herramienta propia `pedir_permiso` y para a las 40 vueltas. `HerramientaNavegador` lo conecta a Fénix: atajos en 4 idiomas, clave del llavero, modelo de Ajustes.

**Tech Stack:** Kotlin/JVM 21, `com.anthropic:anthropic-java:3.22.0`, `com.microsoft.playwright:playwright:1.66.0`, okhttp MockWebServer (ya está) para pruebas.

**Spec:** `docs/superpowers/specs/2026-12-16-fenix-pc-navegador-design.md`

## Global Constraints

- Modelo por defecto `claude-opus-5-5`; opciones `claude-sonnet-5-5`, `claude-haiku-5-5`. Pensamiento adaptativo (sin `thinking` explícito), `effort` = `high`, `maxTokens` 16000.
- Herramienta del toolset: `{"type":"browser_toolset_20260801"}` sin configs (los 4 opcionales quedan apagados). Cada `tool_result` repite `toolset_name: "browser"`.
- Respaldo: beta `server-side-fallback-2026-07-01` + `fallbacksDefault()`.
- Historial solo por anexión: cada respuesta se añade entera (`addMessage(respuesta)`); nunca se borran capturas viejas.
- Tope: 40 vueltas por tarea.
- Clave solo en el llavero: `secret-tool … aplicacion fenix servicio claude-api` (constante `CLAUDE_CLAVE = "claude-api"`). Nunca a disco ni a logs.
- `navigate` acepta solo http/https (o `back`/`forward`/`reload`); URL sin esquema → https.
- Perfil de Chromium temporal (`Files.createTempDirectory("fenix-navegador")`), borrado al cerrar. Ventana visible, viewport 1280×720.
- Textos al usuario en los 4 idiomas con `idioma.t(es, it, fr, en)`.
- Nada de lo dicho al usuario puede afirmar «listo/hecho» si el bucle no terminó con `end_turn`.

## Review Focus

1. Juan cierra la ventana de Chromium a mitad de tarea → Fénix dice «Cerraste el navegador; paré la tarea», no se cuelga, y la próxima tarea abre uno nuevo. (Tarea 3, `cerrarVentanaYReabrir`)
2. Tarea larga que llega al tope → dice hasta dónde llegó y no dice «listo». (Tarea 4, `paraEnElTope`)
3. Respuesta de Claude con `stop_reason` `refusal` o `max_tokens` → frase clara, sin ejecutar herramientas. (Tarea 4, `rechazoNoEjecuta`)
4. Juan dice «no» al permiso → no se ejecuta nada más y el modelo no sigue. (Tarea 4, `permisoNegadoPara`)
5. Ref vieja tras navegar → error de ref vieja, no clic en el elemento equivocado. (Tarea 3, `refViejaDaError`)

---

### Task 1: Dependencias y permisos encadenados en el núcleo

**Files:**
- Modify: `gradle/libs.versions.toml`, `pc/build.gradle.kts`
- Modify: `nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Herramienta.kt`
- Modify: `nucleo/src/main/kotlin/com/fenixasistente/app/conversacion/Conversador.kt`
- Test: `nucleo/src/test/kotlin/com/fenixasistente/app/conversacion/ConversadorTest.kt`

**Interfaces:**
- Produces: `AccionPendiente(resumen, lectura, ejecutar, siguiente: suspend () -> AccionPendiente? = { null }, alCancelar: suspend () -> Unit = {})`. Tras ejecutar y decir el resultado, el Conversador llama `siguiente()` y, si no es null, pide esa confirmación igual que la primera. Al cancelar (voz o botón) llama `alCancelar()`.

- [ ] **Step 1:** Añadir a libs `anthropic = "3.22.0"` (`com.anthropic:anthropic-java`) y `playwright = "1.66.0"` (`com.microsoft.playwright:playwright`); `implementation` de ambas en `:pc`. Run `./gradlew :pc:dependencies -q --configuration runtimeClasspath | grep -E "anthropic-java|playwright"` → aparecen.
- [ ] **Step 2: Tests que fallan** en ConversadorTest: `confirmacionEncadenadaPideLaSiguiente` (acción con `siguiente` que devuelve otra; dos «sí» por voz → ambas `ejecutar` corren, en orden) y `cancelarLlamaAlCancelar` (un «no» → `alCancelar` corrió una vez, `ejecutar` nunca).
- [ ] **Step 3:** Run `./gradlew :nucleo:test --tests '*ConversadorTest*'` → FAIL (no compila: parámetros nuevos).
- [ ] **Step 4:** Implementar los dos campos con sus valores por defecto (Android no cambia) y su uso en `ejecutar`/`pedirConfirmacion`/`cancelar`.
- [ ] **Step 5:** Run `./gradlew :nucleo:test` → PASS. Commit `nucleo: permisos encadenados y aviso al cancelar`.

### Task 2: Teclas y URLs (funciones puras)

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/navegador/Teclas.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/navegador/TeclasTest.kt`

**Interfaces:**
- Produces: `fun teclasPlaywright(texto: String): List<String>` (una secuencia separada por espacios → una entrada por pulsación, acordes con `+`); `fun urlParaNavegar(url: String): String?` (null = rechazada).

- [ ] **Step 1: Tests:**
  - `teclasPlaywright("Enter") == listOf("Enter")`; `("ctrl+a") == listOf("Control+a")`; `("Backspace Backspace") == listOf("Backspace","Backspace")`; `("ctrl+shift+t") == listOf("Control+Shift+t")`; `("esc") == listOf("Escape")`; `("Return") == listOf("Enter")`; `("cmd+l") == listOf("Meta+l")`; `("page_down") == listOf("PageDown")`; `("Down") == listOf("ArrowDown")`.
  - `urlParaNavegar("example.com") == "https://example.com"`; `("http://a.co/x") == "http://a.co/x"`; `("javascript:alert(1)") == null`; `("file:///etc/passwd") == null`; `("data:text/html,hi") == null`; `("ftp://x") == null`.
- [ ] **Step 2:** Run `./gradlew :pc:test --tests '*TeclasTest*'` → FAIL.
- [ ] **Step 3:** Implementar. Alias de modificadores: ctrl/control→Control, alt/option→Alt, shift→Shift, cmd/super/meta/win→Meta; de teclas: esc→Escape, return/enter→Enter, up/down/left/right→Arrow*, page_up/page_down→PageUp/PageDown, space→Space, del→Delete; letra sola queda igual; resto: primera mayúscula.
- [ ] **Step 4:** Run → PASS. Commit `pc: teclas y urls del navegador`.

### Task 3: Navegador con Playwright

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/navegador/Navegador.kt` (interfaz y tipos)
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/navegador/NavegadorPlaywright.kt`
- Create: `pc/src/main/resources/navegador/arbol.js` (árbol con refs)
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/navegador/NavegadorPlaywrightTest.kt`

**Interfaces:**
- Produces:
  - `data class Pestana(val id: String, val titulo: String, val url: String, val activa: Boolean)`
  - `data class ResultadoAccion(val texto: String? = null, val png: ByteArray? = null, val pestanas: List<Pestana>? = null, val abiertas: List<String> = emptyList(), val error: Boolean = false)` (`abiertas` = ids de `tab_opened`).
  - `interface Navegador { suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion; fun cerrar() }`
  - `class NavegadorPlaywright(ejecutable: Path? = buscarChromium()) : Navegador` — abre al primer uso; si la ventana se cerró, la próxima acción da `ResultadoAccion(error=true, texto=CERRADO)` y la siguiente tarea abre otra.
  - `fun buscarChromium(): Path?` — primer existente entre `$FENIX_CHROMIUM`, `/usr/bin/chromium`, `/usr/bin/google-chrome-stable`; null = el que baja Playwright.
  - `const val CERRADO = "browser_closed"`.
- Reglas: refs `ref_N` con contador por pestaña que nunca se reinicia; `arbol.js` marca cada nodo con `data-fenix-ref` y devuelve líneas `rol "nombre" [ref_N]`; ref inexistente → `error=true`, texto `Error: ref_3 is stale or not found on the current page. Re-read the page to get fresh references.`; `read_page` corta a 50 000 caracteres y lo dice; `find` = hasta 20 líneas del árbol que contengan las palabras de `query` (sin tildes ni mayúsculas); `get_page_text` = `innerText` del `main` o `body`. Ids de pestaña `tab-1`, `tab-2`…; las que abre la página (popups) también se registran y salen en `abiertas`. Acciones de pestañas devuelven solo `pestanas`; las demás, `pestanas` cuando cambió URL o título. Miembros apagados o desconocidos → `error=true`. Si Chromium no arranca (no está instalado ni se pudo bajar), `ejecutar` lanza `NavegadorNoArranca(mensaje)` y el agente lo convierte en `Falla` («No pude abrir Chromium. Instálalo con: sudo pacman -S chromium»).

- [ ] **Step 1: Tests** (servir HTML con MockWebServer; `Assume.assumeTrue(buscarChromium() != null)` y en el contenedor `FENIX_CHROMIUM=/opt/pw-browsers/chromium-1243/chrome-linux/chrome`, `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`):
  - `navegaYLeeArbol`: `navigate {url}` → `pestanas[0].titulo == "Prueba"`; `read_page {filter:"interactive"}` contiene `button "Enviar" [ref_`.
  - `clicPorRefEscribeYTecla`: clic en la ref del textbox, `type "hola"`, `key "Enter"` → el formulario de prueba pone «hola» en el título.
  - `clicPorCoordenada`: botón en (100,100) cambia el título.
  - `capturaEsPng1280x720`: `screenshot` → png con ancho 1280 y alto 720.
  - `refViejaDaError`: ref de la página A usada tras navegar a B → `error == true` y texto con `stale`.
  - `pestanasNuevaCambiarCerrar`: `new_tab` → 2 pestañas, `abiertas == listOf("tab-2")`; `switch_tab tab-1` → activa tab-1; `close_tab tab-2` → 1.
  - `rechazaEsquemaPeligroso`: `navigate javascript:…` → `error == true`.
  - `cerrarVentanaYReabrir`: cerrar el navegador por fuera (`browser.close()` del lado de prueba vía método interno `cerrarParaPrueba()`) → próxima acción `texto == CERRADO`; luego `navigate` funciona otra vez.
- [ ] **Step 2:** Run `FENIX_CHROMIUM=… ./gradlew :pc:test --tests '*NavegadorPlaywrightTest*'` → FAIL.
- [ ] **Step 3:** Implementar. Todo Playwright en un solo hilo (`Executors.newSingleThreadExecutor().asCoroutineDispatcher()`), porque Playwright no es seguro entre hilos. `left_click_drag`/`mouse_*`/`scroll` con `page.mouse()`; `scroll` = `wheel` de 100 px por notch; `zoom` = captura con `clip`; `wait`/`hold_key` acotados a 0–30 s; `form_input` → `selectOption`/`setChecked`/`fill` según la etiqueta.
- [ ] **Step 4:** Run → PASS. Commit `pc: navegador de Fénix con Playwright`.

### Task 4: Agente (bucle con Claude)

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/navegador/AgenteNavegador.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/navegador/AgenteNavegadorTest.kt`

**Interfaces:**
- Consumes: `Navegador`, `ResultadoAccion`, `Pestana` (Tarea 3).
- Produces:
  - `sealed interface Paso { data class Fin(val texto: String, val costoUsd: Double) ; data class Permiso(val resumen: String, val costoUsd: Double) ; data class Tope(val texto: String, val costoUsd: Double) ; data class Falla(val mensaje: String) }`
  - `class AgenteNavegador(cliente: AnthropicClient, navegador: Navegador, modelo: String, idioma: IdiomaActual, maxVueltas: Int = 40)` con `suspend fun empezar(tarea: String): Paso` y `suspend fun responderPermiso(si: Boolean): Paso` (con `false` devuelve `Fin` con «Vale, no lo hice.» sin llamar a la API).
  - `fun costoUsd(modelo: String, entrada: Long, escrituraCache: Long, lecturaCache: Long, salida: Long): Double` — precios por millón: opus 4/20 (lectura caché 0.20), sonnet 2/10 (0.10), haiku 0.10/0.50 (0.01); escritura de caché ×1.25.
- Reglas: herramienta propia `pedir_permiso {resumen: string}` (strict); prompt de sistema fijo (español; responde en el idioma de la tarea): usar `pedir_permiso` antes de comprar, pagar, enviar formularios, iniciar sesión, publicar, aceptar términos o descargar; preferir `read_page`/`find` a capturas; terminar con un resumen corto para decir en voz alta. Llamadas de una vuelta en orden; la primera con error corta y las siguientes reciben `is_error` con el texto exacto `Not executed: an earlier action in this turn failed.`. `pedir_permiso` pausa: las llamadas de navegador antes de ella en la misma vuelta ya corrieron, las de después quedan pendientes y se ejecutan tras el «sí». `ResultadoAccion` → `BetaToolResultBlockParam` con `toolsetName("browser")`, bloque de texto, imagen base64 PNG y `browserState` cuando hay `pestanas`. Texto `CERRADO` → `Falla` («Cerraste el navegador; paré la tarea.»). `stop_reason` `refusal` → `Falla` («Claude no quiso hacer esa tarea.»); `max_tokens` → `Falla`. Errores del SDK: `AuthenticationException` → «Claude rechazó la clave. Vuelve a correr configurar-claude.fish.»; `RateLimitException` → «Claude está ocupado; intenta en un minuto.»; `AnthropicIoException` → «No hay internet para Claude.»; otro `AnthropicServiceException` → «Claude respondió con un error: <mensaje>». Caché automática de prompt en la petición si el builder beta la tiene (`cacheControl`); si no, sin caché.

- [ ] **Step 1: Tests** (MockWebServer como API falsa: `AnthropicOkHttpClient.builder().baseUrl(servidor.url("/").toString()).apiKey("prueba").build()`; navegador falso que registra llamadas):
  - `terminaConTextoFinal`: respuesta 1 con `navigate`+`read_page`, respuesta 2 `end_turn` con texto «El menú está abierto.» → `Fin("El menú está abierto.")`, el falso recibió las 2 acciones en orden, y el 2.º cuerpo enviado tiene 2 `tool_result` con `"toolset_name":"browser"`.
  - `primeraFallaCortaLaVuelta`: 3 llamadas, la 2.ª devuelve error → la 3.ª no se ejecuta y su resultado lleva el texto exacto de «Not executed…».
  - `pideYUsaPermiso`: `navigate` + `pedir_permiso{"resumen":"Enviar el formulario"}` + `left_click` → `empezar` da `Permiso("Enviar el formulario")` con solo `navigate` ejecutado; `responderPermiso(true)` ejecuta `left_click` y sigue hasta `Fin`.
  - `permisoNegadoPara`: `responderPermiso(false)` → `Fin` y el servidor no recibió más peticiones.
  - `paraEnElTope`: el servidor siempre pide `screenshot`, `maxVueltas = 3` → `Tope` y 3 peticiones.
  - `rechazoNoEjecuta`: respuesta `stop_reason: "refusal"` con un `tool_use` → `Falla`, el falso no recibió acciones.
  - `claveRechazada`: 401 → `Falla` con «rechazó la clave».
  - `peticionLlevaModeloToolsetYRespaldo`: el 1.er cuerpo tiene `"model":"claude-opus-5-5"`, `"type":"browser_toolset_20260801"`, `"fallbacks":"default"`, `"effort":"high"` y el encabezado `anthropic-beta` contiene `server-side-fallback-2026-07-01`.
  - `costoOpus`: `costoUsd("claude-opus-5-5", 1_000_000, 0, 0, 100_000) == 6.0` (±0.001).
- [ ] **Step 2:** Run `./gradlew :pc:test --tests '*AgenteNavegadorTest*'` → FAIL.
- [ ] **Step 3:** Implementar con `cliente.beta().messages().create(params)`, `BetaBrowserToolset20260801`, `BetaToolUseBlock` (`id()`, `name()`, `toolsetName()`, `_input()` → `JsonObject` de kotlinx vía `toString()`), `addMessage(respuesta)` para anexar.
- [ ] **Step 4:** Run → PASS. Commit `pc: agente que maneja el navegador con Claude`.

### Task 5: Herramienta, atajos, clave, Ajustes y conexión

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/navegador/HerramientaNavegador.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/navegador/AtajoNavegador.kt`
- Create: `pc/configurar-claude.fish`
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/correo/Llavero.kt` (constante `CLAUDE_CLAVE`), `pc/src/main/kotlin/com/fenixasistente/pc/ajustes/AjustesPc.kt` (campo `modeloNube: String = "claude-opus-5-5"`, leído y guardado), pantalla de Ajustes (selector Opus 5.5 / Sonnet 5.5 / Haiku 5.5), `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt` (registrar la herramienta, cerrar el navegador al salir), `pc/LEEME.md` (sección «Navegador con Claude»).
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/navegador/HerramientaNavegadorTest.kt`, `AtajoNavegadorTest.kt`, prueba de AjustesPc existente.

**Interfaces:**
- Consumes: `AgenteNavegador`, `Paso`, `NavegadorPlaywright`, `Llavero`, `AccionPendiente(… siguiente, alCancelar)`.
- Produces: `class HerramientaNavegador(llavero: Llavero, idioma: IdiomaActual, modelo: () -> String, crearAgente: (clave: String, modelo: String) -> AgenteNavegador)` con `nombre = "usar_navegador"`, `parametros = mapOf("tarea" to …)`, `necesitaInternet = true`, `aviso` = «Voy al navegador.» (4 idiomas). `fun atajoNavegador(texto: String, idioma: Idioma): JsonObject?` → `{"tarea": <frase entera>}`.
- Paso → resultado: `Fin` → `Ok(texto + " (≈ US$ x.xx)")` con `externo = true`; `Permiso` → `Confirmar(AccionPendiente(resumen, "¿Puedo <resumen>?", ejecutar = { responderPermiso(true) → texto }, siguiente = { permiso pendiente si lo hubo }, alCancelar = { responderPermiso(false) }))`; `Tope` → `Ok("Llegué al límite de pasos. " + texto)`; `Falla` → `Error(mensaje)`. Sin clave → `Error` con `fish ~/f-nix/pc/configurar-claude.fish`.

- [ ] **Step 1: Tests:**
  - Atajos que coinciden: «usa el navegador para buscar vuelos a Bogotá», «entra a wikipedia y busca Cali», «navega a youtube.com», «juega 2048»; «usa il browser per cercare voli», «gioca a 2048»; «utilise le navigateur pour chercher un vol», «joue à 2048»; «use the browser to find flights», «go to wikipedia and search Cali», «play 2048». Que no: «pon música», «abre firefox», «busca vuelos a Bogotá» (esa sigue siendo `abrir_busqueda`), «juega el América hoy?».
  - `sinClaveExplicaElScript`, `finDiceTextoYCosto`, `permisoDaConfirmar` (y su `ejecutar` llama `responderPermiso(true)`), `falla401DaError`, `topeDiceLimite` — con un `AgenteNavegador` sobre API falsa y navegador falso, como en la Tarea 4.
  - AjustesPc: `modeloNube` se guarda y se lee; archivo viejo sin el campo → `claude-opus-5-5`.
- [ ] **Step 2:** Run `./gradlew :pc:test --tests '*Navegador*' --tests '*AjustesPc*'` → FAIL.
- [ ] **Step 3:** Implementar; `configurar-claude.fish` copia el estilo de `configurar-gmail.fish` (lectura oculta, quitar espacios, comprobar que empiece por `sk-ant-`, `secret-tool store … servicio claude-api`); explica `console.anthropic.com` y el límite de gasto. LEEME: qué hace, cómo poner la clave, costo aproximado, qué viaja a la nube, cómo bajar Chromium si no hay (`sudo pacman -S chromium`).
- [ ] **Step 4:** Run `./gradlew :pc:test :nucleo:test` → PASS (todas). Smoke: `(Xvfb :99 -screen 0 1366x768x24 &); DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q` → sale 124 sin excepciones.
- [ ] **Step 5:** Commit `pc: Fénix usa el navegador con Claude` y push a `claude/jarvis-movil` y `main`.

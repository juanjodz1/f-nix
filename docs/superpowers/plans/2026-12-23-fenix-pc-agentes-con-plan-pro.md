# Escritorio y navegador con el plan Pro — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** El control del escritorio y el navegador funcionan con Claude Code y la cuenta Pro de Juan (sin clave de API), leyendo la pantalla como texto cuando se puede.

**Architecture:** Fénix levanta por tarea un servidor MCP HTTP local (`pc/.../agente/`) que expone las acciones de un `Entorno` (escritorio o navegador) más `pedir_permiso`; lanza `claude -p` apuntando a ese servidor; un `AgenteCodigo` traduce los eventos (permiso pedido, fin, error) al mismo contrato `Paso` que hoy usa `AgenteClaude`, así `HerramientaEscritorio`/`HerramientaNavegador` casi no cambian. Lectura como texto: AT-SPI por D-Bus en el escritorio y la instantánea de accesibilidad de Playwright en el navegador.

**Tech Stack:** Kotlin/JVM, kotlinx.coroutines, kotlinx.serialization, `com.sun.net.httpserver` (JDK), dbus-java 5.2.2 (ya está), Playwright 1.66 (ya está), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-23-fenix-pc-agentes-con-plan-pro-design.md`

## Global Constraints

- Sin dependencias nuevas.
- Toda frase a Juan por `idioma.t(es, it, fr, en)`; `SinFrasesSueltasPcTest` sigue pasando.
- El servidor MCP escucha solo en 127.0.0.1, puerto libre, y rechaza (401) toda petición sin `Authorization: Bearer <clave>`; clave aleatoria de 32 bytes (`SecureRandom`, hex) por tarea; nunca en logs ni en argv (va en el archivo de config MCP, modo 600, en la carpeta temporal 700 de la tarea).
- `claude -p` nunca con `--bare` (exige clave de API). Siempre: `--tools ""`, `--strict-mcp-config`, `--mcp-config <archivo>`, `--setting-sources` sin `user` (verificar con `claude --help` del sistema qué valor no carga hooks/plugins del usuario; si `""` no es válido, usar `project` con la carpeta temporal vacía), `--allowedTools` con cada `mcp__fenix__<herramienta>`, `--output-format stream-json --verbose`, `--max-turns 40`, `--append-system-prompt <reglas del entorno>`. Directorio de trabajo: carpeta temporal vacía, borrada al terminar.
- Seguros en el código de Fénix: `pedir_permiso` bloquea la llamada MCP hasta el «sí»/«no» de Juan; regla de Enter igual que en `AgenteClaude` (reutilizar `Teclas.kt`); resúmenes y preguntas siguen `ajeno = true`.
- Por defecto se usa Claude Code; `AjustesPc.usarClaveApi = false`. Con `true`, el camino actual (`AgenteClaude` con clave del llavero) sin cambios.
- No tocar `pc/mejora/` salvo reutilizar (importar) su `Lanzador`.

## Review Focus

1. Petición al servidor MCP sin clave, con clave equivocada o desde otra interfaz → 401 / no escucha (Task 1 test).
2. Claude pide `pedir_permiso`, Juan dice «no» → la llamada MCP devuelve «no», el proceso `claude` muere y la tarea termina con «Vale, no lo hice.» (Task 2 test).
3. Claude intenta `tecla("Return")` o `escribir("ls\n")` sin «sí» previo a un Enter → la herramienta no lo ejecuta hasta que Juan acepta «Pulsar Enter: …» (Task 2 test).
4. Juan dice «Fénix, para» / callar a mitad de tarea → el proceso `claude` y el servidor MCP se cierran; no quedan huérfanos ni carpetas temporales (Task 2 test).
5. Árbol de accesibilidad enorme (Firefox con muchas pestañas) → `leer_pantalla` recorta (máx. ~400 elementos / 12 000 letras, prioriza la ventana activa) y lo dice (Task 3 test).

---

### Task 1: Servidor MCP local

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/agente/ServidorMcp.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/agente/HerramientaMcp.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/agente/ServidorMcpTest.kt`

**Interfaces:**
- Produces:
  - `sealed interface ContenidoMcp { data class Texto(val texto: String); data class Imagen(val png: ByteArray) }`
  - `data class RespuestaMcp(val contenido: List<ContenidoMcp>, val error: Boolean = false)`
  - `class HerramientaMcp(val nombre: String, val descripcion: String, val esquema: JsonObject, val hacer: suspend (JsonObject) -> RespuestaMcp)`
  - `class ServidorMcp(herramientas: List<HerramientaMcp>, alcance: CoroutineScope)`: `fun arrancar(): Int` (puerto), `val clave: String`, `fun configClaude(): String` (JSON `{"mcpServers":{"fenix":{"type":"http","url":"http://127.0.0.1:<p>/mcp","headers":{"Authorization":"Bearer <k>"}}}}`), `fun cerrar()`.
  - Protocolo (MCP «streamable HTTP», respuestas `application/json`): `POST /mcp` con JSON-RPC 2.0: `initialize` (devuelve `protocolVersion` pedido o `"2025-06-18"`, `capabilities.tools`, `serverInfo {name:"fenix"}`), `notifications/initialized` (202 sin cuerpo), `tools/list`, `tools/call` (contenido `text` / `image` base64 `image/png`, `isError`), `ping`; método desconocido → error JSON-RPC -32601. `GET /mcp` → 405. Lotes (arrays) → aceptar y responder array. Una llamada `hacer` que lanza → `isError: true` con el mensaje.
  - Las llamadas pueden bloquear mucho (permiso): el servidor usa un executor con varios hilos y corre `hacer` en `alcance`.

- [ ] **Step 1: Write the failing tests** (cliente `java.net.http.HttpClient`): `sinClaveDa401`, `claveEquivocadaDa401`, `escuchaSoloEnLocal` (dirección de bind 127.0.0.1), `initializeYToolsList`, `toolsCallTexto`, `toolsCallImagen` (base64 y mimeType), `herramientaQueFallaDaIsError`, `metodoDesconocidoDaMenos32601`, `getDa405`, `notificacionDa202`, `llamadaLentaNoBloqueaOtra` (dos llamadas concurrentes, una espera un `CompletableDeferred`), `configClaudeTieneUrlYClave`.
- [ ] **Step 2: Run** `./gradlew --offline :pc:test --tests '*ServidorMcp*' -q` — Expected: FAIL (no compila)
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew --offline :nucleo:test :pc:test -q` — Expected: exit 0
- [ ] **Step 5: Commit**: `git commit -m "pc: servidor MCP local para los agentes"`

### Task 2: AgenteCodigo — tareas con Claude Code y el plan Pro

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/agente/AgenteCodigo.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/agente/HerramientasEntorno.kt`
- Modify: `pc/.../navegador/AgenteClaude.kt` (extraer interfaz `Agente`), `pc/.../escritorio/HerramientaEscritorio.kt`, `pc/.../navegador/HerramientaNavegador.kt`, `pc/.../escritorio/EscritorioGnome.kt` y `pc/.../navegador/NavegadorPlaywright.kt` (solo exponer lo necesario), `pc/.../ajustes/AjustesPc.kt` (`usarClaveApi: Boolean = false`), `pc/.../ventanas/PantallaAjustes.kt` (casilla), `pc/.../Main.kt`, `pc/LEEME.md`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/agente/AgenteCodigoTest.kt`, tests existentes de las herramientas

**Interfaces:**
- Consumes: `ServidorMcp`, `HerramientaMcp`, `RespuestaMcp` (Task 1); `Lanzador` de `pc/mejora`; `Paso`, `Entorno`, `ResultadoAccion` de `AgenteClaude.kt`; `Teclas.kt`.
- Produces:
  - `interface Agente { suspend fun empezar(tarea: String): Paso; suspend fun responderPermiso(si: Boolean): Paso; suspend fun cerrar() }` — `AgenteClaude` la implementa sin cambiar su comportamiento; `TareaEscritorio.agente` y el agente del navegador pasan a `Agente`.
  - `fun herramientasDe(entorno: Entorno, extra: List<HerramientaMcp>): List<HerramientaMcp>` — traduce las acciones del entorno a herramientas MCP con nombres en español: escritorio `captura`, `clic(x,y,boton?)`, `doble_clic`, `escribir(texto)`, `tecla(combo)`, `desplazar(x,y,direccion,cantidad)`, `mover(x,y)`; navegador `captura`, `clic`, `escribir`, `tecla`, `desplazar`, `ir_a(url)`. Cada una llama `entorno.ejecutar(<acción del toolset actual>, <entrada equivalente>)` y devuelve texto + foto si la hay. Las de lectura como texto llegan como `extra` (Tasks 3 y 4).
  - `class AgenteCodigo(entorno: Entorno, lanzador: Lanzador, idioma: IdiomaActual, extra: List<HerramientaMcp> = emptyList(), comando: List<String> = listOf("claude"), carpetaTemporal: () -> File)`: implements `Agente`.
    - `empezar`: crea carpeta temporal (700), servidor MCP, archivo de config (600), lanza `claude -p <tarea> …` (Global Constraints) en una corrutina; espera el primer evento.
    - Eventos: `pedir_permiso(resumen)` → `Paso.Permiso(resumen, 0.0)` y la llamada MCP espera; Enter sin permiso → `Paso.Permiso(«Pulsar Enter: …»)` igual que `AgenteClaude.resumenEnter`; fin del proceso → `Paso.Fin(texto del evento `result` de stream-json)`; `--max-turns` alcanzado (`subtype: "error_max_turns"`) → `Paso.Tope`; error → `Paso.Falla(frase)`.
    - `responderPermiso(true)`: la llamada pendiente recibe «The user approved: yes, go ahead.» (o se ejecuta la acción con Enter y se devuelve su resultado; un «sí» a «Pulsar Enter» deja `permitido = true`); espera el siguiente evento. `responderPermiso(false)`: mata el proceso, cierra el servidor, borra la carpeta, `Paso.Fin(«Vale, no lo hice.»)`.
    - `cerrar()` (al callar/cancelar o al terminar): mata el proceso, cierra el servidor, borra la carpeta. Idempotente.
    - Frases de error: `claude` no encontrado → «No encuentro Claude Code. Instálalo y abre una terminal con `claude` para iniciar sesión.»; sin sesión (salida contiene «login»/«/login»/«not logged in»/«Invalid API key») → «Claude Code no tiene tu sesión iniciada: abre una terminal, escribe claude y entra con tu cuenta.»; límite del plan (`usage limit`, `rate_limit`, «limit reached») → «Llegaste al límite de uso de tu plan de Claude; prueba más tarde.»; con clave de API, el error de saldo («credit balance is too low») → «La cuenta de la API de Claude no tiene saldo.» (4 idiomas cada una).
  - Main: si `!ajustes.usarClaveApi`, las herramientas crean `AgenteCodigo` y no piden clave al llavero; si `true`, el camino de hoy.

- [ ] **Step 1: Write the failing tests** (un `claude` falso: script de prueba que habla MCP por HTTP con la URL/clave del archivo `--mcp-config` usando `curl`, o un `Lanzador` falso que actúa como cliente MCP en Kotlin — preferido, sin procesos): `argumentosSeguros` (contiene `--tools ""`, `--strict-mcp-config`, `--mcp-config`, `--max-turns 40`, no contiene `--bare` ni la clave), `configEnArchivo600EnCarpeta700`, `finDevuelveElResultado`, `permisoPausaYConSiSigue`, `permisoConNoMataYTermina` (Review Focus 2), `enterSinPermisoPregunta` y `siAEnterLoPermiteDespues` (Review Focus 3), `siAPedirPermisoNoAbreEnter`, `cerrarMataYBorra` (Review Focus 4), `maxTurnsEsTope`, `claudeNoInstalado`, `sinSesion`, `limiteDelPlan`, `saldoDeLaApi`, `resumenEsAjeno` (en la herramienta), `conClaveApiUsaElCaminoDeHoy`.
- [ ] **Step 2: Run** `./gradlew --offline :pc:test --tests '*AgenteCodigo*' -q` — Expected: FAIL
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew --offline :nucleo:test :pc:test -q` — exit 0; humo `pkill Xvfb; (Xvfb :99 -screen 0 1366x768x24 &>/dev/null &); sleep 2; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q; echo $?` → `124`. Si `claude` está instalado y con sesión en el contenedor, una prueba manual corta de `AgenteCodigo` con un entorno falso de texto (anotar resultado en el informe; no es obligatoria).
- [ ] **Step 5: Commit**: `git commit -m "pc: escritorio y navegador con Claude Code y el plan Pro"`

### Task 3: Escritorio — leer la pantalla como texto (AT-SPI)

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/escritorio/Accesibilidad.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/escritorio/HerramientasLectura.kt`
- Modify: `pc/.../escritorio/EscritorioGnome.kt` (texto del sistema: «lee como texto primero»), `pc/.../Main.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/escritorio/AccesibilidadTest.kt`

**Interfaces:**
- Consumes: `HerramientaMcp`, `RespuestaMcp` (Task 1); `AgenteCodigo(extra = …)` (Task 2); regla de Enter de Task 2 (para `pulsar_elemento` no aplica; anotar).
- Produces:
  - `data class Elemento(val n: Int, val rol: String, val nombre: String, val estados: Set<String>, val nivel: Int)`
  - `interface ArbolAccesible { suspend fun leer(): List<Elemento>; suspend fun pulsar(n: Int): Boolean; suspend fun enfocar(n: Int): Boolean }` con `class ArbolAtspi(...)`: bus de accesibilidad (`org.a11y.Bus.GetAddress` en el bus de sesión), recorre `org.a11y.atspi.Accessible` (`GetChildren`, `GetRole`/`GetRoleName`, `Name`, `GetState`) desde el escritorio, aplicaciones visibles primero, ventana activa primero; guarda referencias (bus name + path) por número para la última lectura; `pulsar` usa `org.a11y.atspi.Action.DoAction(0)`; `enfocar` usa `Component.GrabFocus`. Omite elementos ocultos/no visibles (`showing`/`visible`).
  - `fun textoDeArbol(e: List<Elemento>, maxElementos: Int = 400, maxLetras: Int = 12_000): String` — una línea por elemento `"[n] rol «nombre» (estados)"` con sangría por nivel; si recorta, termina con «… (recortado: N elementos más)».
  - `fun herramientasLectura(arbol: ArbolAccesible, idioma: IdiomaActual): List<HerramientaMcp>`: `leer_pantalla`, `pulsar_elemento(n)`, `enfocar_elemento(n)`; número inexistente o de una lectura vieja → `isError` «Lee la pantalla otra vez».
  - Si el bus de accesibilidad no está disponible, `leer_pantalla` responde «No puedo leer la pantalla como texto; usa la captura.» y el agente sigue con capturas.

- [ ] **Step 1: Write the failing tests**: `textoDeArbolFormatea`, `textoDeArbolRecortaYLoDice` (Review Focus 5), herramientas con un `ArbolAccesible` falso (`leerDevuelveTexto`, `pulsarNumeroValido`, `numeroViejoEsError`, `sinBusSugiereCaptura`). El recorrido D-Bus real no se prueba en el contenedor (anotar), pero aislar el armado de la lista (dado un árbol de nodos falsos) y probarlo.
- [ ] **Step 2: Run** `./gradlew --offline :pc:test --tests '*Accesibilidad*' -q` — Expected: FAIL
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew --offline :nucleo:test :pc:test -q` — exit 0; humo → `124`.
- [ ] **Step 5: Commit**: `git commit -m "pc: el escritorio se lee como texto (accesibilidad de GNOME)"`

### Task 4: Navegador — leer la página como texto

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/navegador/LecturaPagina.kt`
- Modify: `pc/.../navegador/NavegadorPlaywright.kt`, `pc/.../navegador/AgenteNavegador.kt` (texto del sistema), `pc/.../Main.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/navegador/LecturaPaginaTest.kt`

**Interfaces:**
- Consumes: `HerramientaMcp`, `RespuestaMcp` (Task 1); `AgenteCodigo(extra = …)` (Task 2); regla de Enter (Task 2) aplica a `rellenar` si el texto tiene salto de línea.
- Produces:
  - En `NavegadorPlaywright`: `suspend fun instantanea(): String` (`page.locator("body").ariaSnapshot()` con referencias si la versión lo permite; si no, numerar con un recorrido propio), `suspend fun pulsar(ref: String): Boolean`, `suspend fun rellenar(ref: String, texto: String): Boolean`.
  - `fun herramientasPagina(nav, idioma): List<HerramientaMcp>`: `leer_pagina` (recorta a 12 000 letras y lo dice), `pulsar(ref)`, `rellenar(ref, texto)`; ref inexistente → `isError` «Lee la página otra vez».
  - Navegación sigue restringida a http/https y sin descargas (como hoy).

- [ ] **Step 1: Write the failing tests**: con Playwright real sobre una página local (`page.setContent`), si el contenedor tiene el navegador (los tests actuales de NavegadorPlaywright muestran cómo; si se saltan sin navegador, igual aquí): `leerPaginaMuestraBotonYCampo`, `pulsarPorRef`, `rellenarPorRef`, `refViejaEsError`, `recortaYLoDice`, `rellenarConSaltoDeLineaPidePermiso`.
- [ ] **Step 2: Run** `./gradlew --offline :pc:test --tests '*LecturaPagina*' -q` — Expected: FAIL
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew --offline :nucleo:test :pc:test -q` — exit 0; humo → `124`.
- [ ] **Step 5: Commit**: `git commit -m "pc: el navegador lee la página como texto"`

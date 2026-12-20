# Fénix se mejora solo — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** «Fénix, mejórate: …» → Claude Code (plan Pro, sin clave de API) programa la mejora en una copia, Fénix la prueba en una caja `bwrap` y la instala sola si es segura, con «deshaz la última mejora» como red.

**Architecture:** Paquete nuevo `com.fenixasistente.pc.mejora` en `:pc`. `Lanzador` corre procesos largos con entorno limpio, carpeta y límite de tiempo. `Caja` arma los argumentos de `bwrap`. `ReglasMejora` son funciones puras (protegidos, secretos, eventos de Claude, recuento de pruebas). `Mejorador` orquesta con git real: worktree → Claude en caja con red → comprobaciones → pruebas en caja sin red → esperar a que Fénix esté libre → merge ff → push → aviso → reinicio. `HerramientaMejora` da las órdenes en 4 idiomas. Main lo conecta y reinicia.

**Tech Stack:** Kotlin/JVM, kotlinx.coroutines, kotlinx.serialization (JSON de `stream-json`), git, bubblewrap, Claude Code CLI, JUnit 4 + `TemporaryFolder`.

**Spec:** `docs/superpowers/specs/2026-12-20-fenix-pc-automejora-design.md`

## Global Constraints

- Toda frase hablada pasa por `idioma.t(es, it, fr, en)`. Abajo va el texto en español; el implementador traduce IT/FR/EN.
- Claude Code se lanza **siempre** con entorno limpio: nunca `ANTHROPIC_API_KEY` ni `ANTHROPIC_AUTH_TOKEN`.
- Ningún archivo ni commit contiene secretos, la dirección de Juan ni su correo.
- Límite de trabajo de Claude: 30 min (`1_800_000` ms). Una sola mejora a la vez.
- Nada se instala con pruebas fallando, archivos protegidos tocados o secretos en el diff.
- Datos de la automejora en `Rutas.datos/mejoras/` (copias en `mejoras/<id>/`, `mejoras/ultima`, `mejoras/aviso.txt`).
- Ramas de las copias: `mejora/<id>`, con `id` = `yyyyMMdd-HHmmss`.
- git sin preguntas: siempre con `GIT_TERMINAL_PROMPT=0`; `git push` con límite de 60 s.

## Review Focus

1. Fénix se cierra o se cuelga a mitad de una mejora → al arrancar no deben quedar copias ni ramas `mejora/*` huérfanas (test `limpiaRestosAlArrancar`, tarea 4).
2. Claude escribe archivos pero no hace commit → cuenta como «no hizo ningún cambio»; lo no commiteado no se instala (test `sinCommitsNoInstala`, tarea 4).
3. `git push` sin red o sin credenciales → no se cuelga, la mejora queda instalada y el aviso lo dice (test `pushFallidoInstalaIgual`, tarea 4).
4. «Deshaz la última mejora» dicho dos veces → la segunda vez no toca nada (test `deshacerDosVeces`, tarea 4).
5. Juan pide una mejora mientras otra está en curso → «Ya estoy trabajando en otra mejora.», sin tocar la primera (test `unaALaVez`, tarea 4).

---

### Task 1: `Lanzador` — procesos largos con entorno limpio

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/mejora/Lanzador.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/mejora/LanzadorTest.kt`

**Interfaces:**
- Produces:

```kotlin
/** Resultado de un proceso: código de salida (124 = se pasó del límite, 127 = no existe el programa). */
data class Fin(val codigo: Int, val salida: String)

interface Lanzador {
    /**
     * Corre [args] en [dir] con SOLO las variables de [entorno] (no hereda nada). Cada línea de salida
     * (stdout y stderr juntos) va a [alLinea] según llega; [Fin.salida] guarda las últimas 200 líneas.
     * Si la corrutina se cancela o se pasa de [limiteMs], mata el proceso y sus hijos.
     */
    suspend fun correr(args: List<String>, dir: File, entorno: Map<String, String>, limiteMs: Long,
                       alLinea: (String) -> Unit = {}): Fin
}
class LanzadorReal : Lanzador
```

- [ ] **Step 1: Write the failing tests** (con `sh` real)

```kotlin
@Test fun pasaLineasYCodigo()        // ["sh","-c","echo uno; echo dos >&2; exit 3"] → alLinea recibe "uno" y "dos"; Fin.codigo == 3
@Test fun noHeredaElEntorno()        // entorno = mapOf("PATH" to System.getenv("PATH"), "A" to "1");
                                     // ["sh","-c","echo \"$A-${ANTHROPIC_API_KEY:-nada}\""] → salida contiene "1-nada"
@Test fun usaLaCarpeta()             // ["pwd"] en tmp.root → salida == tmp.root.canonicalPath
@Test fun cortaAlPasarseDelLimite()  // ["sh","-c","sleep 30"], limiteMs = 300 → codigo 124 en menos de 5 s
@Test fun cancelarMataElProceso()    // launch { correr(["sh","-c","sleep 30; touch hecho"]) }; delay(300); cancel;
                                     // tras 1 s el archivo "hecho" no existe
@Test fun programaQueNoExiste()      // ["no-existe-xyz"] → codigo 127
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*LanzadorTest' -q`
Expected: FAIL, `Unresolved reference: LanzadorReal`.

- [ ] **Step 3: Implement `LanzadorReal`** con `ProcessBuilder(args).directory(dir).redirectErrorStream(true)`, `environment().clear()` y luego `putAll(entorno)`. Lee las líneas en `Dispatchers.IO`. `withTimeoutOrNull` → 124. Al cancelar o pasarse del límite: `descendants().forEach { it.destroyForcibly() }` y luego `destroyForcibly()`. `IOException` al arrancar → `Fin(127, mensaje)`.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :pc:test --tests '*LanzadorTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/mejora/Lanzador.kt pc/src/test/kotlin/com/fenixasistente/pc/mejora/LanzadorTest.kt
git commit -m "pc: lanzador de procesos largos con entorno limpio"
```

---

### Task 2: `ReglasMejora` — protegidos, secretos, eventos de Claude y pruebas

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/mejora/ReglasMejora.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/mejora/ReglasMejoraTest.kt`

**Interfaces:**
- Produces:

```kotlin
/** El primer archivo protegido de [rutas] (relativas a la raíz del repo), o null. */
fun archivoProtegido(rutas: List<String>): String?
/** Qué parece un secreto en el diff: el archivo que lo tiene, o null. [diff] = salida de `git diff base..rama`. */
fun secretoEnDiff(rutas: List<String>, diff: String): String?
/** Entorno para Claude y las pruebas: solo HOME, PATH, LANG/LC_ALL, USER, TERM=dumb, GIT_TERMINAL_PROMPT=0. */
fun entornoLimpio(env: Map<String, String>): Map<String, String>
/** Un paso corto para el globo a partir de una línea de `--output-format stream-json`, o null. */
fun pasoLegible(lineaJson: String): String?
sealed interface ResultadoClaude {
    data class Hecho(val resumen: String) : ResultadoClaude
    data object SinSesion : ResultadoClaude
    data object SinCupo : ResultadoClaude
    data class Fallo(val detalle: String) : ResultadoClaude
}
/** Lee las líneas de `stream-json` y la salida final; [codigo] = salida del proceso. */
fun resultadoClaude(lineas: List<String>, codigo: Int): ResultadoClaude
/** (total, fallidas) sumando los XML de JUnit en `<raiz>/{nucleo,pc}/build/test-results/test/`. */
fun contarPruebas(raiz: File): Pair<Int, Int>
```

Valores fijos:
- **Protegidos** (prefijos de ruta): `pc/src/main/kotlin/com/fenixasistente/pc/mejora/`, `pc/src/test/kotlin/com/fenixasistente/pc/mejora/`, `CLAUDE.md`, `nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Herramienta.kt`, `nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Confirmacion.kt`, `nucleo/src/main/kotlin/com/fenixasistente/app/conversacion/Conversador.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/Instancia.kt`, `pc/fenix.fish`, `pc/src/main/kotlin/com/fenixasistente/pc/ajustes/AjustesPc.kt`, `gradle/`, `gradlew`, `gradlew.bat`, `gradle.properties`, y cualquier ruta que termine en `.gradle.kts`.
- **Secretos:** archivos que terminan en `.jks`, `.keystore`, `.p12`, `.env`; o líneas añadidas (`+`) del diff que casan con `sk-ant-[A-Za-z0-9_-]{10,}`, `ghp_[A-Za-z0-9]{20,}`, `github_pat_[A-Za-z0-9_]{20,}`, `-----BEGIN [A-Z ]*PRIVATE KEY-----`, `AKIA[0-9A-Z]{16}`.
- **Eventos:** `{"type":"assistant","message":{"content":[{"type":"tool_use","name":N,"input":{...}}]}}` → paso: `Edit`/`Write` → «Escribiendo <nombre de archivo>», `Read` → «Leyendo <nombre de archivo>», `Bash` con `gradlew` → «Corriendo pruebas», otros `Bash` → «Usando la terminal», `Grep`/`Glob` → «Buscando en el código». Lo demás → null. JSON roto → null.
- **Resultado:** el evento `{"type":"result",...}`: `is_error == false` → `Hecho(result.trim())` (si `result` está vacío: «Hice la mejora.»). Si el texto del resultado o la salida contiene (sin mayúsculas) `usage limit`, `limit reached` o `rate limit` → `SinCupo`. Si contiene `/login`, `not logged in`, `invalid api key` o `authentication` → `SinSesion`. Sin evento `result` → `Fallo` con la última línea.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun protegidos() {
    assertEquals("pc/fenix.fish", archivoProtegido(listOf("pc/src/main/kotlin/com/fenixasistente/pc/Main.kt", "pc/fenix.fish")))
    assertEquals("app/build.gradle.kts", archivoProtegido(listOf("app/build.gradle.kts")))
    assertNotNull(archivoProtegido(listOf("pc/src/main/kotlin/com/fenixasistente/pc/mejora/Mejorador.kt")))
    assertNull(archivoProtegido(listOf("pc/src/main/kotlin/com/fenixasistente/pc/Main.kt", "pc/LEEME.md")))
}
@Test fun secretos() {
    assertEquals("a.kt", secretoEnDiff(listOf("a.kt"), "+++ b/a.kt\n+val k = \"sk-ant-api03-abcdefghijklmnop\""))
    assertEquals("x/llave.jks", secretoEnDiff(listOf("x/llave.jks"), ""))
    assertNull(secretoEnDiff(listOf("a.kt"), "-val k = \"sk-ant-api03-abcdefghijklmnop\""))   // una línea quitada no cuenta
    assertNull(secretoEnDiff(listOf("a.kt"), "+val color = 0xFF00FF"))
}
@Test fun entornoSinClaves()   // con ANTHROPIC_API_KEY, ANTHROPIC_AUTH_TOKEN, DBUS_SESSION_BUS_ADDRESS y SSH_AUTH_SOCK en la entrada → ninguna sale; HOME y PATH sí; GIT_TERMINAL_PROMPT == "0"
@Test fun pasosLegibles()      // Edit con file_path "/x/pc/Bolita.kt" → "Escribiendo Bolita.kt"; Bash "./gradlew :pc:test" → "Corriendo pruebas"; "basura{" → null
@Test fun resultados()         // result is_error=false, result "Añadí luces." → Hecho("Añadí luces.");
                               // result is_error=true, "Claude AI usage limit reached" → SinCupo; salida "Invalid API key · Please run /login" sin result → SinSesion;
                               // nada útil → Fallo
@Test fun cuentaPruebas()      // dos XML falsos <testsuite tests="5" failures="1" errors="0"> y tests="3" failures="0" errors="1" → (8, 2)
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*ReglasMejoraTest' -q`
Expected: FAIL, `Unresolved reference`.

- [ ] **Step 3: Implement `ReglasMejora.kt`** con las firmas y valores de arriba (JSON con `Json { ignoreUnknownKeys = true }.parseToJsonElement`). Los pasos pasan por un `IdiomaActual` opcional: `pasoLegible(linea, idioma = IdiomaActual())`.

- [ ] **Step 4: Run to verify they pass** (también `SinFrasesSueltasPcTest`)

Run: `./gradlew :pc:test --tests '*ReglasMejoraTest' --tests '*SinFrasesSueltasPcTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/mejora/ReglasMejora.kt pc/src/test/kotlin/com/fenixasistente/pc/mejora/ReglasMejoraTest.kt
git commit -m "pc: reglas de la automejora (protegidos, secretos, eventos de Claude)"
```

---

### Task 3: `Caja` — argumentos de bubblewrap

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/mejora/Caja.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/mejora/CajaTest.kt`

**Interfaces:**
- Produces:

```kotlin
/**
 * Envuelve [comando] en bwrap. Ve: /usr, /etc, /opt (solo lectura), /proc, /dev, /tmp vacío, y del home
 * SOLO [escritura] (lectura y escritura) y [lectura] (solo lectura). Sin bus de D-Bus (no hay llavero).
 * [conRed] = false → --unshare-net. Siempre --unshare-pid, --die-with-parent, --clearenv y las [variables].
 */
fun enCaja(comando: List<String>, dir: File, home: File, escritura: List<File>, lectura: List<File>,
           conRed: Boolean, variables: Map<String, String>): List<String>
```

Rutas que montará la tarea 4 (no esta): para **Claude** (con red) escritura = copia, `<repo>/.git`, `~/.gradle`, `~/.claude`, `~/.claude.json`; lectura = carpeta real del programa `claude` (`realpath` de `which claude` → su carpeta), `~/Android/Sdk` si existe. Para las **pruebas** (sin red) escritura = copia, `<repo>/.git`, `~/.gradle`; lectura = `~/Android/Sdk` si existe. Lo que no exista se omite. Con red se monta también `/run/systemd/resolve` si existe (DNS).

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun argumentosBasicos()  // enCaja(["true"], …, conRed=false) contiene "--unshare-net", "--unshare-pid", "--die-with-parent",
                               // "--clearenv", ["--chdir", dir.path], y termina en "true"
@Test fun conRedNoCortaLaRed() // conRed=true → no contiene "--unshare-net"
@Test fun omiteLoQueNoExiste() // lectura = [tmp/no-existe] → no aparece en los argumentos
// Con bwrap de verdad (Assume.assumeTrue(File("/usr/bin/bwrap").canExecute())):
@Test fun noVeElHome()         // home falso con secreto.txt; copia dentro de él; enCaja(["sh","-c","cat $home/secreto.txt"]) vía LanzadorReal → código != 0
@Test fun escribeEnLaCopia()   // ["sh","-c","echo hola > x"] con dir = copia → copia/x existe
@Test fun sinRed()             // ["sh","-c","cat /sys/class/net/*/operstate 2>/dev/null; ls /sys/class/net"] sin red → solo "lo"
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*CajaTest' -q`
Expected: FAIL, `Unresolved reference: enCaja`.

- [ ] **Step 3: Implement `enCaja`**. Orden de montajes: `--ro-bind /usr /usr`, `--symlink usr/lib /lib`, `--symlink usr/lib64 /lib64`, `--symlink usr/bin /bin`, `--symlink usr/bin /sbin`, `--ro-bind /etc /etc`, `--ro-bind-try /opt /opt`, `--proc /proc`, `--dev /dev`, `--tmpfs /tmp`, `--tmpfs <home>`, luego cada lectura (`--ro-bind`) y cada escritura (`--bind`), `--setenv` por variable, `--chdir dir`.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :pc:test --tests '*CajaTest' -q`
Expected: PASS (las de bwrap real se saltan si no hay bwrap).

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/mejora/Caja.kt pc/src/test/kotlin/com/fenixasistente/pc/mejora/CajaTest.kt
git commit -m "pc: caja de bubblewrap para la automejora"
```

---

### Task 4: `Mejorador` — de la copia a la instalación

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/mejora/Mejorador.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/mejora/MejoradorTest.kt`

**Interfaces:**
- Consumes: `Lanzador`, `Fin` (T1); `archivoProtegido`, `secretoEnDiff`, `entornoLimpio`, `pasoLegible`, `resultadoClaude`, `ResultadoClaude`, `contarPruebas` (T2); `enCaja` (T3).
- Produces:

```kotlin
class Mejorador(
    private val repo: File,                  // ~/f-nix
    private val datos: File,                 // Rutas.datos
    private val alcance: CoroutineScope,
    private val lanzador: Lanzador = LanzadorReal(),
    private val idioma: IdiomaActual = IdiomaActual(),
    private val libre: () -> Boolean,        // sin conversación ni tarea en curso
    private val alPaso: (String?) -> Unit,   // paso para el globo; null = ya no hay mejora en curso
    private val anunciar: (String) -> Unit,  // aviso sin reinicio (fallos)
    private val reiniciar: () -> Unit,       // el aviso ya quedó en mejoras/aviso.txt
    private val home: File = File(System.getProperty("user.home")),
    private val comandoClaude: List<String> = listOf("claude"),
    private val probar: (copia: File) -> List<String> = { listOf("./gradlew", "--offline", "--no-daemon", "-q", ":nucleo:test", ":pc:test") },
    private val usarCaja: Boolean = true,
    private val esperaLibreMs: Long = 5_000,
) {
    val trabajando: Boolean
    /** Arranca en segundo plano y devuelve enseguida la frase a decir. */
    fun empezar(pedido: String): String
    /** Corta la mejora en curso. */
    fun parar(): String
    /** Deshace la última mejora instalada (revert + push + reinicio). Devuelve la frase si no hay reinicio. */
    suspend fun deshacer(): String?
    /** Al arrancar Fénix: borra copias y ramas mejora/* huérfanas y devuelve (y borra) el aviso pendiente. */
    suspend fun alArrancar(): String?
}
```

Flujo de `empezar` (en `alcance`, con un `Job` guardado para `parar`):
1. Ya hay una en curso → «Ya estoy trabajando en otra mejora.» (no toca nada). Si no → devuelve «Empiezo; te aviso cuando termine.».
2. `base` = `git rev-parse HEAD`, `rama` = `git rev-parse --abbrev-ref HEAD`. `git worktree add <datos>/mejoras/<id> -b mejora/<id> HEAD`; copia `local.properties` si existe.
3. Claude: `comandoClaude + ["-p", instrucciones, "--output-format", "stream-json", "--verbose", "--permission-mode", "acceptEdits", "--allowedTools", "Read,Edit,Write,Glob,Grep,Bash(./gradlew:*),Bash(git add:*),Bash(git commit:*),Bash(git status:*),Bash(git diff:*),Bash(git log:*)", "--disallowedTools", "WebFetch,WebSearch,Bash(git push:*)"]`, en caja con red (si `usarCaja`), entorno `entornoLimpio(System.getenv())`, límite 1 800 000 ms. Cada línea → `pasoLegible` → `alPaso`. Las **instrucciones**: el pedido literal, «Lee CLAUDE.md y síguelo», «Trabaja con pruebas primero», «Haz commit de todo en esta rama», «Termina con un resumen de una o dos frases en <idioma.valor> de lo que cambiaste».
4. Según el resultado (frases):
   - código 127 → «No encontré Claude Code. Instálalo y entra con tu cuenta Pro; los pasos están en el LEEME.»
   - código 124 → «La mejora tardó más de 30 minutos y la corté.»
   - `SinSesion` → «Claude Code no tiene tu sesión: abre una terminal, escribe claude y entra con tu cuenta Pro.»
   - `SinCupo` → «Se acabó el cupo de tu plan; inténtalo en unas horas.»
   - `Fallo` → «Claude no pudo hacer la mejora.»
5. Comprobaciones con `git diff --name-only base..mejora/<id>` y `git diff base..mejora/<id>`:
   - sin commits nuevos → «Claude no hizo ningún cambio.»
   - `archivoProtegido` → «La mejora tocaba <archivo>, que es parte de mi seguridad; eso se cambia en una sesión normal con Claude.»
   - `secretoEnDiff` → «La mejora tenía algo que parece un secreto en <archivo>; no la instalé.»
6. Pruebas: `probar(copia)` en caja sin red. Luego `contarPruebas(copia)`: código ≠ 0 o fallidas > 0 → «Las pruebas fallaron: F de N; no instalé la mejora.» (con N = 0: «Las pruebas no llegaron a correr; no instalé la mejora.»).
7. Espera a que `libre()` sea true (cada `esperaLibreMs`).
8. En `repo`: `git status --porcelain` no vacío → «Tienes cambios sin guardar en la carpeta de Fénix; no instalé la mejora.»; rama distinta → «La carpeta de Fénix cambió de rama; no instalé la mejora.»; `git merge --ff-only mejora/<id>` falla → «La carpeta de Fénix cambió mientras trabajaba; no instalé la mejora.»
9. Escribe `mejoras/ultima` (línea 1: `base`, línea 2: nuevo `HEAD`). `git push origin <rama>` (límite 60 s); si falla, se añade al aviso « No pude subirla a GitHub.»
10. Aviso en `mejoras/aviso.txt`: «Instalé la mejora: <resumen> Pasaron N pruebas. Si no te gusta, di «deshaz la última mejora».». Luego `reiniciar()`.
11. Siempre al final (éxito, fallo o `parar`): `git worktree remove --force <copia>`, `git branch -D mejora/<id>`, `alPaso(null)`. Los fallos de los pasos 4–8 se dicen con `anunciar`.

`parar`: sin mejora → «No estoy trabajando en ninguna mejora.»; con mejora → cancela el `Job` (el Lanzador mata Claude), limpia y devuelve «Paré la mejora.».

`deshacer`: sin `mejoras/ultima` → «No hay ninguna mejora que deshacer.»; si `HEAD` ≠ línea 2 o hay cambios sin guardar → «La carpeta de Fénix cambió desde la última mejora; no deshice nada.»; si no: `git revert --no-edit <base>..<nuevo>`, push (igual que arriba), borra `ultima`, escribe el aviso «Deshice la última mejora.» y `reiniciar()`; devuelve null.

- [ ] **Step 1: Write the failing tests** (repo git real en `TemporaryFolder` con un commit inicial y un remoto `--bare` como `origin`; `usarCaja = false`; `comandoClaude = listOf("sh", "-c", <guion>, "claude")`, donde el guion falso escribe un archivo, hace commit e imprime un evento `result`; `probar = { listOf("sh", "-c", <guion que escribe un XML de JUnit en nucleo/build/test-results/test/>) }`; `esperaLibreMs = 10`)

```kotlin
@Test fun instalaSiTodoVaBien()        // tras empezar("pon luces") y esperar: HEAD del repo = commit del guion; aviso.txt empieza
                                       // "Instalé la mejora: Añadí luces." y contiene "Pasaron 5 pruebas."; reiniciar llamado 1 vez;
                                       // el remoto tiene el commit; no quedan carpetas en mejoras/ ni ramas mejora/*
@Test fun unaALaVez()                  // guion lento (sleep 2); segundo empezar → "Ya estoy trabajando en otra mejora."
@Test fun sinCommitsNoInstala()        // guion que escribe un archivo SIN commit → anunciar("Claude no hizo ningún cambio."); HEAD igual
@Test fun protegidoNoSeInstala()       // guion que cambia pc/fenix.fish → anuncio empieza "La mejora tocaba pc/fenix.fish"
@Test fun secretoNoSeInstala()         // guion que añade "sk-ant-api03-abcdefghijklmnop" → anuncio con "parece un secreto"
@Test fun pruebasFallidasNoSeInstala() // XML con failures="2" tests="5" → "Las pruebas fallaron: 2 de 5; no instalé la mejora."
@Test fun cambiosSinGuardarNoSeInstala() // archivo sucio en repo antes de terminar → "Tienes cambios sin guardar…"
@Test fun esperaAQueEsteLibre()        // libre = false hasta que un flag cambia → no hay merge antes; después sí
@Test fun pushFallidoInstalaIgual()    // origin apunta a una ruta que no existe → HEAD cambia y aviso contiene "No pude subirla a GitHub."
@Test fun sinClaude()                  // comandoClaude = ["no-existe-xyz"] → "No encontré Claude Code…"
@Test fun sinCupo()                    // guion imprime result con is_error true y "usage limit reached" → "Se acabó el cupo de tu plan…"
@Test fun pararCortaYLimpia()          // guion con sleep 30; parar() → "Paré la mejora."; sin carpetas ni ramas; reiniciar nunca
@Test fun deshacerVuelveAtras()        // tras instalar: deshacer() → contenido igual a la base, aviso "Deshice la última mejora.", reiniciar 2 veces en total
@Test fun deshacerDosVeces()           // segunda vez → "No hay ninguna mejora que deshacer."
@Test fun limpiaRestosAlArrancar()     // carpeta mejoras/20261220-120000 y rama mejora/20261220-120000 creadas a mano → alArrancar() las borra;
                                       // y devuelve el texto de aviso.txt y lo borra
@Test fun claudeSinClaveDeApi()        // el guion imprime ${ANTHROPIC_API_KEY:-limpio} en el resumen → el aviso contiene "limpio"
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*MejoradorTest' -q`
Expected: FAIL, `Unresolved reference: Mejorador`.

- [ ] **Step 3: Implement `Mejorador`** con la firma y el flujo de arriba. Los comandos git van por el mismo `lanzador` con `entornoLimpio(System.getenv())` y límite 60 s; la estampa del `id` sale de `LocalDateTime.now()`.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :pc:test --tests '*MejoradorTest' --tests '*SinFrasesSueltasPcTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/mejora/Mejorador.kt pc/src/test/kotlin/com/fenixasistente/pc/mejora/MejoradorTest.kt
git commit -m "pc: el mejorador — copia, Claude, pruebas en caja, instalar y deshacer"
```

---

### Task 5: `HerramientaMejora` — órdenes en 4 idiomas

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/mejora/HerramientaMejora.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/mejora/HerramientaMejoraTest.kt`

**Interfaces:**
- Consumes: `Mejorador.empezar/parar/deshacer` (T4); `normalizarOrden` de `herramientas/Llegada.kt` (pasar a `internal` público del módulo si hace falta; ya es `internal`).
- Produces: `fun atajoMejora(t: String, idioma: Idioma = Idioma.ES): JsonObject?` → `{"accion":"mejorar","pedido":<frase original sin «Fénix,» delante>}`, `{"accion":"deshacer"}` o `{"accion":"parar"}`; y `class HerramientaMejora(mejorador: Mejorador, idioma: IdiomaActual) : Herramienta` con `nombre = "mejorarse"`, `parametros = mapOf("accion" to "mejorar, deshacer o parar", "pedido" to "qué mejora hacer")`, `opcionales = setOf("pedido")`.

Patrones (sobre `normalizarOrden(t)`, coincidencia completa; sin `?`):
- mejorar ES `(?:mejorate|actualizate|agregate|anadete|(?:anade|agrega|pon) (?:a|en) tu interfaz)(?: para| con)? .+`; IT `(?:migliorati|aggiungi alla tua interfaccia) .+`; FR `(?:ameliore toi|ajoute a ton interface) .+`; EN `(?:upgrade yourself|improve yourself|add to your interface) .+`
- deshacer ES `(?:deshaz|deshacer|quita) la ultima mejora`; IT `annulla l ultimo miglioramento`; FR `annule la derniere amelioration`; EN `undo (?:the )?last upgrade`
- parar ES `(?:para|deten|cancela) la mejora`; IT `(?:ferma|annulla) il miglioramento`; FR `(?:arrete|annule) l amelioration`; EN `(?:stop|cancel) the upgrade`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun ordenes() {
    assertEquals("mejórate: pon luces de Navidad en la bolita", atajoMejora("Fénix, mejórate: pon luces de Navidad en la bolita")?.texto("pedido"))
    assertEquals("mejorar", atajoMejora("Añade a tu interfaz un reloj")?.texto("accion"))
    assertEquals("mejorar", atajoMejora("upgrade yourself: add a clock", Idioma.EN)?.texto("accion"))
    assertEquals("deshacer", atajoMejora("Fénix, deshaz la última mejora")?.texto("accion"))
    assertEquals("parar", atajoMejora("para la mejora")?.texto("accion"))
    assertEquals("parar", atajoMejora("stop the upgrade", Idioma.EN)?.texto("accion"))
}
@Test fun noSaltaConOtrasFrases() {
    assertNull(atajoMejora("¿te puedes mejorar?"))
    assertNull(atajoMejora("mejora la foto"))
    assertNull(atajoMejora("para"))
    assertNull(atajoMejora("abre la calculadora"))
}
@Test fun ejecutarLlamaAlMejorador()  // con un Mejorador sobre repo temporal y guion falso: ejecutar({"accion":"mejorar","pedido":"x"})
                                      // → Ok("Empiezo; te aviso cuando termine."); {"accion":"parar"} → Ok("Paré la mejora.")
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :pc:test --tests '*HerramientaMejoraTest' -q`
Expected: FAIL, `Unresolved reference: atajoMejora`.

- [ ] **Step 3: Implement** `atajoMejora` (con `porIdioma`/`coincidir` como `Llegada.kt`) y `HerramientaMejora`. El `pedido` es el texto original sin el «Fénix,» del principio (`Regex("^\\s*f[eé]nix[,:]?\\s*", IGNORE_CASE)`). `deshacer` que devuelve null → `Ok(idioma.t("Deshaciendo la última mejora.", …))`.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :pc:test --tests '*HerramientaMejoraTest' --tests '*SinFrasesSueltasPcTest' -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/mejora/HerramientaMejora.kt pc/src/test/kotlin/com/fenixasistente/pc/mejora/HerramientaMejoraTest.kt
git commit -m "pc: órdenes de la automejora en cuatro idiomas"
```

---

### Task 6: Conectar en Main, reinicio, `CLAUDE.md`, LEEME y suite

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`
- Create: `CLAUDE.md`
- Modify: `pc/LEEME.md`

**Interfaces:**
- Consumes: `Mejorador`, `HerramientaMejora` (T4, T5).

- [ ] **Step 1: Main.** Crear el `Mejorador(repo, Rutas.datos, alcance, idioma = idioma, libre = { !conversador.ocupado.value && !controlEscritorio.abierto }, alPaso = { pasoMejora.value = it }, anunciar = conversador::anunciar, reiniciar = { pedirReinicio.value = true })`, con `pasoMejora = MutableStateFlow<String?>(null)` y `pedirReinicio = MutableStateFlow(false)`. Añadir `HerramientaMejora(mejorador, idioma)` en la lista **justo después** de `HerramientaLlegada`. Al arrancar (cuando el conversador ya existe): `alcance.launch { mejorador.alArrancar()?.let(conversador::anunciar) }`. En la composición: un `LaunchedEffect(pedirReinicio)` que, al ponerse en true, lanza `setsid -f sh -c 'sleep 3; exec fish "$0"/pc/fenix.fish' <repo.path>` (con `ProcessBuilder`, sin esperar) y llama a `salir()`. El paso (`pasoMejora`) se muestra en el globo en la misma línea de estado que «escuchando…», con el prefijo «Mejora:», mientras no sea null.

- [ ] **Step 2: `CLAUDE.md`** en la raíz: reglas para Claude Code en este repo, en español:
  - Código, nombres y textos en español; toda frase que se dice o se muestra pasa por `idioma.t(es, it, fr, en)`.
  - Pruebas primero (JUnit 4), y la suite `./gradlew --offline :nucleo:test :pc:test` tiene que quedar verde.
  - No tocar: `pc/…/mejora/`, `CLAUDE.md`, `Herramienta.kt`, `Confirmacion.kt`, `Conversador.kt`, `Instancia.kt`, `pc/fenix.fish`, `AjustesPc.kt`, archivos de Gradle (si tocas alguno, la mejora no se instalará).
  - Nada de secretos, claves, direcciones ni correos en el código; no leer fuera de la carpeta del proyecto.
  - No subir nada (`git push`), no `sudo`, no instalar paquetes, no añadir dependencias nuevas (no hay red para descargarlas).
  - Commits pequeños con mensaje en español; al terminar, un resumen de una o dos frases de lo que cambiaste.

- [ ] **Step 3: LEEME** — sección «Que Fénix se mejore solo» con la instalación única y la prueba:

```fish
sudo pacman -S --needed bubblewrap
curl -fsSL https://claude.ai/install.sh | bash   # instalador oficial de Claude Code
claude                                           # entra con tu cuenta Pro (no con clave de API) y sal con /exit
```

…y las órdenes: «Fénix, mejórate: …», «para la mejora», «deshaz la última mejora»; qué no se instala nunca (pruebas fallando, partes protegidas, secretos) y que usa el cupo del Pro.

- [ ] **Step 4: Suite completa**

Run: `./gradlew :nucleo:test :pc:test -q`
Expected: BUILD SUCCESSFUL, 0 fallos.

- [ ] **Step 5: Arranque de humo**

Run: `pkill Xvfb; (Xvfb :99 -screen 0 1366x768x24 &>/dev/null &); sleep 2; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q; echo $?`
Expected: `124`.

- [ ] **Step 6: Commit**

```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/Main.kt CLAUDE.md pc/LEEME.md
git commit -m "pc: conectar la automejora (órdenes, reinicio, CLAUDE.md y LEEME)"
```

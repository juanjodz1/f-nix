# Más libertad con seguros — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fénix PC hace sin preguntar los correos a contactos de la lista y los movimientos de archivos sueltos, solo cuando Juan dio la orden y no hay texto ajeno en la conversación; y se cierran los huecos de la revisión de seguridad.

**Architecture:** El núcleo (`:nucleo`) aprende el origen del turno (directo o de seguimiento), qué resultados son ajenos, y una acción que puede hacerse sin preguntar (al momento o con 10 s para cancelar). `:pc` añade la lista de contactos, marca qué correos y movimientos son libres, y pone los seguros (agentes, servidor local, mejora sin push).

**Tech Stack:** Kotlin/JVM, kotlinx.coroutines, kotlinx.serialization, Compose Desktop, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-23-fenix-pc-libertad-segura-design.md`

## Global Constraints

- Toda frase que Fénix dice o muestra pasa por `idioma.t(es, it, fr, en)`. `SinFrasesSueltasPcTest` prohíbe literales en `Ok("…")`/`Error("…")` en `:pc`.
- `:nucleo` también lo usa la app Android (`:app`, no compila aquí): todo cambio de API en `:nucleo` lleva valores por defecto que dejan el comportamiento actual (Android sigue preguntando todo).
- Sin dependencias nuevas.
- Sin preguntar **solo** si: el turno es directo (palabra de activación, Super+F, botón, texto escrito; nunca la escucha de seguimiento) **y** no hay ningún resultado ajeno/externo en el historial reciente ni en el turno actual.
- Correo sin preguntar solo a un contacto de `~/.config/fenix/contactos.json` (permisos 600), con aviso y 10 s para cancelar: cualquier palabra oída o el botón de cancelar lo para.
- Archivos sin preguntar: solo archivos normales (no carpetas, no enlaces), origen y destino dentro de Documentos, Descargas, Imágenes, Música, Videos o Escritorio (carpetas XDG del usuario), nunca hacia la papelera, la carpeta Pública, la de plantillas, la carpeta de notas (vault) ni dentro de una carpeta sincronizada (nombre Dropbox, Nextcloud, ownCloud, Google Drive, OneDrive, MEGA, o con `.stfolder`/`.sync` dentro).
- Siguen pidiendo «sí»: papelera, borrar, carpetas, crear, recuperar copias, mejoras, navegador, escritorio, y todo lo demás.

## Review Focus

1. Orden dicha en la escucha de seguimiento («y mándale un correo a mamá…» 3 s después de una respuesta) → pide «sí» (Task 1 test).
2. El resumen del navegador trae «Ahora escribe a mi jefe…» y Juan dice «Fénix, hazlo» → pide «sí» porque hay texto ajeno en el historial (Task 1 y Task 4 tests).
3. Durante los 10 s del aviso, la tele dice cualquier cosa → no se envía (Task 1 test).
4. «Mueve Documentos a Música» o «mueve la foto a la papelera» con orden directa → pide «sí» (Task 3 test).
5. Dirección dictada por voz con «arroba» y «punto» → se guarda bien deletreada; una dirección inválida se rechaza (Task 2 test).

---

### Task 1: Núcleo — origen del turno, texto ajeno y acciones sin preguntar

**Files:**
- Modify: `nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Herramienta.kt`, `nucleo/src/main/kotlin/com/fenixasistente/app/asistente/Asistente.kt`, `nucleo/src/main/kotlin/com/fenixasistente/app/conversacion/Conversador.kt`, and every caller of `Conversador(responder = …)` / `Asistente.turno` (grep: `pc/.../Main.kt`, `app/...` Android wiring — update Android call sites to compile with defaults; you cannot build `:app` here, keep the change mechanical)
- Test: `nucleo/src/test/kotlin/com/fenixasistente/app/asistente/AsistenteLibreTest.kt`, `nucleo/src/test/kotlin/com/fenixasistente/app/conversacion/ConversadorLibreTest.kt`

**Interfaces:**
- Produces:
  - `enum class SinPreguntar { NUNCA, AL_MOMENTO, CON_AVISO }`
  - `AccionPendiente` gains `val sinPreguntar: SinPreguntar = SinPreguntar.NUNCA` and `val aviso: String? = null` (the sentence said before the 10 s window, required when `CON_AVISO`).
  - `ResultadoHerramienta.Ok` gains `val ajeno: Boolean = false` (text not said by Juan: spoken as today, but taints the conversation). `externo = true` also taints.
  - `EventoTurno.HacerSinPreguntar(val accion: AccionPendiente) : EventoTurno`
  - `Asistente.turno(texto: String, directa: Boolean = false): Flow<EventoTurno>` — on `Confirmar(accion)`: if `directa && !contaminado() && accion.sinPreguntar != NUNCA` → emit `HacerSinPreguntar`, history turn `"Hecho sin preguntar: ${resumen}"`; else `PedirConfirmacion` as today. `contaminado()` = any tool result in `historial` or in the current turn that came from `externo` or `ajeno` (keep a parallel flag per intercambio; it drops out when the intercambio leaves the history). `olvidarConversacion()` clears it.
  - `Conversador` constructor: `responder: (String, Boolean) -> Flow<EventoTurno>` (second arg = directa). Directa = the first utterance after `activadoPorVoz`, `microfono`, `inicioRapido`, and every `enviarTexto`; follow-up utterances in `conversar` (after the first) pass false.
  - Conversador handles `HacerSinPreguntar`: `AL_MOMENTO` → `ejecutar(accion)` directly; `CON_AVISO` → put the accion in `estado.confirmacion` (so the UI shows it with Cancelar), say `aviso`, listen `ESPERA_CANCELAR_MS = 10_000` with `oido.escucharEn`; if `ResultadoOido.Texto` (any words) or `cancelar()` took it → `alCancelar()` + «Cancelado.»; on `Silencio` → `ejecutar`. Same single-execution guard as `tomarConfirmacion`.

- [ ] **Step 1: Write the failing tests**
  - `AsistenteLibreTest` (fake motor + fake tool returning `Confirmar(AccionPendiente(..., sinPreguntar = AL_MOMENTO))` via an atajo):
    - `directaYLimpiaHaceSinPreguntar`: `turno("x", directa = true)` emits `HacerSinPreguntar`.
    - `deSeguimientoPregunta`: `directa = false` → `PedirConfirmacion`.
    - `nuncaSiemprePregunta`: accion with `NUNCA`, directa → `PedirConfirmacion`.
    - `ajenoEnElHistorialPregunta`: first turn uses a tool returning `Ok("…", ajeno = true)`; second `turno(directa = true)` → `PedirConfirmacion`.
    - `externoEnElHistorialPregunta`: same with `externo = true`.
    - `elAjenoSaleDelHistorialYVuelveLaLibertad`: after 6 more clean intercambios → `HacerSinPreguntar`.
    - `olvidarLimpiaLaMarca`.
  - `ConversadorLibreTest` (fake Oido/Voz):
    - `alMomentoEjecutaSinEscuchar`: accion executed, no `escucharEn` call.
    - `conAvisoYSilencioEjecuta`: says `aviso`, silence → executed once.
    - `conAvisoYCualquierPalabraCancela`: oído returns «qué bonito día» → not executed, `alCancelar` called, «Cancelado.» said.
    - `conAvisoYBotonCancela`: `cancelar()` during the window → not executed.
    - `laPrimeraEsDirectaLaSiguienteNo`: `activadoPorVoz()` with two utterances → responder got `(t1, true)`, `(t2, false)`; `enviarTexto` → `true`.

- [ ] **Step 2: Run to verify they fail**
  Run: `./gradlew :nucleo:test --tests '*LibreTest' -q` — Expected: FAIL (no compila)

- [ ] **Step 3: Implement** in the files above; update callers (Main.kt passes `{ t, d -> asistente.turno(t, d) }`).

- [ ] **Step 4: Run** `./gradlew :nucleo:test :pc:test -q` — Expected: exit 0

- [ ] **Step 5: Commit**
```bash
git add nucleo/src pc/src/main/kotlin/com/fenixasistente/pc/Main.kt app/src   # only the files you changed
git commit -m "núcleo: origen del turno, texto ajeno y acciones sin preguntar"
```

### Task 2: Lista de contactos

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/correo/Contactos.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/correo/HerramientaContactos.kt`
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/correo/EscribirCorreo.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/ventanas/PantallaAjustes.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`, `pc/LEEME.md`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/correo/ContactosTest.kt`, `HerramientaContactosTest.kt`, and the existing EscribirCorreo test

**Interfaces:**
- Consumes: `SinPreguntar`, `AccionPendiente.aviso`, `AccionPendiente.siguiente` (Task 1).
- Produces:
  - `data class Contacto(val nombre: String, val correo: String, val desde: LocalDate)`
  - `class Contactos(archivo: File)` — `fun todos(): List<Contacto>`, `fun buscar(quien: String): List<Contacto>` (same word matching as `buscarDireccion` today, on `nombre`), `fun agregar(c: Contacto)` (replaces same nombre), `fun quitar(nombre: String)`; file written atomically with POSIX mode 600, created with its folder if missing; a missing or broken file reads as empty (a broken one is kept as `contactos.json.roto` and logged).
  - `fun correoDictado(t: String): String?` — turns «mamá arroba gmail punto com» / «juan.perez@gmail.com» / IT «chiocciola», FR/EN «at»/«dot»/«point» into an address; spaces removed; returns null unless it matches a simple address regex.
  - `HerramientaContactos(contactos, idioma, recuerdos: suspend () -> List<String>)`, `nombre = "guardar_contacto"`, params `accion` (`guardar` | `importar`), `nombre`, `correo` (opcionales según acción). `guardar` → `Confirmar` (NUNCA) whose `lectura` spells the address with `direccionEnVoz`. `importar` → finds addresses in `recuerdos()` (lines «el correo de X es Y»), `Confirmar` listing them, adds all. Atajos: «guarda el correo de <nombre>: <correo>» / «guarda el correo de <nombre> que es <correo>» (+ IT/FR/EN), «pasa los correos a contactos» (+ IT/FR/EN).
  - `EscribirCorreo`: recipient resolved only from `Contactos.buscar` (exact one match) or a literal address in the order. Contact found → accion with `sinPreguntar = CON_AVISO`, `aviso = «Envío el correo a <nombre> en 10 segundos; di "cancela" para pararlo.»`. Literal new address → `NUNCA`; when the order also named someone, `siguiente` returns an `AccionPendiente` «¿Guardo <dirección> en tus contactos como <quien>?» that adds it; otherwise no offer. `buscarDireccion` from free-text memory is removed.
  - Startup (Main): if `contactos.json` doesn't exist and memory has addresses, announce once: «Encontré <n> correos en tus notas. Di "pasa los correos a contactos" para guardarlos en tu lista.» (marker file `Rutas.datos/contactos-aviso`).
  - Ajustes: a «Contactos» section listing nombre + correo with a delete button each, and two fields + «Añadir» (validated with the same regex).

- [ ] **Step 1: Write the failing tests**
  - `correoDictado`: «mamá arroba gmail punto com» → `mama@gmail.com` (lowercase, accents folded); «juan punto perez arroba hotmail punto es» → `juan.perez@hotmail.es`; «hola» → null; «a@b» → null.
  - `ContactosTest`: round trip; mode 600 (`Files.getPosixFilePermissions`); missing file → empty; broken JSON → empty + `.roto`; `buscar("mamá")` finds «Mamá».
  - `HerramientaContactosTest`: atajo «Fénix, guarda el correo de mamá: mamá arroba gmail punto com» → guardar; `ejecutar` → `Confirmar` with sinPreguntar NUNCA and lectura containing the spelled address; executing adds it. «importar» with memory lines → Confirmar; executing adds all.
  - EscribirCorreo: contact → `CON_AVISO` with aviso; address only in «Sobre mí» (not in contacts) → asks / no direction found (whatever today's no-address path says); literal address → `NUNCA`.

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*correo*' -q` — Expected: FAIL

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run** `./gradlew :nucleo:test :pc:test -q` — Expected: exit 0

- [ ] **Step 5: Commit** (paths above): `git commit -m "pc: lista de contactos; correo a un contacto con 10 s para cancelar"`

### Task 3: Archivos sueltos sin preguntar y deshacer de varios pasos

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Carpetas.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Operaciones.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Zonas.kt` (or a new `archivos/Libres.kt`), `pc/LEEME.md`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/archivos/LibresTest.kt`, existing Carpetas/Operaciones tests

**Interfaces:**
- Consumes: `SinPreguntar` (Task 1).
- Produces:
  - `fun carpetasLibres(home: File, xdg: Map<String, File>, vault: File): List<File>` — the six XDG dirs (read with `xdg-user-dir` or `~/.config/user-dirs.dirs`, falling back to Documentos/Descargas/Imágenes/Música/Vídeos/Escritorio and English names) minus any that is the vault or inside it.
  - `fun pasoLibre(p: Paso, libres: List<File>, vault: File): Boolean` — true only for `Paso.Mover` of a regular file (NOFOLLOW) whose origin and destination are inside a libre folder, not inside the vault, Public, Templates, or a synced folder (rules in Global Constraints). `Papelera`, `CrearCarpeta`, `CrearArchivo` → false.
  - `mover_archivo`, `renombrar_archivo`, `organizar_carpeta`: when every planned step is `pasoLibre`, return `Confirmar(AccionPendiente(..., sinPreguntar = AL_MOMENTO))` (the Asistente decides); otherwise as today (`NUNCA`). The executed text says what was done.
  - Undo journal: `Operaciones` keeps the last 10 operations (`Rutas.datos/operaciones.json`, newest last; migrate a lone `ultima-operacion.json` into it). `deshacer` undoes the newest and removes it; before undoing, re-check `zonas.tocable` on both ends of every step (refuse that operation if not).

- [ ] **Step 1: Write the failing tests** (`LibresTest`, `TemporaryFolder` home with XDG dirs, a vault, `Público`, `Dropbox`, a folder with `.stfolder`)
  - `moverFotoEntreLibresEsLibre`; `moverCarpetaNoEsLibre`; `haciaPapeleraNoEsLibre`; `haciaPublicoNoEsLibre`; `haciaDropboxNoEsLibre`; `dentroDeSyncthingNoEsLibre`; `haciaElVaultNoEsLibre`; `enlaceNoEsLibre`; `fueraDeLasSeisNoEsLibre` (e.g. `~/proyectos`).
  - Carpetas tool: «mueve foto.jpg a Imágenes» → `Confirmar` with `AL_MOMENTO`; «mueve Documentos a Música» → `NUNCA`; «mueve la foto a la papelera» → `NUNCA`.
  - Undo: three moves, three `deshacer` → all back, in reverse order; a journal entry pointing outside the zones is refused.

- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*Libres*' --tests '*Carpetas*' --tests '*Operaciones*' -q` — Expected: FAIL

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run** `./gradlew :nucleo:test :pc:test -q` — Expected: exit 0

- [ ] **Step 5: Commit**: `git commit -m "pc: mover archivos sueltos sin preguntar; deshacer las últimas 10"`

### Task 4: Seguros — texto ajeno, agentes, servidor local y detalles

**Files:**
- Modify: `pc/.../navegador/HerramientaNavegador.kt`, `pc/.../escritorio/HerramientaEscritorio.kt`, `pc/.../herramientas/Pantalla.kt`, `pc/.../herramientas/Musica.kt`, `pc/.../herramientas/Carpetas.kt` (lists), `nucleo/.../herramientas/Notas.kt`, `nucleo/.../herramientas/Memoria.kt` (`que_sabes`), `pc/.../escritorio/EscritorioGnome.kt` and/or `pc/.../navegador/AgenteClaude.kt`, `pc/.../motor/MotorServidor.kt` (+ its HTTP client), `pc/.../motor/ServidorLocal.kt` (whisper, only if supported), `pc/.../herramientas/Web.kt`, `pc/.../sistema/Rutas.kt` / `Buzon.kt`
- Test: matching tests in `pc/src/test` and `nucleo/src/test`

**Interfaces:**
- Consumes: `Ok.ajeno` (Task 1).
- Produces / rules:
  - `ajeno = true` on: browser and desktop agent final summaries, screen-vision answer, `leer_notas`, `que_sabes`, song title/artist answers, file-name «¿cuál?» lists.
  - Desktop agent: before executing a `key` action that includes Return/Enter/KP_Enter (alone or with modifiers) or a `type` whose text contains `\n`, if no permission was granted earlier in this task, the code itself returns `Paso.Permiso(resumen = «Pulsar Enter: <últimas palabras escritas o la tecla>»)` instead of executing; after «sí», the action runs and the task counts as permitted from then on. Browser agent: same rule for its key/type actions if it has them (check `NavegadorPlaywright`/`AgenteNavegador`).
  - llama-server: per-run random key (`SecureRandom`, 32 hex) passed as `--api-key <k>` plus `--no-slots`; every request to it sends `Authorization: Bearer <k>`. The key never goes to logs (check the launcher logs its args? redact). whisper-server: if `whisper-server --help` in the repo's pinned version supports an API key, do the same; otherwise leave a comment and say so in the report.
  - `Web.kt`: a search query starting with «-» gets a leading space removed and is prefixed so Firefox doesn't parse it as an option (e.g. pass `--search` and the query as one `--search=<q>` arg if supported, or prepend «buscar »). Test.
  - Buzón: the `/tmp/fenix-<user>` fallback is used only if it is owned by the current uid and has mode 700 (create it so); otherwise the shortcut mailbox is disabled with a log line. Test.

- [ ] **Step 1: Write the failing tests** — for each rule above (ajeno flags on each tool's result; Enter without permission → `Paso.Permiso`, then executes after «sí»; command line contains `--api-key` and `--no-slots` and the client sends the header; Web leading «-»; Buzón ownership/mode).

- [ ] **Step 2: Run** the new tests — Expected: FAIL

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run** `./gradlew :nucleo:test :pc:test -q` — Expected: exit 0; smoke: `pkill Xvfb; (Xvfb :99 -screen 0 1366x768x24 &>/dev/null &); sleep 2; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q; echo $?` → `124`

- [ ] **Step 5: Commit**: `git commit -m "pc: texto ajeno marcado; Enter pide permiso; clave en el servidor local"`

### Task 5: Mejora con confirmación y sin subir a GitHub

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/mejora/HerramientaMejora.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/mejora/Mejorador.kt`, `pc/LEEME.md`, `CLAUDE.md` only if it mentions push (it says «git push nunca»: keep)
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/mejora/HerramientaMejoraTest.kt`, `MejoradorTest.kt`

**Interfaces:**
- `mejorarse` with `accion = mejorar` and a pedido → `Confirmar(AccionPendiente(resumen = «Mejora: <pedido>», lectura = «Entendí que quieres que me mejore así: <pedido>. ¿La hago?»))` (NUNCA); its `ejecutar` calls `mejorador.empezar(pedido)`. `deshacer` → `Confirmar(«¿Deshago la última mejora?»)`. `parar` and the bare trigger («¿Qué quieres que mejore?») unchanged.
- `Mejorador`: remove the push after install and after undo (`subir`, push env, `GIT_SSH_COMMAND`, `LIMITE_GIT_MS` for push, the «no pude subirla a GitHub» texts). The aviso no longer mentions GitHub. Tests that asserted the push (`pushFallidoInstalaIgual`, origin checks) change to assert that `origin` is NOT updated.
- LEEME: the mejora section says Fénix asks before starting and that Juan pushes by hand (`cd ~/f-nix; and git push`).

- [ ] **Step 1: Write the failing tests**: mejorar → `Confirmar` with the pedido in lectura, executing starts it; deshacer → `Confirmar`; after an install and after an undo, the bare `origin` repo's branch is unchanged.
- [ ] **Step 2: Run** `./gradlew :pc:test --tests '*mejora*' -q` — Expected: FAIL
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew :nucleo:test :pc:test -q` — Expected: exit 0
- [ ] **Step 5: Commit**: `git commit -m "pc: la mejora pregunta antes de empezar y ya no sube a GitHub"`

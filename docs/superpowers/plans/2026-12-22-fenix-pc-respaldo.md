# Respaldo de los recuerdos en una USB — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fénix PC hace cada día una copia zip de sus recuerdos en la USB que elige Juan (con la PC como plan B) y puede restaurarla por voz.

**Architecture:** Un núcleo sin estado (`Respaldo.kt`: hacer zip, listar, podar, sincronizar, restaurar) en el paquete nuevo `com.fenixasistente.pc.respaldo`; un `Respaldador` que decide cuándo copiar, a dónde, y qué decir; una herramienta `respaldo` para la voz; Main lo arranca cada hora y reinicia Fénix tras restaurar.

**Tech Stack:** Kotlin/JVM, `java.util.zip`, `java.nio.file`, kotlinx.coroutines, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-22-fenix-pc-respaldo-design.md`

## Global Constraints

- Toda frase que Fénix dice o devuelve pasa por `idioma.t(es, it, fr, en)` (las cuatro versiones). `SinFrasesSueltasPcTest` prohíbe literales en `Ok("…")`/`Error("…")`.
- Sin dependencias nuevas.
- Se copia: la carpeta del vault entera, `datos.json` (`Rutas.datos`), `ajustes.json` (`Rutas.ajustes`). Nunca `escritorio-permiso`, modelos, registros ni nada del llavero.
- Nombre de copia: `Fénix-AAAA-MM-DD.zip`. Temporal: el mismo nombre + `.tmp`.
- La carpeta de la USB **nunca se crea** (ni `mkdirs` en ella ni en sus padres). Usable = existe, es carpeta y se puede escribir.
- Plan B: `Rutas.datos/respaldos` (este sí se crea).
- Retención: últimas 7 diarias + 4 semanales, por carpeta.
- Restaurar: pide confirmación; antes guarda una copia del estado actual; lo que sobra va a la papelera (`PapeleraSistema`), nunca se borra.
- Los enlaces simbólicos nunca se siguen al copiar ni al restaurar.

## Review Focus

1. USB que se desconecta o se llena a mitad de copia → queda `.tmp`, ninguna copia buena se pierde, el `.tmp` se borra la próxima vez, y la copia va al plan B (test en Task 1 y Task 3).
2. Ruta de USB no montada (`/run/media/juan/USB/Fénix` inexistente) → no se crea nada en esa ruta; copia al plan B (Task 3).
3. Zip con entradas `../x`, `/etc/x` o `vault/../../x` → la restauración se niega sin tocar nada (Task 2).
4. Vault con un enlace simbólico a una carpeta de fuera (p. ej. `~/.ssh`) → no entra en el zip (Task 1).
5. Fénix abierto varias veces el mismo día, o cerrado varios días → una sola copia por día; al volver, una copia, no una por día perdido (Task 3).

---

### Task 1: Núcleo — hacer, listar, podar y sincronizar copias

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/respaldo/Respaldo.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/respaldo/RespaldoTest.kt`

**Interfaces:**
- Produces:
  - `data class Fuentes(val vault: File, val datos: File, val ajustes: File)`
  - `data class Copia(val fecha: LocalDate, val archivo: File)`
  - `fun nombreCopia(fecha: LocalDate): String` → `"Fénix-2026-12-22.zip"`
  - `fun hacerCopia(fuentes: Fuentes, carpeta: File, fecha: LocalDate): File` — escribe `<nombre>.tmp`, lo abre entero con `ZipFile` para comprobarlo, y lo renombra (ATOMIC_MOVE, REPLACE_EXISTING) a `<nombre>`. Entradas: `vault/<ruta relativa>` (todos los archivos normales, incluidas carpetas ocultas como `.obsidian`, sin seguir enlaces), `datos.json`, `ajustes.json` (si existen). Lanza excepción si algo falla; en ese caso borra el `.tmp`. No crea `carpeta`.
  - `fun copiasEn(carpeta: File): List<Copia>` — las `Fénix-AAAA-MM-DD.zip` válidas por nombre, de la más nueva a la más vieja; ignora `.tmp` y otros archivos.
  - `fun podar(carpeta: File, hoy: LocalDate)` — se quedan las 7 copias más nuevas y, de las demás, la más nueva de cada una de las 4 semanas ISO más recientes que tengan copia; borra el resto. Borra también los `*.zip.tmp`.
  - `fun sincronizar(desde: File, hacia: File): Int` — copia (vía `.tmp` + rename) a `hacia` las copias de `desde` que no estén allí; devuelve cuántas. No crea `hacia`.
  - `fun carpetaUsable(c: File?): Boolean` — `c != null && c.isDirectory && Files.isWritable(c.toPath())`; nunca crea nada.

- [ ] **Step 1: Write the failing tests** (en `RespaldoTest`, con `TemporaryFolder`)
  - `copiaContieneVaultDatosYAjustes`: vault con `Notas/a.md`, `Sobre mí.md`, `.obsidian/app.json`; zip tiene `vault/Notas/a.md`, `vault/Sobre mí.md`, `vault/.obsidian/app.json`, `datos.json`, `ajustes.json` con su contenido.
  - `enlaceSimbolicoNoEntra`: `vault/fuera` → enlace a otra carpeta con `secreto.txt`; ninguna entrada contiene `secreto`.
  - `falloDejaLaCopiaBuenaIntacta`: existe `Fénix-2026-12-22.zip` bueno; `hacerCopia` con `carpeta` de solo lectura (o un `datos` ilegible) lanza; el zip bueno sigue igual y no queda `.tmp`.
  - `noCreaLaCarpeta`: `hacerCopia(…, File(tmp, "no/existe"), …)` lanza y `File(tmp,"no").exists() == false`.
  - `podarGuarda7Mas4Semanales`: 40 copias diarias seguidas hasta `hoy = 2026-12-22` → quedan 7 + 4 = 11 nombres exactos (calcula los esperados en el test); un `x.zip.tmp` desaparece; `otro.txt` sigue.
  - `sincronizarCopiaSoloLasQueFaltan`: A tiene 3, B tiene 1 de ellas → devuelve 2 y B tiene las 3.
  - `carpetaUsable`: inexistente → false; archivo → false; carpeta → true.

- [ ] **Step 2: Run to verify they fail**
  Run: `./gradlew :pc:test --tests '*respaldo.RespaldoTest' -q`
  Expected: FAIL (no compila: `Respaldo.kt` no existe)

- [ ] **Step 3: Implement `Respaldo.kt`** con las firmas de arriba. Recorrido con `Files.walk(vault)` sin `FOLLOW_LINKS`, incluyendo solo `Files.isRegularFile(p, NOFOLLOW_LINKS)`.

- [ ] **Step 4: Run to verify they pass** — mismo comando. Expected: PASS

- [ ] **Step 5: Commit**
```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/respaldo/Respaldo.kt pc/src/test/kotlin/com/fenixasistente/pc/respaldo/RespaldoTest.kt
git commit -m "pc: copias zip de los recuerdos (hacer, listar, podar, sincronizar)"
```

### Task 2: Restaurar una copia

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/respaldo/Respaldo.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/respaldo/RestaurarTest.kt`

**Interfaces:**
- Consumes: `Fuentes`, `hacerCopia` (Task 1); `PapeleraSistema` (`pc/archivos/Papelera.kt`, `suspend fun mandar(f: File): Boolean`).
- Produces: `suspend fun restaurar(zip: File, destino: Fuentes, papelera: PapeleraSistema)` — lanza `IllegalArgumentException` sin tocar nada si alguna entrada no es `datos.json`, `ajustes.json` o `vault/<ruta>` con ruta normalizada dentro del vault (sin `..`, no absoluta). Si es válido: extrae a una carpeta temporal hermana del vault, luego para el vault manda a la papelera cada archivo normal actual que no esté en la copia y escribe (reemplaza) los de la copia; reemplaza `datos.json`/`ajustes.json` si vienen. No sigue enlaces del vault actual (un enlace en el sitio de un archivo de la copia se reemplaza por el archivo, sin escribir a donde apuntaba).

- [ ] **Step 1: Write the failing tests**
  - `restauraYMandaLoQueSobraALaPapelera`: copia con `vault/Notas/a.md`="viejo"; vault actual con `Notas/a.md`="nuevo" y `Notas/b.md`; tras restaurar `a.md`=="viejo", `b.md` no existe y la papelera falsa recibió `b.md`.
  - `restauraDatosYAjustes`: contenido de `datos.json` y `ajustes.json` vuelve al de la copia.
  - `rechazaRutasQueSalen`: zips hechos a mano con `../x`, `/etc/x`, `vault/../../x` → `IllegalArgumentException`, el vault y `datos.json` no cambian, la papelera no recibió nada.
  - `enlaceEnElVaultNoSeSigue`: en el vault actual `Notas/a.md` es enlace a `fuera.txt`; tras restaurar `fuera.txt` no cambió y `Notas/a.md` es un archivo normal con el contenido de la copia.

- [ ] **Step 2: Run to verify they fail**
  Run: `./gradlew :pc:test --tests '*respaldo.RestaurarTest' -q` — Expected: FAIL (no compila)

- [ ] **Step 3: Implement `restaurar`** (validar todas las entradas antes de escribir nada).

- [ ] **Step 4: Run to verify they pass** — Expected: PASS

- [ ] **Step 5: Commit**
```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/respaldo/Respaldo.kt pc/src/test/kotlin/com/fenixasistente/pc/respaldo/RestaurarTest.kt
git commit -m "pc: restaurar una copia de los recuerdos sin salir del vault"
```

### Task 3: Respaldador — cuándo, dónde y qué decir

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/respaldo/Respaldador.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/respaldo/RespaldadorTest.kt`

**Interfaces:**
- Consumes: todo lo de Task 1 y 2; `IdiomaActual` (`app.idioma`).
- Produces:
```kotlin
class Respaldador(
    private val fuentes: () -> Fuentes,
    private val usb: () -> File?,          // null = sin carpeta elegida
    private val planB: File,               // Rutas.datos/respaldos
    private val idioma: IdiomaActual,
    private val hoy: () -> LocalDate = { LocalDate.now() },
) {
    /** Si hoy no hay copia (ni en la USB ni en el plan B), la hace. Devuelve la frase a anunciar o null. */
    suspend fun siToca(): String?
    /** Copia ya, aunque hoy ya haya una (la reemplaza). Devuelve la frase para Juan. */
    suspend fun copiarAhora(): String
    /** Las copias disponibles, USB primero; misma fecha en ambas = la de la USB. */
    fun copias(): List<Copia>
    /** La copia más nueva con fecha <= [fecha], o null. */
    fun copiaPara(fecha: LocalDate): Copia?
    /** Guarda una copia del estado actual y restaura [copia]. */
    suspend fun recuperar(copia: Copia)
}
```
- Reglas: todo bajo un `Mutex` y en `Dispatchers.IO`. Si `carpetaUsable(usb())`: primero `sincronizar(planB, usb)`, luego la copia va a la USB y se poda la USB. Si no: `planB.mkdirs()`, la copia va al plan B y se poda el plan B. Si la escritura en la USB lanza, se intenta el plan B. `recuperar` hace la copia previa con `copiarAhora()` (no la poda en ese mismo paso si la de hoy ya existía: la copia previa se guarda como hoy, reemplazando) y luego `restaurar`.
- Frases (ES; escribir IT/FR/EN):
  - USB no conectada / no elegida, copia en el plan B (solo la primera vez del día): «La USB de respaldo no está conectada; guardé la copia de tus recuerdos en la PC.»
  - `siToca` copia en la USB: null (en silencio).
  - `copiarAhora` en la USB: «Listo, copié tus recuerdos en la USB.»; en el plan B: la frase de «no está conectada».
  - Falla todo: «No pude hacer la copia de tus recuerdos: <mensaje>.»

- [ ] **Step 1: Write the failing tests**
  - `copiaUnaVezPorDia`: dos `siToca()` el mismo día → un solo zip en la USB; la segunda devuelve null.
  - `variosDiasCerradoHaceUnaSola`: `hoy` salta del 10 al 15 → una copia, la del 15.
  - `usbNoMontadaNoSeCreaYVaAlPlanB`: `usb = File(tmp, "media/USB/Fénix")` inexistente → `File(tmp,"media").exists()==false`, zip en el plan B, frase de «no está conectada»; segundo `siToca()` ese día → null.
  - `usbVuelveYSeSincroniza`: día 1 sin USB (plan B), día 2 con USB → la USB tiene las dos copias.
  - `usbQueFallaUsaElPlanB`: USB de solo lectura (`setWritable(false)`) → zip en el plan B y la frase de «no está conectada»; sin `.tmp` en la USB.
  - `copiaParaEligeLaMasNuevaAnterior`: copias del 18 y 20; `copiaPara(19)` = 18, `copiaPara(25)` = 20, `copiaPara(10)` = null.
  - `recuperarGuardaAntesElEstadoActual`: tras `recuperar(copia del 18)`, existe una copia de hoy con el contenido que había antes de restaurar.

- [ ] **Step 2: Run to verify they fail**
  Run: `./gradlew :pc:test --tests '*respaldo.RespaldadorTest' -q` — Expected: FAIL (no compila)

- [ ] **Step 3: Implement `Respaldador.kt`.**

- [ ] **Step 4: Run to verify they pass** — Expected: PASS

- [ ] **Step 5: Commit**
```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/respaldo/Respaldador.kt pc/src/test/kotlin/com/fenixasistente/pc/respaldo/RespaldadorTest.kt
git commit -m "pc: el respaldador decide cuándo y dónde copiar los recuerdos"
```

### Task 4: Por voz, Ajustes y arranque

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/respaldo/HerramientaRespaldo.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/respaldo/HerramientaRespaldoTest.kt`
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/ajustes/AjustesPc.kt` (+ su test si existe), `pc/src/main/kotlin/com/fenixasistente/pc/ventanas/PantallaAjustes.kt`, `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`, `pc/LEEME.md`

**Interfaces:**
- Consumes: `Respaldador` (Task 3).
- Produces:
  - `AjustesPc.carpetaRespaldo: String = ""` (leído/escrito en el JSON como `"carpetaRespaldo"`), y `fun carpetaRespaldo(a: AjustesPc, casa: File): File?` — vacío → null; `~`/`~/` como `carpetaVault`.
  - `class HerramientaRespaldo(respaldador: Respaldador, idioma: IdiomaActual, reiniciar: () -> Unit, hoy: () -> LocalDate = { LocalDate.now() }) : Herramienta`, `nombre = "respaldo"`, parámetros `accion` (`copiar` | `recuperar`) y `fecha` (opcional: `AAAA-MM-DD`, `hoy`, `ayer`, `anteayer`; vacío = la más reciente).
  - `fun atajoRespaldo(texto: String, idiomas: Set<Idioma>): Atajo?` — reconoce, tras `normalizarOrden`/`simplificar`, con o sin «Fénix»/«Fenix»/«Phoenix»/«Félix»/«Feliz» delante:
    - copiar: «haz/has una copia de (mis/tus) recuerdos», «respalda mis recuerdos», «haz un respaldo», IT «fai un backup dei miei ricordi», FR «fais une sauvegarde de mes souvenirs», EN «back up my memories».
    - recuperar: «recupera mis recuerdos (de ayer|de anteayer|de hoy|del <día> de <mes>)», IT «recupera i miei ricordi …», FR «restaure mes souvenirs …», EN «restore my memories …». Fecha «del 20 de diciembre» → `2026-12-20` usando el año de `hoy()` (si queda en el futuro, el año anterior).
- `ejecutar`:
  - copiar → `Ok(respaldador.copiarAhora())`.
  - recuperar → `copiaPara(fecha)`; null → `Ok(«No tengo ninguna copia de esa fecha ni de antes.»)`; si no → `Confirmar(AccionPendiente(resumen = «Recuperar tus recuerdos del <fecha>», lectura = «¿Recupero tus recuerdos del <fecha>? Reemplaza tus notas de ahora; antes guardo una copia.»))` cuyo `ejecutar` llama `recuperar`, luego `reiniciar()`, y devuelve «Recuperé tus recuerdos del <fecha>. Me reinicio para cargarlos.». Si la copia elegida no es de la fecha pedida, la lectura lo dice: «No tengo copia del <pedida>; la más cercana es del <fecha>.» + la pregunta.
  - Fecha mostrada como «20 de diciembre» en cada idioma (formato largo del idioma, sin año si es el actual).
- Main: `val respaldador = Respaldador({ Fuentes(carpetaVault(ajustes.value, casa), archivoDatos, archivoAjustes) }, { carpetaRespaldo(ajustes.value, casa) }, File(Rutas.datos, "respaldos"), idioma)`; registrar `HerramientaRespaldo(respaldador, idioma, reiniciar = { alcance.launch { esperarLibre(libreParaMejora); pedirReinicio.value = true } })` en la lista de herramientas; `alcance.launch { while (isActive) { runCatching { respaldador.siToca() }.getOrNull()?.let(conversador::anunciar); delay(60 * 60 * 1000L) } }` después del aviso de `mejorador.alArrancar()`.
- PantallaAjustes: `Campo("Carpeta de respaldo (en la USB); vacío = sin respaldo en USB", ajustes.carpetaRespaldo) { cambiar(ajustes.copy(carpetaRespaldo = it)) }` justo después del de Obsidian.
- LEEME: sección «Copia de tus recuerdos»: qué se copia, cómo elegir la carpeta de la USB (p. ej. `/run/media/<usuario>/<USB>/Fénix`, la carpeta tiene que existir), plan B, frases de voz, y que **las copias no van cifradas**.

- [ ] **Step 1: Write the failing tests** (`HerramientaRespaldoTest`, con `Respaldador` real sobre `TemporaryFolder` y `hoy` fijo = 2026-12-22)
  - `atajoCopiar`: «Fénix, haz una copia de mis recuerdos», «respalda mis recuerdos», «back up my memories» → `accion=copiar`.
  - `atajoRecuperarFechas`: «recupera mis recuerdos de ayer» → `recuperar` + `2026-12-21`; «Fénix, recupera mis recuerdos del 20 de diciembre» → `2026-12-20`; «restore my memories» → `recuperar` sin fecha.
  - `atajoNoSeDisparaConOtrasFrases`: «tengo buenos recuerdos de ayer», «copia este archivo», «recuerda comprar pan» → null.
  - `recuperarPideConfirmacionYReinicia`: con una copia del 20, `ejecutar(recuperar, 2026-12-20)` → `Confirmar`; al ejecutar la acción, el vault vuelve al del 20 y `reiniciar` se llamó una vez.
  - `recuperarSinCopia`: sin copias → `Ok` con el texto de «No tengo ninguna copia…» y `reiniciar` no se llamó.
  - `carpetaRespaldoVaciaEsNull` y `ajustesGuardanCarpetaRespaldo` (ida y vuelta por el JSON, en el test de AjustesPc).

- [ ] **Step 2: Run to verify they fail**
  Run: `./gradlew :pc:test --tests '*respaldo.HerramientaRespaldoTest' --tests '*AjustesPc*' -q` — Expected: FAIL (no compila)

- [ ] **Step 3: Implement** la herramienta, el ajuste, el campo, el cableado en Main y el LEEME.

- [ ] **Step 4: Run to verify they pass, full suite and smoke run**
  Run: `./gradlew :nucleo:test :pc:test -q` — Expected: exit 0
  Run: `pkill Xvfb; (Xvfb :99 -screen 0 1366x768x24 &>/dev/null &); sleep 2; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q; echo $?` — Expected: `124`

- [ ] **Step 5: Commit**
```bash
git add pc/src/main/kotlin/com/fenixasistente/pc/respaldo/HerramientaRespaldo.kt pc/src/test/kotlin/com/fenixasistente/pc/respaldo/HerramientaRespaldoTest.kt pc/src/main/kotlin/com/fenixasistente/pc/ajustes/AjustesPc.kt pc/src/main/kotlin/com/fenixasistente/pc/ventanas/PantallaAjustes.kt pc/src/main/kotlin/com/fenixasistente/pc/Main.kt pc/LEEME.md
git commit -m "pc: copia de los recuerdos por voz, en Ajustes y cada hora"
```

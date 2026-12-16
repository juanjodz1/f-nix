# Memoria de Fénix en Obsidian · Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Las notas y los datos de Fénix PC viven como `.md` en un vault de Obsidian que Juan ve y edita.

**Architecture:** Dos implementaciones nuevas de las interfaces que ya existen (`NotaDao`, `DatoDao` de `:nucleo`) sobre archivos de una carpeta; las herramientas no cambian. Una función de migración copia lo de `datos.json` al vault la primera vez. Recordatorios siguen en `AlmacenJson`.

**Tech Stack:** Kotlin/JVM 21, `java.nio.file`, JUnit 4 + `TemporaryFolder`.

**Spec:** `docs/superpowers/specs/2026-12-16-fenix-pc-obsidian-design.md`

## Global Constraints

- Carpeta por defecto `~/Obsidian/Fénix`; cambiable en Ajustes (`AjustesPc.carpetaObsidian`).
- Notas en `Notas/`, nombre `AAAA-MM-DD <primeras palabras>.md`; repetido → « 2», « 3»…; cuerpo = texto de la nota.
- Datos en `Sobre mí.md`, una línea `- texto` por dato, lo nuevo al final; se relee en cada consulta; otras líneas se conservan tal cual.
- Borrar nota = papelera del sistema (`PapeleraSistema`), nunca borrado definitivo.
- Escritura atómica (temporal + `Files.move(ATOMIC_MOVE)`).
- Migración: solo si el vault no tiene `Notas/` con `.md` ni `Sobre mí.md`; `datos.json` → copia `datos.json.antes-de-obsidian`.
- Nada del vault va a la nube.

## Review Focus

1. Juan renombra o edita una nota en Obsidian entre «léeme mis notas» y «borra la nota 2» → se borra la que él ve como 2 o un error claro, nunca otra. (Tarea 1, `idEstableAunqueCambienOtras`)
2. `Sobre mí.md` con títulos, líneas en blanco y texto libre de Juan → solo `- ` cuenta y borrar un dato deja el resto byte a byte. (Tarea 1, `borrarDatoConservaLoDemas`)
3. Nota con `/`, `:`, `?` o emoji, o de 300 letras → nombre de archivo válido y corto; el texto completo queda en el cuerpo. (Tarea 1, `nombreSeguro`)
4. Carpeta del vault que no existe o se cambia en Ajustes → se crea al escribir; leer una vacía da lista vacía. (Tarea 1, `carpetaNuevaVacia`)
5. Arrancar dos veces → la migración no duplica. (Tarea 2, `migrarUnaSolaVez`)

---

### Task 1: Notas y datos en archivos `.md`

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/datos/VaultObsidian.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/datos/VaultObsidianTest.kt`

**Interfaces:**
- Consumes: `NotaDao`, `DatoDao`, `Nota(id, texto, creada)`, `Dato(id, texto, creado)` (`com.fenixasistente.app.datos`); `PapeleraSistema` (`com.fenixasistente.pc.archivos`); `PapeleraFalsa` en pruebas.
- Produces: `class VaultObsidian(carpeta: () -> File, papelera: PapeleraSistema, ahora: () -> Long = System::currentTimeMillis)` con `val notas: NotaDao`, `val datos: DatoDao`, `fun vacio(): Boolean`.
- Ids: nota → hash estable (positivo, `Long`) de su nombre de archivo; dato → hash de su texto + nº de aparición. Así «borra la nota 2» sigue apuntando a la misma nota aunque se lea otra vez.

- [ ] **Step 1: Pruebas** (carpeta en `TemporaryFolder`, `PapeleraFalsa`):
  - `anotarCreaArchivo`: `notas.insertar(Nota(texto="comprar leche", creada=<2026-12-16>))` → existe `Notas/2026-12-16 comprar leche.md` con cuerpo `comprar leche`; `todos()` la devuelve con ese texto.
  - `nombreRepetido`: dos veces la misma nota el mismo día → `… comprar leche.md` y `… comprar leche 2.md`.
  - `nombreSeguro`: texto `"a/b: ¿qué? 🔥"` + 300 letras → nombre sin `/ \ : * ? " < > |`, ≤ 60 letras antes de `.md`; cuerpo con el texto completo.
  - `notaHechaAMano`: `Notas/idea.md` escrita por la prueba → aparece en `todos()`; `creada` = fecha de modificación.
  - `ordenMasRecientePrimero`.
  - `borrarNotaVaALaPapelera`: `borrar(id)` → archivo fuera de `Notas/`, `PapeleraFalsa.mandados` lo tiene.
  - `idEstableAunqueCambienOtras`: leer, crear otra nota a mano, borrar por el id leído antes → se borra la correcta.
  - `datoAlFinal`: dos `datos.insertar` → `Sobre mí.md` = `- uno\n- dos\n`; `todos()` = `[dos, uno]`.
  - `datosEditadosAMano`: el archivo con `# Sobre mí`, línea en blanco, `texto suelto`, `- tengo un perro` → `todos()` = `[tengo un perro]`.
  - `borrarDatoConservaLoDemas`: borrar ese dato → el archivo queda igual salvo esa línea.
  - `carpetaNuevaVacia`: carpeta inexistente → `todos()` vacío en los dos y `vacio()` true; `insertar` la crea.
- [ ] **Step 2:** `./gradlew :pc:test --tests '*VaultObsidianTest*' -q` → falla al compilar (`VaultObsidian` no existe).
- [ ] **Step 3:** Implementar en `VaultObsidian.kt`. `carpeta()` se evalúa en cada llamada (Ajustes puede cambiarla). Un `Mutex` para escrituras.
- [ ] **Step 4:** Mismo comando → PASA.
- [ ] **Step 5:** Commit `pc: notas y datos de Fénix como archivos de Obsidian`.

### Task 2: Ajuste, migración y conexión

**Files:**
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/ajustes/AjustesPc.kt` (`carpetaObsidian: String = ""` → vacío significa `~/Obsidian/Fénix`; leído y guardado), `pc/src/main/kotlin/com/fenixasistente/pc/ventanas/PantallaAjustes.kt` (campo «Carpeta de Obsidian (vault)»), `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt`, `pc/LEEME.md` (sección «Memoria en Obsidian»).
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/datos/Migracion.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/datos/MigracionTest.kt`, `AjustesPcTest` (prueba nueva).

**Interfaces:**
- Consumes: `VaultObsidian` (Tarea 1), `AlmacenJson(archivo).notas/.datos`.
- Produces: `suspend fun migrarAObsidian(almacen: AlmacenJson, archivoJson: File, vault: VaultObsidian): Int` (cuántas cosas copió); `fun carpetaVault(a: AjustesPc, casa: File): File`.

- [ ] **Step 1: Pruebas:**
  - `migraNotasYDatos`: almacén con 2 notas y 1 dato, vault vacío → devuelve 3; vault con esas notas (misma fecha `creada`) y el dato; existe `datos.json.antes-de-obsidian`.
  - `migrarUnaSolaVez`: segunda llamada → 0 y nada duplicado.
  - `noMigraSobreVaultUsado`: vault con `Sobre mí.md` → 0.
  - AjustesPc `carpetaObsidianIdaYVuelta`; archivo viejo → `""`; `carpetaVault(AjustesPc(), casa)` = `casa/Obsidian/Fénix`.
- [ ] **Step 2:** `./gradlew :pc:test --tests '*Migracion*' --tests '*AjustesPc*' -q` → falla al compilar.
- [ ] **Step 3:** Implementar. En `Main.kt`: `val vault = VaultObsidian({ carpetaVault(ajustes.value, casa) }, PapeleraGio(comandos))`; al arrancar `alcance.launch { migrarAObsidian(almacen, archivo, vault) }` antes de usar memoria (en el mismo `runBlocking` de arranque si lo hay); `HerramientaAnotar/LeerNotas/BorrarNota` usan `vault.notas`; `RecordarDato/QueSabes/Memoria/EscribirCorreo` usan `vault.datos`. LEEME: crear el vault en Obsidian («Abrir carpeta como vault» → `~/Obsidian/Fénix`), qué archivo es cada cosa, que se puede editar, que borrar va a la papelera, `sudo pacman -S obsidian`.
- [ ] **Step 4:** `./gradlew :pc:test :nucleo:test -q` → PASA todo. Smoke: `(Xvfb :99 -screen 0 1366x768x24 &); DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q` → 124 sin excepciones.
- [ ] **Step 5:** Commit `pc: la memoria de Fénix vive en Obsidian` y push a `claude/jarvis-movil` y `main`.

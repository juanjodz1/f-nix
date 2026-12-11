# Fénix PC · Etapa 5 (archivos y carpetas) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fénix escanea repetidos y basura, organiza, mueve, renombra y crea en las carpetas de Juan, siempre con plan →
«sí» → hacer, y deshace la última operación.

**Architecture:** Paquete nuevo `pc/.../archivos/` con piezas puras sobre `java.io.File` (zonas, escáner, plan y
ejecutor con registro), probadas en carpetas temporales; herramientas finas en `pc/.../herramientas/Carpetas.kt` que
devuelven `ResultadoHerramienta.Confirmar`. Un único cambio en `:nucleo`: un aviso hablado antes de ejecutar una
herramienta lenta.

**Tech Stack:** Kotlin/JVM 21, `java.nio.file`, `java.security.MessageDigest`, kotlinx.serialization (registro JSON),
JUnit 4 + `TemporaryFolder`, `gio trash` / `xdg-user-dir` vía `Comandos`.

**Spec:** `docs/superpowers/specs/2026-12-11-fenix-pc-etapa5-carpetas-design.md` (y el punto 5 de
`docs/superpowers/specs/2026-12-09-fenix-pc-design.md`).

## Global Constraints

- Nada fuera de `~` (tras resolver `..` y enlaces), nunca `~` misma como objetivo, nunca un componente oculto (`.`).
- Protegida: carpeta con `.git` y todo lo de dentro; tampoco se mueve/renombra/manda a la papelera una carpeta que
  tenga una protegida debajo. Enlaces simbólicos: ni se siguen ni se mueven.
- Zona de escaneo: Escritorio, Descargas, Documentos, Imágenes, Música, Vídeos según `xdg-user-dir`; se omite la que
  falte o apunte a `~`.
- Nunca sobrescribe: destino ocupado → `nombre (2).ext`, `(3)`…
- Borrar = `gio trash`. Nada sale a internet. Toda operación que cambia algo pasa por `Confirmar`.
- Antes de cada paso: el origen sigue igual (existe, tamaño, fecha); en repetidos también la copia que se queda.
- Registro de deshacer: `~/.local/share/fenix/ultima-operacion.json` (`Rutas.datos`), reemplaza al anterior.
- Escaneo: tope 200 000 archivos o 2 min → contesta con lo hallado y lo dice.
- Basura: `.part .crdownload .download .partial`; 0 bytes; carpetas vacías (sin nada, ni oculto); `.tmp .temp` y
  nombres terminados en `~`; `.zip .rar .7z .tar.*` con carpeta hermana del mismo nombre base; instaladores
  (`.exe .msi .AppImage .deb .rpm .pkg.tar.zst`) en Descargas con > 30 días; capturas (`Imágenes/Capturas de
  pantalla` o `Imágenes/Screenshots`) con > 30 días.
- Preferencia para quedarse en repetidos: Documentos > Imágenes = Música = Vídeos > Escritorio > Descargas > otra;
  luego nombre sin marca de copia (`(1)`, ` - copia`, `copy`); luego la más antigua.
- Textos en español; lectura de voz corta; la tarjeta con hasta 15 líneas y «…y N más».

## Review Focus

1. Nombres con espacios, tildes, eñes, emojis o paréntesis en todas las operaciones → funcionan y la búsqueda por voz
   los encuentra (test en Task 2 y Task 4).
2. Carpeta sin permiso de lectura o enlace roto durante el escaneo → se salta sin caerse (test en Task 3).
3. Mover una carpeta dentro de sí misma o de una subcarpeta suya → se rechaza en el plan (test en Task 4).
4. Deshacer cuando el sitio original ya está ocupado o el archivo ya no está → no sobrescribe, lo cuenta y nombra
   (test en Task 4).
5. Tres copias idénticas, una en Descargas, una en Documentos y una vacía → se queda exactamente la de Documentos;
   la vacía cuenta como basura, no como repetido (test en Task 3).

---

### Task 1: Aviso hablado antes de una herramienta lenta (`:nucleo`)

**Files:**
- Modify: `nucleo/src/main/kotlin/com/fenixasistente/app/herramientas/Herramienta.kt`
- Modify: `nucleo/src/main/kotlin/com/fenixasistente/app/asistente/Asistente.kt` (`usar`)
- Test: `nucleo/src/test/kotlin/com/fenixasistente/app/asistente/AsistenteTest.kt`

**Interfaces:**
- Produces: `fun aviso(args: JsonObject): String? = null` en `Herramienta`. Si no es null, `Asistente.usar` emite
  `EventoTurno.Fragmento("$aviso ")` justo después de `UsandoHerramienta` y antes de `ejecutar`; el aviso **no** entra
  en `respuesta` ni en el historial.

- [ ] **Step 1: Test** `avisoSeEmiteAntesDeEjecutar`: `HerramientaFalsa` (añadir parámetro `avisar: String? = null` en
  `GramaticaTest.kt` y `override fun aviso(args) = avisar`) con `avisar = "Revisando tus archivos."` y resultado
  `Ok("Todo limpio.")`; los eventos de `turno("revisa")` son, en orden, `UsandoHerramienta`, `Fragmento("Revisando tus
  archivos. ")`, … y `texto(ev)` termina en `"Todo limpio."`. Segundo test `avisoNoQuedaEnElHistorial`: tras ese turno,
  el prompt del siguiente turno no contiene «Revisando tus archivos».
- [ ] **Step 2:** `./gradlew -q :nucleo:test --tests '*AsistenteTest*'` → FAIL (no compila / falta el evento).
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** `./gradlew -q :nucleo:test` → todo verde.
- [ ] **Step 5:** Commit «Núcleo: aviso hablado antes de una herramienta lenta».

### Task 2: Zonas, carpetas de usuario y búsqueda por nombre

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Zonas.kt`
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/BuscarNombre.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/archivos/ZonasTest.kt`, `BuscarNombreTest.kt`

**Interfaces:**
- Produces:
  - `enum class CarpetaUsuario(val clave: String, val nombres: List<String>)` — `ESCRITORIO("DESKTOP", ["escritorio"])`,
    `DESCARGAS("DOWNLOAD", ["descargas"])`, `DOCUMENTOS("DOCUMENTS", ["documentos"])`, `IMAGENES("PICTURES",
    ["imagenes","fotos"])`, `MUSICA("MUSIC", ["musica"])`, `VIDEOS("VIDEOS", ["videos"])`.
  - `suspend fun leerCarpetasUsuario(comandos: Comandos, home: File): Map<CarpetaUsuario, File>` (corre
    `xdg-user-dir <clave>`; omite salida vacía, código ≠ 0, inexistente o igual a `home`).
  - `class Zonas(val home: File, val usuario: Map<CarpetaUsuario, File>)` con:
    `fun dentro(f: File): Boolean` (canónico bajo `home`, ≠ `home`, sin componente oculto relativo a `home`, no enlace),
    `fun protegida(f: File): Boolean` (ella o un ancestro hasta `home` contiene `.git`),
    `fun contieneProtegida(dir: File): Boolean` (algún descendiente no oculto contiene `.git`; recorrido sin seguir
    enlaces), `fun tocable(f: File): Boolean = dentro(f) && !protegida(f)`,
    `fun movible(f: File): Boolean = tocable(f) && !(f.isDirectory && contieneProtegida(f))`,
    `fun zonaEscaneo(): List<File>`, `fun carpetaPorNombre(dicho: String): File?` (primero `CarpetaUsuario.nombres`
    con `simplificar` y sin «mis/mi/la/el/carpeta (de)», luego carpetas de primer nivel de `home` y de la zona de
    escaneo por nombre simplificado; solo tocables), `fun preferencia(f: File): Int` (menor = mejor: Documentos 0;
    Imágenes/Música/Vídeos 1; Escritorio 2; Descargas 3; otra 4).
  - `fun buscarPorNombre(dicho: String, donde: List<File>, zonas: Zonas, max: Int = 3): List<File>` — recorre `donde`
    (tocables, sin ocultos), compara `clave(nombre sin extensión)` con `clave(dicho)` donde `clave` = `simplificar` +
    solo letras/dígitos/espacios + quita «el/la/los/las/archivo/foto/pdf/documento/de/del» sueltos; exacto > empieza
    por > contiene; empates por nombre más corto.

- [ ] **Step 1: Tests** (en `TemporaryFolder` como `home`):
  `fueraDeHomeNoEsTocable` (`/etc/hosts`, `home/../x`), `homeMismaNoEsTocable`, `ocultoNoEsTocable`
  (`home/.config/a`, `home/Documentos/.secreto`), `repoEsProtegidoConTodoAdentro` (`home/f-nix/.git` →
  `protegida(home/f-nix/pc/x.kt)`), `carpetaQueContieneRepoNoEsMovible` (`home/Proyectos/f-nix/.git` →
  `movible(home/Proyectos) == false`, `tocable(home/Proyectos/notas.txt) == true`), `enlaceNoEsTocable`,
  `carpetaPorNombreEntiendeMisDescargas` («mis descargas», «Descargas», «la carpeta de fotos» → Imágenes),
  `leerCarpetasUsuarioOmiteLasQueApuntanAHome` (ComandosFalsos con `xdg-user-dir`), y en `BuscarNombreTest`:
  `encuentraConTildesYParentesis` («el pdf del icetex» → `Recibo_ICETEX-2026 (1).pdf`), `exactoGanaAContiene`,
  `nombreConEmojiYEñe` («año nuevo» → `Año Nuevo 🎉.jpg`), `noBuscaEnOcultasNiProtegidas`, `maximoTres`.
- [ ] **Step 2:** `./gradlew -q :pc:test --tests '*ZonasTest*' --tests '*BuscarNombreTest*'` → FAIL (no compila).
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** mismos tests → PASS.
- [ ] **Step 5:** Commit «PC: zonas que Fénix puede tocar y búsqueda de archivos por nombre dicho».

### Task 3: Escáner de repetidos y basura

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Escaner.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/archivos/EscanerTest.kt`

**Interfaces:**
- Consumes: `Zonas` (Task 2).
- Produces:
  - `enum class Motivo(val texto: String)` — `REPETIDO("repetido")`, `A_MEDIAS("descarga a medias")`,
    `VACIO("archivo vacío")`, `CARPETA_VACIA("carpeta vacía")`, `TEMPORAL("temporal")`,
    `YA_DESCOMPRIMIDO("ya descomprimido")`, `INSTALADOR_VIEJO("instalador viejo")`, `CAPTURA_VIEJA("captura vieja")`.
  - `data class Hallazgo(val archivo: File, val motivo: Motivo, val bytes: Long, val quedaCon: File? = null)`.
  - `data class Escaneo(val hallazgos: List<Hallazgo>, val incompleto: Boolean)` con `val bytes: Long`.
  - `fun motivoBasura(f: File, zonas: Zonas, ahora: Instant): Motivo?` (archivos y carpetas; carpeta vacía =
    `list()` vacía).
  - `class Escaner(zonas: Zonas, ahora: () -> Instant = Instant::now, maxArchivos: Int = 200_000,
    plazoMs: Long = 120_000, reloj: () -> Long = System::currentTimeMillis)` con
    `fun escanear(raices: List<File> = zonas.zonaEscaneo()): Escaneo` — recorrido con `Files.walkFileTree` sin seguir
    enlaces, salta ocultos y protegidas, ignora errores de lectura (`visitFileFailed` → CONTINUE); un archivo es basura
    o candidato a repetido, nunca ambos (basura primero); repetidos: tamaño ≥ 1 → resumen SHA-256 de los primeros
    64 KB → SHA-256 entero; se queda `minWith(preferencia, tieneMarcaDeCopia, lastModified)`.
  - `fun tieneMarcaDeCopia(nombre: String): Boolean` (`(\d+)` antes de la extensión, ` - copia`, `copia`, `copy`).

- [ ] **Step 1: Tests:** uno por regla de basura con su caso negativo (`aMediasEsBasura`, `vacioEsBasura`,
  `carpetaVaciaEsBasuraPeroConOcultoNo`, `temporalYTildeFinal`, `zipConCarpetaHermanaEsBasura` / `zipSinCarpetaNo`,
  `instaladorViejoSoloEnDescargas` (31 días en Descargas sí; 31 días en Documentos no; 5 días en Descargas no),
  `capturaVieja` (31 días en `Imágenes/Capturas de pantalla` sí, 5 días no; foto de 31 días fuera de capturas no));
  `repetidosPorContenidoNoPorNombre` (`a.txt` y `b.txt` iguales → 1 hallazgo; `c.txt` mismo nombre que `a.txt` en otra
  carpeta pero distinto → nada); `seQuedaLaDeDocumentos` (Review Focus 5: Descargas/foto.jpg, Documentos/foto (1).jpg
  iguales + Escritorio/vacia.jpg de 0 bytes → REPETIDO de la de Descargas con `quedaCon` = la de Documentos; la vacía
  VACIO); `sinPreferenciaGanaSinMarcaDeCopia`; `saltaSinPermisoYEnlaceRoto` (Review Focus 2: carpeta con
  `setReadable(false)` y enlace roto → no lanza; si el test corre como root y la carpeta sigue legible, `assumeTrue`);
  `noEntraEnRepoNiOcultas`; `topeDeArchivosMarcaIncompleto` (`maxArchivos = 3` con 5 archivos → `incompleto`).
- [ ] **Step 2:** `./gradlew -q :pc:test --tests '*EscanerTest*'` → FAIL.
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** → PASS.
- [ ] **Step 5:** Commit «PC: escáner de repetidos y basura en las carpetas de usuario».

### Task 4: Plan, ejecutor con registro, papelera y deshacer

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Operaciones.kt`
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Papelera.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/archivos/OperacionesTest.kt`, `PapeleraTest.kt`

**Interfaces:**
- Consumes: `Zonas`, `Hallazgo` (Tasks 2–3).
- Produces:
  - `@Serializable data class Firma(val bytes: Long, val modificado: Long)`; `fun firma(f: File): Firma`.
  - `@Serializable sealed interface Paso` — `Mover(origen: String, destino: String, firma: Firma)`,
    `CrearCarpeta(ruta: String)`, `CrearArchivo(ruta: String, contenido: String)`,
    `Papelera(ruta: String, firma: Firma, quedaCon: String? = null, firmaQueda: Firma? = null)`. Rutas absolutas.
  - `fun destinoLibre(f: File, ocupados: Set<File> = emptySet()): File` → `f` o `nombre (2).ext`, `(3)`…
    (`archivo.tar.gz` → `archivo (2).tar.gz`).
  - `sealed interface Planeado { data class Listo(val pasos: List<Paso>); data class Rechazado(val motivo: String) }`
    y `fun planMover(origen: File, carpetaDestino: File, nuevoNombre: String? = null, zonas: Zonas): Planeado` —
    rechaza si origen no `movible`, destino no `tocable`, destino dentro del origen (Review Focus 3), u origen enlace;
    si la carpeta destino no existe añade `CrearCarpeta` antes; el nombre final pasa por `destinoLibre`.
  - `fun interface PapeleraSistema { fun mandar(f: File): Boolean }`; `class PapeleraGio(comandos: Comandos)` (corre
    `gio trash -- <ruta>`, `true` si código 0, con `runBlocking` permitido o `suspend`, a criterio).
  - `fun restaurarDePapelera(original: File, desde: Instant, carpetaPapelera: File): Boolean` — busca en
    `carpetaPapelera/info/*.trashinfo` `Path=` (URL-decodificado) igual a `original` y `DeletionDate` ≥ `desde`
    (hora local `yyyy-MM-ddTHH:mm:ss`); mueve `files/<nombre>` a `original` si está libre y borra el `.trashinfo`.
  - `data class Informe(val hechos: Int, val saltados: List<String>, val renombrados: List<Pair<String,String>>)`.
  - `class Ejecutor(registro: File, papelera: PapeleraSistema, carpetaPapelera: File, ahora: () -> Instant)` con
    `fun ejecutar(pasos: List<Paso>, descripcion: String): Informe` (revisa firma de cada origen y de `quedaCon`; si no
    cuadra, salta y nombra; escribe el registro con `descripcion`, inicio y solo los pasos hechos — también si alguno
    falló) y `fun deshacer(): String` (pasos al revés: `Mover` → de vuelta si el original está libre; `CrearCarpeta` →
    borra si sigue vacía; `CrearArchivo` → borra si el contenido no cambió; `Papelera` → `restaurarDePapelera`; borra
    el registro al final; textos: «Deshice: volvieron N archivos a su sitio.» / «No hay nada que deshacer.» y, si
    algo no se pudo, «No pude devolver: a, b.»).

- [ ] **Step 1: Tests** (papelera falsa en el test que imita el formato freedesktop: escribe `files/<n>` e
  `info/<n>.trashinfo` con `[Trash Info]`, `Path=` codificado y `DeletionDate=`):
  `destinoLibreNumera` (incluye `.tar.gz` y `foto (2).jpg` ocupada → `foto (3).jpg`),
  `planMoverRechazaCarpetaDentroDeSiMisma`, `planMoverRechazaProtegidaYOculta`, `planMoverCreaDestinoQueFalta`,
  `moverConNombreRaro` (Review Focus 1: `Año Nuevo 🎉 (copia).jpg` ida y vuelta), `ejecutarSaltaSiElOrigenCambio`,
  `ejecutarSaltaGrupoSiLaCopiaQueQuedaCambio`, `ejecutarNoSobrescribe`, `deshacerMoverYCrear`,
  `deshacerSacaDeLaPapelera`, `deshacerNoPisaSiElSitioEstaOcupado` (Review Focus 4: nombra el archivo, no sobrescribe),
  `deshacerSobreviveAReiniciar` (nuevo `Ejecutor` con el mismo `registro`), `deshacerSinRegistro`,
  y en `PapeleraTest`: `restaurarIgnoraEntradasAnteriores` y `restaurarDecodificaEspaciosYTildes`.
- [ ] **Step 2:** `./gradlew -q :pc:test --tests '*OperacionesTest*' --tests '*PapeleraTest*'` → FAIL.
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** → PASS.
- [ ] **Step 5:** Commit «PC: planes de archivos que nunca sobrescriben, papelera y deshacer la última operación».

### Task 5: Organizar por tipo y textos (lectura y tarjeta)

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Organizar.kt`
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/archivos/Textos.kt`
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/archivos/OrganizarTest.kt`, `TextosTest.kt`

**Interfaces:**
- Consumes: `Paso`, `destinoLibre`, `Zonas`, `Escaneo`, `Hallazgo` (Tasks 2–4).
- Produces:
  - `fun tipoDe(f: File): String` → `"Imágenes"`, `"Documentos"`, `"Vídeos"`, `"Música"`, `"Comprimidos"`,
    `"Instaladores"` u `"Otros"` (mapa de extensiones a criterio; `.tar.gz` → Comprimidos; sin extensión → Otros).
  - `fun planOrganizar(carpeta: File, zonas: Zonas): Planeado` — solo archivos sueltos (no carpetas, no ocultos, no
    enlaces) a `carpeta/<tipo>`; si `carpeta/<tipo>` existe como archivo, se usa `destinoLibre`; `CrearCarpeta` por
    cada tipo nuevo; rechaza carpeta no `tocable` o sin archivos sueltos («No hay archivos sueltos en X.»).
  - `fun tamanoLegible(bytes: Long): String` → `"0 B"`, `"512 B"`, `"1,5 KB"`, `"2,3 GB"` (base 1024, una cifra
    decimal con coma; sin decimal si es entero).
  - `fun lecturaEscaneo(e: Escaneo): String` → nada: `"Todo limpio."`; si no: `"Encontré R repetidos y B de basura,
    T. ¿Los mando a la papelera?"` (omitir la parte en cero; singular «1 repetido»); si `incompleto`, empieza con
    `"Revisé hasta donde alcancé. "`.
  - `fun tarjetaEscaneo(e: Escaneo, home: File): String` — líneas `"<ruta relativa a ~> · <motivo> · <tamaño>"` (los
    repetidos añaden `" (queda <ruta>)"`), las más pesadas primero, máximo 15 y `"…y N más"`.
  - `fun tarjetaPasos(pasos: List<Paso>, home: File): String` — una línea por paso (`"mover a → b"`, `"crear carpeta
    x"`, `"crear archivo x"`, `"a la papelera x"`), máx. 15 y `"…y N más"`; organizar resume primero
    `"37 archivos: 20 → Imágenes, 9 → Documentos, …"`.
  - `fun pasosLimpieza(e: Escaneo): List<Paso>` (cada hallazgo → `Paso.Papelera` con firmas; carpetas vacías al
    final).

- [ ] **Step 1: Tests:** `tipoDeConoceLosComunes` (jpg/PNG, pdf/docx/txt, mp4/mkv, mp3/flac, zip/tar.gz, AppImage/exe,
  `.xyz` y sin extensión → Otros), `organizarSoloSueltos` (subcarpeta existente y oculto quedan quietos),
  `organizarNoPisaArchivoLlamadoComoTipo`, `organizarVacioSeRechaza`, `tamanoLegible` (0, 512, 1536 → «1,5 KB»,
  2,3 GiB → «2,3 GB», 1 GiB → «1 GB»), `lecturaTodoLimpio`, `lecturaConCifras` (2 repetidos + 1 basura, singular y
  plural), `lecturaIncompleta`, `tarjetaCortaA15`, `pasosLimpiezaDejaCarpetasVaciasAlFinal`.
- [ ] **Step 2:** `./gradlew -q :pc:test --tests '*OrganizarTest*' --tests '*TextosTest*'` → FAIL.
- [ ] **Step 3:** Implementar.
- [ ] **Step 4:** → PASS.
- [ ] **Step 5:** Commit «PC: organizar una carpeta por tipo y los textos de los planes».

### Task 6: Herramientas, atajos, conexión y prueba de humo

**Files:**
- Create: `pc/src/main/kotlin/com/fenixasistente/pc/herramientas/Carpetas.kt`
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/Main.kt` (lista de herramientas: las de carpetas **antes** de
  `HerramientaAbrirBusqueda` — «busca repetidos» no debe abrir Firefox — y antes de `HerramientaPantalla`)
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/sistema/Rutas.kt` (`ultimaOperacion`, `papelera` =
  `XDG_DATA_HOME/Trash`)
- Modify: `pc/src/main/kotlin/com/fenixasistente/pc/ventanas/Globo.kt` (la tarjeta de confirmación con altura máxima y
  desplazable, porque `resumen` puede tener 16 líneas)
- Modify: `pc/LEEME.md` (sección «Etapa 5 · Tus archivos» con la lista de prueba)
- Test: `pc/src/test/kotlin/com/fenixasistente/pc/herramientas/CarpetasTest.kt`

**Interfaces:**
- Consumes: todo lo anterior; `Comandos`; `ResultadoHerramienta`, `AccionPendiente`, `simplificar`, `texto()`.
- Produces (todas reciben `zonas: () -> Zonas` perezoso, porque `leerCarpetasUsuario` es suspend, y un `Ejecutor`):
  - `HerramientaEscanear` `escanear_archivos`, param opcional `carpeta`; `aviso` = «Revisando tus archivos.»; escaneo en
    `Dispatchers.IO`; `Confirmar(AccionPendiente(resumen = tarjetaEscaneo, lectura = lecturaEscaneo, ejecutar = {
    ejecutor.ejecutar(pasosLimpieza(e), "limpieza")` → «Listo: mandé N a la papelera.» + saltados })`; sin hallazgos →
    `Ok("Todo limpio.")`; carpeta desconocida → `Error("No encontré la carpeta X.")`.
    Atajo (sobre `simplificar`): `^(?:revisa|escanea|analiza|limpia)(?: mis| los)? (?:archivos|carpetas)$`,
    `^(?:busca|encuentra)(?: los| mis)? (?:archivos )?(?:repetidos|basura)$` → sin carpeta;
    `^limpia (?:la carpeta (?:de )?|mis |mi )?(.+)$` → `carpeta`.
  - `HerramientaOrganizar` `organizar_carpeta`, param `carpeta`. Atajo `^(?:organiza|ordena)(?: la carpeta(?: de)?|
    mis| mi)? (.+)$`.
  - `HerramientaMover` `mover_archivo`, params `nombre`, `destino`, opcional `desde` (carpeta dicha donde buscar).
  - `HerramientaRenombrar` `renombrar_archivo`, params `nombre`, `nuevo`, opcional `desde`; conserva la extensión si
    `nuevo` no trae una.
  - Varios candidatos (mover/renombrar): `Ok("Encontré 3: 1) a, 2) b, 3) c. ¿Cuál?")` y guardan la elección pendiente
    (una por herramienta, se borra al usarse o con un pedido nuevo). Atajo de elección, solo con elección pendiente:
    `^(?:el |la )?(?:numero )?(1|2|3|uno|dos|tres|primero|segundo|tercero|primera|segunda|tercera)$` → `{"eleccion":
    "n"}`.
  - `HerramientaCrearCarpeta` `crear_carpeta`, params `nombre`, opcional `en` (por defecto Documentos);
    `HerramientaCrearArchivo` `crear_archivo`, params `nombre`, `contenido`, opcional `en`; sin extensión → `.txt`;
    existente → `Error("Ya existe X.")`; ambas con `Confirmar` corto («¿Creo la carpeta Facturas en Documentos?»).
  - `HerramientaDeshacer` `deshacer` (sin confirmación). Atajo `^(?:deshaz|deshacer|deshazlo)(?: eso| lo ultimo| la
    ultima)?$`.
  - Nombres de archivos en los textos que van al modelo: resultados `Ok` normales (no externos); los nombres no se
    leen como órdenes porque nada de esto vuelve a pasar por el modelo salvo la elección.

- [ ] **Step 1: Tests** (con `TemporaryFolder`, `Zonas` de prueba y papelera falsa): `atajosDeEscanear` (incluye que
  «busca trucos de minecraft» **no** coincide), `escanearPideConfirmacionYLimpia` (ejecutar la acción → archivos en la
  papelera falsa, lectura con cifras), `escanearTodoLimpio`, `limpiaDescargasSoloEsa`, `organizarConfirmaYDeshace`,
  `moverConVariosPreguntaCualYLaEleccionSirve` («el segundo»), `eleccionSinPendienteNoEsAtajo`,
  `renombrarConservaExtension`, `crearArchivoNoSobrescribe`, `crearCarpetaEnDocumentosPorDefecto`,
  `deshacerSinNada`, `herramientasDeCarpetasVanAntesDeBuscarYPantalla` (si la lista vive en una función probable; si no,
  verificado en la prueba de humo y anotado).
- [ ] **Step 2:** `./gradlew -q :pc:test --tests '*CarpetasTest*'` → FAIL.
- [ ] **Step 3:** Implementar herramientas, conexión en `Main.kt`, `Rutas`, tarjeta desplazable y LEEME.
- [ ] **Step 4:** `./gradlew -q :nucleo:test :pc:test` → verde (contar con el comando de siempre).
- [ ] **Step 5: Humo:** `(Xvfb :99 -screen 0 1366x768x24 &) ; DISPLAY=:99 timeout 50 dbus-run-session -- ./gradlew :pc:run -q`
  → sale por `timeout` (124) sin excepciones.
- [ ] **Step 6:** Commit «PC: herramientas de archivos (escanear, limpiar, organizar, mover, renombrar, crear, deshacer)»
  y push a `claude/jarvis-movil` y `main`.

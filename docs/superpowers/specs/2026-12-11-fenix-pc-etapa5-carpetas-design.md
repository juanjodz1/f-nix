# Fénix PC · Etapa 5 (archivos y carpetas) — diseño

## Por qué

Juan quiere que Fénix ponga orden en sus archivos sin que él tenga que revisar carpeta por carpeta. En sus palabras:
«que pudiera escanear mis archivos, ver los repetidos y los que son basura y borrarlos, también organizarlos en
carpetas y crear carpetas y archivos en general». Amplía el punto 5 del spec general
(`2026-12-09-fenix-pc-design.md`: mover, renombrar, organizar por tipo; siempre plan → «sí» → hacer → deshacer;
borrar = papelera; nunca fuera de `~` ni ocultas), que sigue valiendo entero.

## Objetivos

1. **Escanear y limpiar**: encontrar repetidos y basura, decir cuántos y cuánto ocupan, y con el «sí» mandarlos a la
   papelera.
2. **Organizar** una carpeta en subcarpetas por tipo; **mover** y **renombrar** archivos o carpetas.
3. **Crear** carpetas y archivos de texto («crea un archivo lista.txt en Documentos con leche, pan y huevos»).
4. **Deshacer** la última operación («deshaz», «deshaz eso»), también después de reiniciar Fénix.

## No objetivos

- Abrir archivos o carpetas, buscar archivos por contenido, editar archivos ya existentes, comprimir, sincronizar.
- Borrar de verdad (vaciar la papelera). Siempre se puede recuperar desde la papelera de GNOME.
- Deshacer más de una operación hacia atrás.

## Antiobjetivos (fallaría aunque «funcione»)

- Romper un programa, un proyecto o a Fénix mismo por borrar o mover algo de sus carpetas (p. ej. `~/f-nix`, sus
  modelos, la compilación de llama.cpp).
- Actuar sin que Juan haya visto qué va a pasar, o perder un archivo por un choque de nombres.
- Que el modelo invente rutas: el modelo solo entiende el pedido; qué es repetido, qué es basura y qué no se toca es
  código fijo.

## Enfoques

1. **Todo dentro de Fénix (elegido por Juan).** Kotlin recorre las carpetas, compara contenido, manda a la papelera
   con `gio trash` y guarda un registro para deshacer. Nada que instalar; todo probable con tests aquí.
2. Programa externo para repetidos (`rmlint`/`fdupes`) y Fénix lee su salida: muy probado, pero hay que instalarlo,
   su salida cambia entre versiones y el resto (basura, organizar, crear, deshacer) igual es código propio.
3. El modelo decide libremente qué mover o borrar: descartado; un modelo de 7B se equivoca con rutas y nombres.

## Diseño

### Zonas

- **Zona de escaneo** (repetidos y basura): las carpetas de usuario de GNOME — Escritorio, Descargas, Documentos,
  Imágenes, Música, Vídeos — leídas con sus nombres reales (`xdg-user-dir DESKTOP|DOWNLOAD|DOCUMENTS|PICTURES|MUSIC|
  VIDEOS`; si falta alguna, se omite; si una apunta a `~` mismo, se omite).
- **Zona de trabajo** (mover, renombrar, crear, organizar): cualquier ruta dentro de `~`.
- **Siempre fuera**, en las dos: lo que está fuera de `~` (después de resolver `..` y enlaces), `~` misma como
  objetivo, cualquier componente oculto (empieza con `.`), y las **carpetas protegidas**: toda carpeta que contenga
  `.git`, y todo lo que haya dentro de ella. **Tampoco se mueve, renombra ni manda a la papelera una carpeta que
  tenga una protegida en algún nivel debajo** (p. ej. mover `~/Proyectos` si adentro está un repo). Los enlaces
  simbólicos no se siguen ni se mueven. *(Comprobado: `~/f-nix` y la compilación de llama.cpp están bajo `.git`; los
  modelos y datos de Fénix viven en `~/.local/share/fenix`, oculta.)*

### Repetidos

- Mismo contenido, no mismo nombre. Se agrupan por tamaño (archivos ≥ 1 byte), luego por un resumen de los primeros
  64 KB, y se confirma con SHA-256 del archivo entero.
- De cada grupo se **queda una** copia: primero la de la carpeta preferida (Documentos > Imágenes = Música = Vídeos >
  Escritorio > Descargas), luego el nombre sin marca de copia (`(1)`, ` - copia`, `copy`), luego la más antigua. Las
  demás van al plan como «repetido de <ruta que se queda>».

### Basura (lista acordada con Juan)

- Descargas a medias: `.part`, `.crdownload`, `.download`, `.partial`.
- Archivos vacíos (0 bytes) y carpetas vacías (sin nada adentro, ni oculto).
- Temporales: `.tmp`, `.temp`, nombres que terminan en `~`.
- `.zip`/`.rar`/`.7z`/`.tar.*` que **ya se descomprimieron**: hay al lado una carpeta con el mismo nombre base.
- Instaladores (`.exe`, `.msi`, `.AppImage`, `.deb`, `.rpm`, `.pkg.tar.zst`) en Descargas con más de 30 días.
  *(Llamada mía: Juan aceptó «instaladores ya usados»; 30 días es la forma de saber que ya pasó su uso.)*
- **Capturas viejas** (pedidas por Juan): en la carpeta de capturas de GNOME (`Imágenes/Capturas de pantalla` o
  `Imágenes/Screenshots`), más de **30 días** desde la última modificación. *(30 días: propuesta mía, Juan no la
  objetó.)*

### Cómo se habla y se confirma

- Toda operación que cambia algo pasa por el `Confirmar` que ya existe: `AccionPendiente(resumen, lectura, ejecutar)`.
  `lectura` es corta para la voz; `resumen` va en la tarjeta del globo con el detalle (hasta ~15 líneas y «…y N más»).
- **Escanear** («revisa mis archivos», «busca repetidos», «limpia mis descargas»): avisa «Revisando tus archivos…»,
  corre en segundo plano y responde, p. ej., lectura «Encontré 14 repetidos y 31 de basura, 2,3 GB. ¿Los mando a la
  papelera?»; la tarjeta lista grupos y tamaños. Sin nada → «Todo limpio.». Una carpeta concreta se puede pedir
  («limpia Descargas», o cualquier carpeta no oculta ni protegida dentro de `~`) y entonces se escanea solo esa, con
  las mismas reglas (la de instaladores solo aplica en Descargas).
- *«Segundo plano» (llamada mía):* el escaneo corre fuera del hilo de la ventana y de la voz, pero el turno sigue
  abierto hasta que termina: antes de empezar se dice «Revisando tus archivos…» (un evento de aviso nuevo en el
  turno) y al acabar se responde y se pide el «sí» como siempre. No hay resultados que lleguen solos más tarde.
- **Organizar** «organiza Descargas»: solo los archivos sueltos de esa carpeta (no entra en subcarpetas) van a
  subcarpetas por tipo: Imágenes, Documentos, Vídeos, Música, Comprimidos, Instaladores, Otros (las que hagan falta).
  Plan en la tarjeta («37 archivos: 20 → Imágenes, …»).
- **Mover / renombrar** («mueve el pdf del icetex a Documentos», «cambia el nombre de foto1 a playa»): el archivo se
  busca por nombre dicho, comparando sin tildes, mayúsculas, signos ni extensión, dentro de la zona de escaneo y,
  si Juan nombra una carpeta en la frase («la foto de Proyectos»), también en esa. La carpeta destino («a Facturas»)
  se busca igual, solo entre carpetas que existen (en la zona de escaneo y las de primer nivel de `~`); «Documentos»,
  «Descargas», etc. son las de usuario. Si el destino no existe, se ofrece crearlo en el mismo plan. Uno → plan y confirmación. Varios → «Encontré 3: 1) …, 2) …, 3) … ¿Cuál?» (y el número
  elige). Ninguno → lo dice. Al renombrar se conserva la extensión si Juan no dice otra.
- **Crear** carpeta o archivo de texto: con confirmación corta («¿Creo la carpeta Facturas en Documentos?»). Nunca
  sobrescribe: si existe, lo dice.
- **Deshacer**: «Deshice: volvieron 45 archivos a su sitio.» Si no hay nada que deshacer, lo dice.

### Choques y seguridad al hacer

- Nunca sobrescribe. Si el destino existe, se usa `nombre (2).ext`, `(3)`, … y la tarjeta lo muestra.
- Justo antes de cada paso se revisa que el origen siga igual (existe, mismo tamaño y fecha). En los repetidos, también
  la copia que se queda: si ya no está o cambió, ese grupo entero se salta. Si cambió, ese paso se
  salta y se cuenta al final («3 no los toqué porque cambiaron»).
- Papelera con `gio trash <ruta>`; si `gio` falla, ese archivo no se toca y se cuenta.

### Deshacer

- Cada operación confirmada escribe un registro en `~/.local/share/fenix/ultima-operacion.json` (reemplaza al anterior)
  con sus pasos: movido A→B, creado X, a la papelera X.
- Deshacer recorre los pasos al revés: mueve B→A (si A está libre), borra lo creado solo si sigue vacío (carpeta) o
  sin cambios (archivo), y saca de la papelera buscando en `~/.local/share/Trash/info/*.trashinfo` la entrada con
  `Path` igual al original y fecha posterior al inicio de la operación, devolviendo el archivo de `Trash/files`.
  Lo que no se pueda devolver se cuenta y se nombra.

### Herramientas (nombres orientativos)

`escanear_archivos`, `organizar_carpeta`, `mover_archivo`, `renombrar_archivo`, `crear_carpeta`, `crear_archivo`,
`deshacer`. Con atajos deterministas para las frases claras («revisa mis archivos», «organiza X», «deshaz»), antes que
`ver_pantalla` en la lista (el modo pantalla se traga cualquier texto).

## Restricciones

- Las del spec general (CachyOS/GNOME/Wayland, fish, JDK 21; nada analiza `ls`).
- Nada sale a internet. Nada fuera de `~`.
- El escaneo no debe congelar la voz ni la ventana: segundo plano, y con un tope (p. ej. 200 000 archivos o 2 min:
  si se pasa, contesta con lo encontrado hasta ahí y lo dice).
- Tests: reglas de basura, repetidos y cuál se queda, zonas y protegidas, choques, plan, registro y deshacer — sobre
  carpetas temporales. En el PC de Juan se prueba con una lista corta al cierre.

## A cargo del constructor

Mapeo exacto de extensiones a tipos; frases de los atajos; texto exacto de la tarjeta; formato del JSON; cómo se elige
«cuál» cuando hay varios candidatos (estado entre turnos); en qué archivos de `pc/` vive cada parte.

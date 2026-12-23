# «Mi panel» en el teléfono — diseño y plan

> Para agentes: ejecutar con superpowers:subagent-driven-development o executing-plans. Pruebas primero en cada paso.

**Pedido de Juan (23/12/2026, textual en lo esencial):** pantalla «Mi panel» en la app Android con lo de hoy (resumen,
decisiones, avisos, publicaciones de la semana, proyectos e ideas); datos del borrador de Gmail con asunto exacto
`FENIX-PANEL` (marcas FECHA, PANEL, PARA LEER, DATOS), leído por IMAP solo lectura, sin marcarlo, cambiarlo ni enviarlo;
reutilizar la lógica de `pc/.../panel` (lo común a `:nucleo` si no toca archivos protegidos); por voz «¿qué tengo hoy?»
lee PARA LEER y «abre mi panel» abre la pantalla; última copia sin internet con su fecha y aviso si no es de hoy; botón
«Abrir panel completo» → `https://claude.ai/artifact/` + identificador de PANEL, en el navegador o la app de Claude, sin
WebView; sin agentes por voz en el teléfono; blanco y negro, sin imágenes, elegante, organizado, textos fáciles; apagado
por defecto, se activa en Ajustes con correo y contraseña de aplicación de Google, cifrada con Android Keystore, excluida
de las copias de seguridad y nunca en registros. Mismo `applicationId`, versión nueva. Nada real en el repo (es público).

## Enfoque (un solo camino razonable)
- `:nucleo` (JVM puro, sin tocar Gradle): `panel/Panel.kt` con `Panel`, `leerPanel`, `enlaceDe` movidos desde `pc`
  (el PC los importa) y un lector nuevo de DATOS. Los atajos de voz «abre mi panel» / «¿qué tengo hoy?» también, para
  que PC y teléfono entiendan lo mismo; «pregúntale a …» se queda solo en el PC.
- `:app`: lector IMAP con angus-mail (el mismo que usa el PC), cifrado con Android Keystore, copia local, pantalla Compose,
  herramienta de voz y sección de Ajustes. No se usa WebView.

## Decisiones tomadas (Ruling)
- `CLAUDE.md` protege Gradle para las automejoras de Fénix. Subir la versión exige tocar `app/build.gradle.kts`, así que
  se toca solo ese archivo, lo mínimo: versión, `libs.angus.mail`, pruebas (greenmail, compose ui-test) y nada más. No se
  tocan `gradle/`, `nucleo/build.gradle.kts` ni `pc/build.gradle.kts`.
- DATOS no tiene formato fijo («toma como modelo el borrador anterior»): el lector es tolerante. Una línea sin guion que
  termina en «:» abre una sección; «Clave: texto» en una línea es un campo (p. ej. «Resumen: …»); las líneas con «- » son
  elementos. La sección se reconoce por palabras (decisi → Decisiones, aviso/alerta → Avisos, publicaci → Publicaciones,
  proyecto → Proyectos, idea → Ideas, fall/fuente → Fuentes que fallaron); una desconocida se muestra con su propio
  título. Si DATOS no se puede leer, la pantalla muestra PARA LEER y el botón.
- Correo y contraseña van juntos en un archivo de preferencias propio, cifrados con una clave AES-256-GCM de Android
  Keystore; ese archivo y la copia del panel se excluyen de las copias (`dataExtractionRules` y `fullBackupContent`).
- El panel se lee al abrir la pantalla, al tocar «Actualizar» y al preguntar por voz. Sin tareas en segundo plano.
- La APK sale sin firmar: la firma de Juan solo está en su PC (`publicar/firmar-apk.fish`).

## Global Constraints
- Español; textos visibles y hablados en los cuatro idiomas de la app (seguir cómo lo hace hoy la app).
- Ningún correo, clave, identificador del panel ni dato real en código, pruebas, capturas o commits.
- IMAP: `READ_ONLY`, `mail.imaps.peek=true`, nunca `setFlag`, `saveChanges`, `appendMessages` ni SMTP.
- `applicationId` `com.fenixasistente.app`; `versionCode` 4, `versionName` "1.2.0".
- Sin `Log.*` con el correo, la contraseña ni el texto del panel.
- Resultados de voz con el texto del panel → `ajeno = true`.
- Suites: `./gradlew --offline :nucleo:test :pc:test` y `./gradlew :app:testDebugUnitTest` en verde.

## Review Focus
1. Contraseña: ni en disco sin cifrar, ni en copias, ni en registros, ni en el texto de un error.
2. El borrador nunca se marca, cambia ni envía (prueba con GreenMail: flags iguales antes y después).
3. Sin internet o con la contraseña rechazada: se muestra la última copia con su fecha y un aviso claro.
4. Un PANEL con caracteres raros o un enlace completo no produce un enlace a otro sitio (`enlaceDe`).
5. Función apagada: ni la pantalla ni la voz intentan conectarse; dicen cómo activarla.

---

### Task 1: Lo común en `:nucleo`
Files: crear `nucleo/.../app/panel/Panel.kt`, `nucleo/.../app/panel/DatosPanel.kt`, `nucleo/.../app/panel/AtajosPanel.kt`
y sus pruebas; modificar `pc/.../panel/Panel.kt`, `HerramientaPanel.kt`, `PanelTest.kt` para importar.
- `data class Panel(fecha: LocalDate, enlace: String?, leer: String, datos: String)`, `leerPanel(texto): Panel?`,
  `enlaceDe(id): String?` — movidos tal cual (las pruebas del PC siguen pasando).
- `enum class TipoSeccion { DECISIONES, AVISOS, PUBLICACIONES, PROYECTOS, IDEAS, FALLOS, OTRA }`,
  `data class Seccion(titulo: String, tipo: TipoSeccion, elementos: List<String>)`,
  `data class DatosPanel(resumen: String?, secciones: List<Seccion>)`, `fun leerDatos(datos: String): DatosPanel`.
  Pruebas: un texto inventado con las seis secciones; líneas partidas por Gmail (continuación sin guion se une al
  elemento anterior); sección desconocida → OTRA con su título; texto vacío → sin secciones.
- `fun atajoPanelBasico(texto: String, idioma: Idioma): String?` → "abrir" | "hoy" | null, con las expresiones ABRIR/HOY
  del PC (cuatro idiomas). El PC la usa; PREGUNTA sigue en el PC.
- `CopiaPanel` (permisos POSIX) y el lector IMAP del PC se quedan en `pc`.

### Task 2: Teléfono — datos, cifrado y voz
Files (en `app/src/main/java/com/fenixasistente/app/panel/`): `BuzonPanelImap.kt`, `CuentaPanel.kt` (Keystore),
`CopiaPanelMovil.kt`, `RepositorioPanel.kt`, `HerramientaPanelMovil.kt`; `res/xml/reglas_copia.xml`,
`res/xml/copia_completa.xml`; `AndroidManifest.xml`; `app/build.gradle.kts`; `FenixApp.kt`.
- `interface Cifrador { cifrar(ByteArray): ByteArray; descifrar(ByteArray): ByteArray }`; `CifradorKeystore`
  (AES/GCM/NoPadding, alias propio, IV junto al texto); en pruebas, uno falso.
- `CuentaPanel(prefs, cifrador)`: `guardar(correo, clave)`, `leer(): Cuenta?`, `borrar()`, `activa: Boolean`. Prueba:
  lo guardado en prefs no contiene el correo ni la clave en claro.
- `BuzonPanelImap` igual que el del PC (borradores por `\Drafts` o nombre, asunto exacto, texto plano, solo lectura).
  Prueba GreenMail: lee el borrador; los flags no cambian; contraseña mala → `ClaveRechazada`.
- `RepositorioPanel.actualizar(): EstadoPanel` → `Hoy(panel)`, `Viejo(panel, motivo)`, `SinCuenta`, `Nada(motivo)`.
  Guarda la copia en `filesDir/panel/panel.txt` solo si `leerPanel` la acepta.
- `HerramientaPanelMovil`: «¿qué tengo hoy?» lee `leer` (+ «Ojo, esto es del d/m.» si no es de hoy); «abre mi panel»
  pide a la interfaz abrir la pantalla (un `StateFlow`/canal que MainActivity observa). Apagada → dice que se activa en
  Ajustes. Sin «pregúntale a …».
- Manifest: `android:dataExtractionRules` y `android:fullBackupContent` excluyendo el archivo de preferencias del panel
  y `files/panel/`.
- Versión 4 / "1.2.0".

### Task 3: Teléfono — pantalla y Ajustes
Files: `app/.../ui/PantallaPanel.kt`, `PantallaAjustes.kt` (sección «Mi panel»), `MainActivity.kt`; prueba de captura.
- Blanco y negro: fondo blanco, texto negro, grises solo para lo secundario, líneas finas; sin imágenes ni iconos de
  color; tipografía con jerarquía clara. Arriba: «Mi panel», la fecha («martes 23 de diciembre») y, si no es de hoy, un
  aviso en recuadro negro. Luego Resumen, Decisiones, Avisos, Publicaciones, Proyectos, Ideas. Botones «Actualizar» y
  «Abrir panel completo» (`Intent.ACTION_VIEW`; sin app que lo abra → mensaje).
- Ajustes: interruptor «Mi panel», campo correo, campo contraseña de aplicación (oculta), «Guardar», «Quitar».
  Explicación corta de dónde se crea la contraseña de aplicación. Nunca se muestra la contraseña guardada.
- Captura con datos inventados (Robolectric con gráficos nativos + compose ui-test `captureToImage`) guardada fuera del
  repo, para mandársela a Juan.

### Final
- `./gradlew :app:assembleRelease` → APK sin firmar; comprobar con `apksigner` y `aapt2 dump badging` el paquete y la
  versión; firmar una copia con una clave de prueba solo para comprobar que la APK es válida (no se entrega).
- LEEME/README: cómo activar «Mi panel» y cómo firmar e instalar.

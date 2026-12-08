# «Oye Jarvis» — diseño

Fecha: 2026-12-08 · Para: Juan · Estado: listo para aprobar
Amplía el diseño `docs/2026-12-08-jarvis-movil-design.md` (que dejaba «Hey Jarvis» para la v2). Ver también el plan `docs/superpowers/plans/2026-12-08-jarvis-movil.md` y su registro en `.superpowers/sdd/2026-12-08-jarvis-movil/progress.md`.

## 1. Intención

Juan quiere usar Jarvis «como Siri»: **decir «Oye Jarvis» y que se active sin tocar el celular**. El caso principal, en sus palabras: el celular **en la mesa, con la pantalla apagada**.

- **Pantalla apagada (o bloqueada): solo voz.** Jarvis contesta por el altavoz y la pantalla sigue apagada. *(Elegido por Juan.)*
- **Pantalla encendida y desbloqueada:** aparece **una bolita azul animada estilo holograma** encima de lo que esté usando. *(Elegido por Juan; boceto aprobado: `entregas/boceto-bolita.html`.)*

Éxito: con el celular en la mesa y la pantalla apagada, Juan dice «Oye Jarvis, ¿qué hora es?» (o «Oye Jarvis» y, tras el tono, la pregunta) y Jarvis contesta en voz alta, sin internet.

## 2. Objetivos

1. Detectar la frase **«Oye Jarvis»** en español, **sin internet**, con la pantalla apagada, mientras el interruptor esté activo.
2. Tras detectarla: **tono corto** → escucha la pregunta → responde con el mismo Asistente, herramientas y modo conversación que ya existen.
3. Pantalla encendida y desbloqueada: **bolita** sobre otras apps, con los estados reposo / escuchando / pensando / hablando del boceto.
4. **Tocar la bolita** abre el chat completo de Jarvis (con la conversación que se acaba de tener). **Deslizarla hacia abajo** calla a Jarvis y la cierra. *(Propuesta aceptada por Juan.)*
5. Un **interruptor en Ajustes**, «Escuchar “Oye Jarvis”», para encenderlo y apagarlo.
6. Medir en el teléfono la **batería** y las **activaciones** para decidir después si limitarlo (p. ej., solo cargando).

## 3. No-objetivos

- Interfaz sobre la pantalla de bloqueo (Android no deja dibujar la bolita encima del bloqueo; con el celular bloqueado es solo voz).
- Arrancar solo al reiniciar el teléfono (Android 15/16 no deja empezar a usar el micrófono desde el arranque; ver §6).
- Reconocer **solo la voz de Juan** (cualquiera que diga «Oye Jarvis» lo activa).
- Elegir otra frase de activación, o entrenar un detector propio (enfoque B, ver §5).
- Ser el asistente predeterminado del sistema (botón de encendido): sigue en la v2.

## 4. Anti-objetivos (fallaría aunque «funcione»)

- **Que el audio de la frase de activación salga del celular.** El detector es 100 % local y nunca envía nada.
  - La **pregunta** que sigue se reconoce con el reconocedor de Android, igual que en la app: pide trabajar sin conexión, pero **se permite** que use internet si Android lo decide. *(Elegido por Juan, opción B.)*
- **Que se active solo a menudo** (con la TV, conversaciones): objetivo **menos de 1 falsa activación por hora** de conversación normal cerca. *(Decisión del diseñador.)*
- **Que gaste mucha batería**: objetivo **< 1 % por hora** con el celular en una mesa en silencio, y **< 3 % por hora** con ruido constante (TV). *(Decisión del diseñador; se mide, no bloquea.)*
- Que la bolita estorbe: nunca roba el teclado ni los toques fuera de ella, y desaparece sola.
- Que deje el micrófono «tomado» y otras apps (llamadas, notas de voz, la cámara grabando) no puedan usarlo.
- Que una acción irreversible se haga sin la confirmación por voz que ya existe.

## 5. Enfoques considerados

| Enfoque | Ventajas | Contras |
|---|---|---|
| **A. Vosk (Kaldi) con el modelo pequeño en español, limitado a la frase** ✅ | Libre (Apache 2.0), sin internet, entiende «Oye Jarvis» en español sin entrenar nada; modelo ~40 MB | Gasta más CPU que un detector especializado; puede confundir frases parecidas («oye, Javier») → umbral ajustable |
| B. openWakeWord | Muy ligero, mejor rechazo de falsas alarmas | Solo trae «Hey Jarvis» en inglés; «Oye Jarvis» exige entrenar con miles de muestras sintéticas |
| C. Reconocedor de Google en bucle | Ya está | Mucha batería, pita en cada ciclo, no está hecho para esto |
| D. Picovoice Porcupine | Excelente detector | Exige clave de cuenta; el diseño general prohíbe claves y servicios externos |

**Elegido: A**, por decisión de Juan. El detector va detrás de una interfaz para poder cambiarlo por B más adelante sin tocar lo demás.

## 6. Restricciones de Android 16 que mandan en el diseño

- Escuchar con la pantalla apagada exige un **servicio en primer plano de tipo micrófono** con **notificación fija**.
- Ese servicio **solo puede empezar mientras la app está a la vista** (el interruptor de Ajustes, o un toque en una notificación). No puede empezar al arrancar el teléfono.
- **Mostrar la bolita** sobre otras apps exige el permiso «Mostrar sobre otras apps» (`SYSTEM_ALERT_WINDOW`), que Juan concede una vez en la pantalla de ajustes de Android. Ese permiso también deja **abrir apps desde segundo plano** (p. ej., «abre WhatsApp» dicho con la app cerrada).
- Android 13+: permiso de **notificaciones** para ver la notificación fija.
- Motorola puede matar servicios para ahorrar batería: el README indica cómo poner Jarvis en «Batería: sin restricciones».

## 7. Cómo funciona (lo decidido)

### 7.1 Escucha permanente

- **Servicio** `ServicioEscucha` (primer plano, tipo micrófono). Notificación fija: «Jarvis escucha “Oye Jarvis”», con acción **Detener**.
- Lee el micrófono a 16 kHz mono.
- **Puerta de sonido**: mide el volumen de cada trozo de ~30 ms; el detector Vosk solo procesa audio cuando hay sonido por encima del ruido de fondo (se abre un momento antes y se mantiene ~1,5 s después). Con la mesa en silencio casi no trabaja.
- **Detector**: Vosk con el modelo pequeño en español y una **gramática cerrada**: solo «oye jarvis» y «[unk]» (cualquier otra cosa). Se acepta la activación si el resultado es «oye jarvis» y la confianza supera un umbral.
- **Sensibilidad** en Ajustes (baja / media / alta) = umbral de confianza.
- Interfaz `DetectorFrase` (empezar, parar, avisar de detecciones) para poder cambiar Vosk por otro detector.

### 7.2 Al detectar «Oye Jarvis»

1. **Suelta el micrófono** (para el detector) y suena un **tono corto**.
2. Empieza a **cargar el modelo de lenguaje** en paralelo si no está cargado.
3. **Escucha la pregunta** con el reconocedor que ya usa la app (`OidoAndroid`: prefiere sin conexión, puede usar la red).
4. Responde con el **mismo Asistente** (herramientas, atajos, confirmación por voz, modo conversación de N segundos).
5. Al terminar la conversación, **vuelve a escuchar «Oye Jarvis»**.

Si Juan dice todo seguido («Oye Jarvis, ¿qué hora es?»), lo que diga tras el tono se toma como la pregunta. *(Decisión del diseñador: no intentar recortar la pregunta del mismo audio del detector en v1; Juan hace una pausa natural.)*

### 7.3 Una sola conversación compartida

- La lógica de conversación que hoy vive en `ChatViewModel` (escuchar → responder → hablar → confirmar → modo conversación) pasa a una pieza propia (`Conversador`) que vive en `JarvisApp`, **una sola instancia**.
- La pantalla de chat y el servicio usan la misma. Así, al tocar la bolita, el chat muestra lo que se acaba de hablar. *(Decisión del diseñador.)*
- Mientras haya una conversación en curso (desde la app o por «Oye Jarvis»), el detector está **parado**. Nunca hay dos cosas usando el micrófono a la vez.
- Si la app está abierta y Juan toca el micrófono, el detector se para hasta que termine esa conversación.

### 7.4 Llamadas, silencio y «No molestar» *(propuesta aceptada por Juan)*

- **Durante una llamada** (o videollamada / nota de voz que use el micrófono en modo comunicación) el detector **no escucha**. Se detecta con el modo de audio del sistema; vuelve a escuchar al colgar.
- **En silencio o «No molestar» sí contesta**: si Juan dice «Oye Jarvis», quiere respuesta.
- **Volumen multimedia en 0**: en vez de hablar, **vibra** para avisar. La respuesta queda en el chat.
- No hay opción en Ajustes para esto en v1.

### 7.5 Pantalla apagada o bloqueada

- Solo voz: tono, pregunta, respuesta, confirmaciones por voz.
- Las herramientas que necesitan pantalla (abrir apps, cámara) responden «Desbloquea el celular para abrir ‹app›.» sin intentar abrir nada.

### 7.6 La bolita (pantalla encendida y desbloqueada)

- **Aspecto: el del boceto aprobado**, dibujado en Compose (Canvas):
  - anillos partidos que giran en sentidos distintos;
  - fragmentos y chispas;
  - marcas de escala en el borde;
  - núcleo en espiral;
  - azules/cian (acento `#5cc8d0`), con resplandor.
- **Estados**: reposo, escuchando (respira), pensando (gira rápido), hablando (se expande con la voz).
- **Etiqueta** debajo: «escuchando…», «pensando…», «hablando…».
- **Ubicación**: ~96 dp (unos 2,5 cm), abajo al centro, con un fondo oscuro circular para verse sobre fondos claros.
- **Toques**: no toma el teclado ni toques fuera de ella.
  - Tocarla abre el chat.
  - Deslizarla hacia abajo calla a Jarvis, cierra la bolita y vuelve a escuchar «Oye Jarvis».
- Durante una **confirmación**, la bolita muestra debajo el resumen («¿Borro la nota 2…?»). Se confirma por voz como siempre; los botones siguen solo en el chat. *(Decisión del diseñador.)*
- **Desaparece** ~4 s después de terminar la conversación.
- Si la app de Jarvis ya está a la vista, no sale la bolita: la conversación se ve en el chat. *(Decisión del diseñador.)*
- Solo anima mientras está visible.
- Sin el permiso «Mostrar sobre otras apps»: no hay bolita y todo funciona solo por voz. Ajustes avisa del permiso que falta.

### 7.7 Modelo de Vosk

- **Modelo**: `vosk-model-small-es-0.42` (~39 MB, Apache 2.0).
- **Descarga**: desde Ajustes, como el modelo de lenguaje («Descargar detector “Oye Jarvis”»), con progreso, comprobación SHA-256 y descompresión en `filesDir/vosk`. No va dentro del APK. *(Decisión del diseñador: mantiene el APK pequeño y sigue el patrón que ya existe.)*
- También se puede **importar** el zip desde un archivo, igual que el modelo de lenguaje.
- Biblioteca: `com.alphacephei:vosk-android` (Maven Central).

### 7.8 Ajustes

Sección nueva «Oye Jarvis»:

- **Estado del modelo del detector**: descargar, importar o borrar.
- **Interruptor «Escuchar “Oye Jarvis”»**. Al activarlo, pide los permisos que falten (micrófono, notificaciones) y arranca el servicio.
- **Permiso «Mostrar sobre otras apps»**: estado y botón que abre la pantalla de Android para concederlo.
- **Sensibilidad**: baja / media / alta.
- **Contadores de hoy**: activaciones, y cuántas se cancelaron sin pregunta (aproximación de falsas activaciones). Sirven para medir.

### 7.9 Tras reiniciar el teléfono

- Si el interruptor estaba activo, un receptor de arranque publica una notificación: «Toca para que Jarvis vuelva a escuchar “Oye Jarvis”».
- Al tocarla se abre la app, que arranca el servicio.
- Lo mismo si el servicio murió sin que Juan lo apagara (p. ej., tras instalar una versión nueva con `adb`, o si Motorola lo cerró). *(Decisión del diseñador.)*

## 8. Riesgos que el constructor debe resolver primero (con una prueba rápida)

1. **¿«jarvis» está en el vocabulario del modelo pequeño en español?** Con gramática cerrada, Vosk descarta las palabras que no conoce.
   - Comprobarlo en la lista de palabras del modelo.
   - Si falta, buscar una secuencia de palabras del vocabulario que suene igual (p. ej., «yarvis», «jar vis») y validarla con audio real.
   - Si no se encuentra ninguna que funcione, avisar antes de seguir: podría cambiar la frase o el enfoque.
2. **¿El reconocedor de Android funciona desde el servicio con la pantalla apagada?**
   - Si se niega o no oye, la pregunta se escucha con **Vosk en modo dictado libre**, con el mismo modelo pequeño. Es peor calidad, pero funciona sin pantalla. Este respaldo es solo para ese fallo, no por privacidad: Juan aceptó que la pregunta pueda usar la red.
   - Medirlo antes de construir lo demás.
3. **Consumo**: medir con la mesa en silencio y con TV durante al menos una hora cada uno (lo hace Juan con las estadísticas de batería de Android).

Desde el contenedor de desarrollo no se puede descargar el modelo de Vosk: el host está bloqueado por la red. Para comprobar el vocabulario y probar en el PC hay que pedir a Juan que permita ese host.

## 9. Lo que queda al constructor

- Nombres de clases y archivos, y la refactorización exacta de `ChatViewModel` → `Conversador` (manteniendo las pruebas que existen).
- Detalles de la puerta de sonido (umbral, cómo se calcula el ruido de fondo) y de la gramática.
- Cómo alojar Compose en la ventana flotante (dueño del ciclo de vida, etc.).
- El tono (ToneGenerator u otro sonido breve).
- Las pruebas en el PC (lógica de la puerta de sonido, aceptación por umbral, reglas de pantalla, que el detector se pare durante una conversación) y en el teléfono (README).

## 10. Orden respecto al plan actual

Esto va **ahora**, como bloque propio, antes de las tareas 8–11 del plan (recordatorios, contactos, internet, widget). *(Decisión del diseñador, porque es lo que Juan pidió a continuación.)* Las tareas 8–11 siguen igual después.

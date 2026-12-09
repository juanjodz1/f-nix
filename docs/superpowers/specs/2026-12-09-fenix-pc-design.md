# Fénix para PC — diseño

Fecha: 2026-12-09 · Estado: listo para aprobación de Juan

## Intención

Juan quiere en su computador el mismo asistente que ya usa en el celular: Fénix, elegante, "casi como la app del
celular", que viva siempre a mano y le ahorre trabajo con el PC: volumen, abrir apps, controlar la música, preguntar por
lo que hay en pantalla, buscar en Firefox, organizar carpetas, llamar y mandar SMS a través del celular, manejar Gmail y
poner canciones en Spotify. Igual que en el celular, todo lo que piensa Fénix corre en el propio PC.

## El PC de Juan (restricciones fijas)

- CachyOS (Arch), GNOME sobre Wayland, shell fish. JDK 21. Su `ls` es un alias con colores: ningún script analiza `ls`.
- GTX 1070 (8 GB de VRAM, CUDA, arquitectura Pascal), 16 GB de RAM, 6 núcleos.
- `kdeconnect-cli` instalado y emparejado con su Motorola Edge 50 Fusion (Android 16).
- Firefox como navegador. Spotify Premium. Correo en Gmail.

## Objetivos

1. Una bolita de fuego flotante en una esquina, siempre encima, visible en todos los escritorios, que se puede
   arrastrar; un clic abre un globo con la conversación (chat escrito y, desde la etapa 2, voz).
2. Las capacidades de la lista de etapas, cada una usable por sí sola.
3. Compartir con la app del celular el código del núcleo (decisión del modelo, herramientas, conversación, memoria)
   para no mantener dos Fénix distintos. Los datos (lo que Fénix recuerda) se comparten recién en la etapa 9.

## No objetivos

- Windows o macOS. Solo Linux con GNOME (lo que Juan usa). No se bloquea a propósito, pero no se prueba.
- Una tienda o instalador público. Es para el PC de Juan; se ejecuta con `./gradlew run` o un paquete local.
- Navegar páginas por él (hacer clic, rellenar formularios). Firefox solo se abre con una búsqueda o una dirección.
- Cambiar el comportamiento de la app del celular. Al extraer el núcleo, la app Android debe quedar idéntica (mismos
  tests en verde).

## Anti-objetivos (fracaso aunque "funcione")

- Mandar a internet lo que dice Juan, sus correos o capturas de su pantalla para que otro lo piense. Las únicas salidas
  a internet son las que la orden pide: buscar en la web, clima/noticias, Gmail, Spotify.
- Enviar o borrar un correo, mover o quitar archivos, llamar o mandar un SMS sin que Juan haya confirmado lo que se va a
  hacer. Nada se borra de verdad: lo que se quita va a la papelera (correo y archivos).
- Guardar secretos (contraseña de aplicación de Gmail, tokens de Spotify) en archivos del repo, en texto plano o en el
  chat. Van al llavero de GNOME (Secret Service).
- Una ventana que estorba: la bolita no roba el foco al aparecer y el globo se cierra con un clic.

## Enfoques considerados

- **A — Núcleo compartido en Kotlin + app de escritorio en Compose Desktop (elegido por Juan).** Reusa el código y el
  aspecto del celular (Compose, la bolita de `OrbeCanvas`). Riesgo principal: ventanas flotantes en Wayland — resuelto
  con la prueba desechable `pruebas-pc/bolita-flotante` (ver abajo).
- B — Programa aparte en Python con GTK. Más bibliotecas de escritorio a mano, pero dos Fénix distintos que mantener y
  otro aspecto.
- C — Extensión de GNOME Shell. La integración más nativa, pero JavaScript, se rompe con cada versión de GNOME y no
  comparte nada con el celular.

Para la forma en pantalla Juan vio tres bocetos (`entregas/boceto-fenix-pc.html`) y eligió **C, bolita flotante en una
esquina**, con **B, barra tipo Spotlight**, como respaldo si C no fuera posible. La prueba confirmó que C es posible.

## Lo que ya probó la prueba desechable (en el PC de Juan)

- Compose Desktop corre por XWayland (XToolkit). Ahí funcionan: ventana sin bordes y transparente (bolita redonda),
  `alwaysOnTop` (incluso sobre pantalla completa), arrastre manual con la posición absoluta del puntero, globo como
  **segunda ventana** que se muestra/oculta (no se cambia el tamaño de una ventana sin bordes: Mutter no lo respetaba),
  y "todos los escritorios" enviando por X11 (JNA) `_NET_WM_STATE_STICKY` y `_NET_WM_DESKTOP = 0xFFFFFFFF`.
- Con OpenGL la JVM muere (SIGABRT) en su NVIDIA: se fuerza `-Dskiko.renderApi=SOFTWARE_FAST`.
- La prueba se borra cuando la etapa 1 tenga su propia bolita.

## Arquitectura

Tres módulos de Gradle en el mismo repo (`juanjodz1/f-nix`):

- `:nucleo` — Kotlin/JVM puro, sin Android. Se mueve aquí lo que hoy no depende de Android: `asistente/*`,
  `conversacion/Conversador`, `herramientas/Herramienta`, `Confirmacion`, `Calculadora`, la lógica de `Memoria`,
  `Notas`, `Red` y `Recordatorios` (cálculo de momentos), `llm/MotorLlm` (interfaz), `llm/Plantilla`, `voz/Frases`,
  `activacion/DetectorFrase`, `reporte/Reporte`. Lo que dependa de Android (Context, Room, AlarmManager) queda detrás de
  interfaces que cada plataforma implementa.
- `:app` — la app Android de siempre, ahora dependiendo de `:nucleo`. Paquete `com.fenixasistente.app` intacto.
  *(Decisión de Claude)* Los tests del código que se mueve se mueven con él a `:nucleo` (cambian rutas e imports, no
  lo que comprueban); la suma de tests de `:nucleo` + `:app` debe ser la de hoy o más, y todos en verde.
- `:pc` — Compose Desktop. Bolita, globo, ajustes y las herramientas propias del PC.

El modelo en el PC no va por JNI: `:pc` arranca `llama-server` (llama.cpp compilado con CUDA) como proceso hijo y le
habla por HTTP en `127.0.0.1`. Una implementación `MotorLlm` para PC traduce `generar(prompt, gramatica, maxTokens)` a
esa API (llama-server acepta gramáticas GBNF, así que la gramática de decisión del celular se reusa). Si llama-server se
cae, Fénix lo dice y lo vuelve a arrancar.

## Modelo

Un modelo con visión que quepa entero en 8 GB de VRAM, en español, cuantizado (Q4): candidato **Qwen2.5-VL-7B** (o el
sucesor Qwen3-VL-8B si llama.cpp lo soporta bien en Pascal). Uno solo para conversar y para ver la pantalla, para no
cargar dos. El constructor elige el definitivo midiendo en el PC de Juan: debe decidir la herramienta correcta en la
batería de pruebas del celular (`AsistenteIntegracionTest`) y responder en menos de ~3 s una orden simple.
*(Decisión de Claude)* Si ningún modelo con visión cumple, el respaldo es: modelo de texto para conversar y el de visión
cargado solo al preguntar por la pantalla (más lento esa vez, avisándolo en el globo). Se descarga la primera vez, con progreso
en el globo (como en el celular).

## Etapas (orden aprobado por Juan)

Cada etapa termina usable y probada en el PC de Juan antes de seguir.

1. **Base.** `:nucleo` extraído (Android sigue en verde), `:pc` con bolita + globo (chat escrito, historial),
   llama-server + modelo, y herramientas: **volumen** (PipeWire, `wpctl`), **abrir apps** (archivos `.desktop`
   instalados; se abre con `gtk-launch`), **controlar lo que suena** (MPRIS por D-Bus: pausar, seguir, anterior,
   "¿qué suena?"; sirve para Spotify, YouTube en Firefox, etc.). Atajos deterministas antes del modelo, como en el
   celular. Arranque automático con la sesión (opcional en ajustes).
   *(Decisión de Claude)* El PC también trae las herramientas del celular que salen casi gratis del núcleo:
   calculadora, memoria ("recuerda que…"), notas, clima y noticias. Los recordatorios suenan con una notificación de
   GNOME y la voz de Fénix, mientras Fénix esté corriendo (arranca con la sesión); un recordatorio vencido con el PC
   apagado se avisa al volver a abrir.
2. **Voz.** Frase "Fénix, despierta" con Vosk, igual que el celular (una sola palabra se dispara sola), reconocimiento con whisper.cpp (en la GPU), respuesta hablada
   con Piper (voz en español). Atajo de teclado global para hablar (GNOME permite atajos personalizados que ejecutan un
   comando; el comando le avisa a Fénix).
3. **Tu pantalla.** "¿Qué dice esto?": captura por el portal de GNOME (`org.freedesktop.portal.Screenshot`; la primera
   vez GNOME pide permiso), se pasa la imagen al modelo con la pregunta.
4. **Firefox.** "Busca X" abre la búsqueda en Firefox. Si la pregunta es de dato, Fénix busca por su cuenta (como
   `ClienteRed` del celular), lee los resultados y responde en voz, diciendo de dónde salió.
5. **Carpetas.** Mover, renombrar, organizar por tipo dentro de la carpeta personal. Siempre muestra el plan (qué va a
   dónde), espera el "sí", lo hace y deja **deshacer** la última operación. Quitar = mandar a la papelera (`gio trash`).
   Nunca toca fuera de `~` ni carpetas ocultas.
6. **Celular.** Llamar (abre el marcador del celular con el número; Juan habla desde el celular) y SMS directo con
   `kdeconnect-cli`. Contactos: los que KDE Connect sincronice del celular. Confirmación antes de marcar o enviar.
7. **Gmail.** IMAP/SMTP con **contraseña de aplicación** (requiere verificación en dos pasos; se guarda en el llavero
   de GNOME). Leer/resumir los nuevos, leer uno, buscar, marcar/seleccionar, responder/enviar, borrar (= papelera de
   Gmail). Enviar y borrar siempre con confirmación leída en voz.
8. **Spotify.** API web de Spotify con la cuenta Premium de Juan (app propia en el panel de desarrolladores,
   autorización PKCE sin secreto; el token va al llavero). "Pon tal canción / artista / lista / algo de salsa".

9. **Memoria compartida con el celular (pedida por Juan).** Recuerdos, notas y recordatorios creados en un aparato
   aparecen en el otro. Solo por la red de la casa, sin nube ni internet, entre aparatos emparejados una vez (con un
   código que Juan confirma en ambos). Si lo mismo cambió en los dos, gana el cambio más reciente; lo borrado se borra
   en ambos. Requiere cambios en la app del celular (una versión nueva). El canal exacto (KDE Connect o conexión
   directa en la red local) lo decide el constructor; la conversación y el historial del chat no se sincronizan.
   Hasta esta etapa, cada aparato tiene su propia memoria.

## Seguridad y privacidad

- Todo lo pensado ocurre en el PC; llama-server escucha solo en `127.0.0.1`.
- Confirmación (la `AccionPendiente` del núcleo) para: enviar o borrar correo, mover/quitar archivos, llamar, SMS.
- Secretos solo en el llavero de GNOME. Nada de secretos en el repo, en archivos de ajustes ni en el chat.
- Sin borrado permanente en ninguna herramienta.

## Lo que se deja al constructor

- Cómo se parte exactamente el código entre `:nucleo` y `:app` (qué interfaces nuevas hacen falta), siempre que los
  tests del celular sigan pasando sin cambios de comportamiento.
- Base de datos en el PC (Room para JVM o SQLite directo) para memoria y notas.
- Cómo se consigue llama-server con CUDA en CachyOS (paquete de AUR, binario oficial o compilarlo) y whisper.cpp/Piper.
- Diseño fino del globo y de los ajustes, siguiendo el estilo del celular (colores, bolita).

## Cómo se prueba

- Tests unitarios en `:nucleo` y `:pc` (atajos, planes de carpetas, parseo de correos, etc.) con lo que hoy usa el
  proyecto.
- Lo que depende del escritorio (ventanas, D-Bus, portal, KDE Connect, Gmail, Spotify) se prueba en el PC de Juan al
  cierre de cada etapa, con una lista corta de cosas que hacer y qué debería pasar. Siempre se dice qué no se probó.

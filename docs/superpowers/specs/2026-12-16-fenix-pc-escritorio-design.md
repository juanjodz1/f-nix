# Fénix PC — Escritorio completo con Claude (etapa 2) — diseño

Fecha: 2026-12-16. Aprobado en conversación con Juan: pantalla real (opción 1), comportamiento descrito abajo, control por el permiso oficial de GNOME (portal RemoteDesktop).

## Para qué

Juan quiere lo que vio en el video de «Skydive»: decirle a Fénix por voz una tarea de varios pasos en **cualquier programa del PC** (no solo en el navegador) y ver cómo Claude mira la pantalla, mueve el ratón y teclea hasta terminarla, pudiendo pararlo con la voz. Es la continuación del «navegador con Claude» (etapa 1, ya hecha) y reutiliza todo lo posible de ella.

## Objetivos

- Herramienta nueva `usar_escritorio`: Claude (`computer_toolset_20260801`) controla el escritorio real de GNOME Wayland en la pantalla de Juan (1366×768).
- Ver la pantalla con la foto del portal Screenshot que Fénix ya usa (`pantalla/CapturaPortal.kt`), una por paso.
- Ratón y teclado por el portal `org.freedesktop.portal.RemoteDesktop` (vía dbus-java, como la captura), con permiso de GNOME.
- Barra fija arriba de la pantalla mientras Fénix controla: «🔥 Fénix está usando el PC · paso N · di «Fénix, para»». Clic en ella = parar.
- «Fénix, para» por voz corta la tarea en el acto y suelta ratón y teclado.
- Mismas reglas que el navegador: permiso hablado antes de enviar, borrar, comprar o publicar (herramienta propia `pedir_permiso`); tope de 40 pasos con resumen; costo al final («≈ US$ x»); errores de Claude mapeados igual.
- Funciona en los 4 idiomas (ES/IT/FR/EN) para atajos y mensajes.

## No objetivos

- Escritorio aparte/invisible o sesión virtual (descartado: opción 2).
- Video continuo de la pantalla (ScreenCast con PipeWire leído por Fénix). Solo fotos.
- Reemplazar las órdenes rápidas locales (abrir apps, volumen, música): siguen por su camino.
- Android.

## Anti-objetivos (sería un fracaso aunque funcione)

- Fénix sigue moviendo el ratón después de «Fénix, para» o de cerrarse.
- Escribe una contraseña, o toca la terminal o los ajustes del sistema sin preguntar.
- Guarda fotos de la pantalla en el disco.
- Roba órdenes normales (como pasó con los atajos del navegador).
- Pide el permiso de GNOME en cada paso.

## Reglas de comportamiento (aprobadas)

- **Arranque:** frases claras: «usa el escritorio para…», «hazlo en el PC: …» y equivalentes IT/FR/EN; si no hay atajo, el modelo local puede elegir `usar_escritorio` por su descripción. Fénix dice «Voy al escritorio.».
- **Bucle:** foto → Claude decide → acciones → foto…, hasta terminar.
- **Final:** Fénix dice qué hizo y el costo, como el navegador.
- **Contraseñas:** si una pantalla pide contraseña, Claude no la escribe: para y avisa. Se impone por el prompt de sistema (en Wayland no hay forma fiable de saber si el campo enfocado es de contraseña).
- **Terminal y ajustes del sistema:** antes de escribir en una terminal o cambiar ajustes del sistema, Claude usa `pedir_permiso`.
- **Fotos:** viven solo en memoria; el archivo que deja el portal se borra al leerlo (ya lo hace `CapturaPortal`).
- **Web:** si la tarea es solo de una web, el prompt del modelo local / las descripciones de las herramientas orientan a `usar_navegador` (más rápido y barato); `usar_escritorio` para lo demás.

## Enfoques considerados

1. **Portal RemoteDesktop de GNOME (elegido).** Oficial, sin instalar nada, preciso, GNOME muestra su indicador y Juan puede cortarlo. Costo: aviso de permiso (al menos la primera vez).
2. **ydotool (uinput).** Sin avisos, pero servicio con root, cualquier programa podría usarlo, y el posicionamiento absoluto en Wayland es impreciso. Descartado por seguridad y precisión.
3. **Extensión de GNOME propia.** Precisa y sin avisos, pero se rompe con las actualizaciones de GNOME (CachyOS actualiza seguido). Descartado por mantenimiento.

Para ver: fotos del portal Screenshot (ya funcionan en el PC de Juan) en vez de leer el video PipeWire de ScreenCast (mucho más complejo desde la JVM).

## Cómo (decidido)

### Portal RemoteDesktop
- Sesión: `CreateSession` → `SelectDevices` (teclado + puntero) → **`SelectSources` de ScreenCast en la misma sesión** (monitor) → `Start`. La fuente de ScreenCast es necesaria porque `NotifyPointerMotionAbsolute` pide el `stream` (node id) de PipeWire; Fénix **no lee** el video, solo usa el id para posicionar.
- `persist_mode = 2` y guardar el `restore_token` para que GNOME no vuelva a preguntar (el token no es un secreto de cuenta, pero se guarda en un archivo propio con permisos 600 en el directorio de datos de Fénix, no en el repo ni en logs). Si GNOME no admite persistencia en la versión de Juan, preguntará cada sesión: aceptable.
- Una sesión por tarea: se abre al empezar y **se cierra siempre** al terminar, fallar, parar o salir de Fénix (`Session.Close`).
- Acciones: `NotifyPointerMotionAbsolute(stream, x, y)`, `NotifyPointerButton` (BTN_LEFT=0x110, BTN_RIGHT=0x111, BTN_MIDDLE=0x112), `NotifyPointerAxisDiscrete` (scroll), `NotifyKeyboardKeysym` (teclas y texto por keysym). `type` se traduce carácter a keysym (incluye á, é, ñ, ¿, ¡, @); `key` acepta combos «ctrl+s», «alt+Tab», «Return».
- Coordenadas: la foto se manda al tamaño real (1366×768 en el PC de Juan cabe en los límites); si la pantalla fuera mayor que 1920×1080 se reduce y se escala de vuelta. Coordenadas fuera de la pantalla → error de la acción, no se ejecuta.

### Agente
- `AgenteEscritorio`, hermano de `AgenteNavegador`: mismo bucle, mismos `Paso` (`Fin`, `Permiso`, `Tope`, `Falla`), mismo `pedir_permiso`, mismo cálculo de costo, mismo resumen al tope, mismos mapeos de error, mismo modelo elegido en Ajustes (`modeloNube`). Lo común se extrae a un núcleo compartido si es fácil; si no, se duplica lo mínimo (decisión del constructor).
- Toolset: `{"type": "computer_toolset_20260801"}` sin `name` ni tamaño. Los 17 miembros se implementan: `screenshot`, `zoom` (recorte en memoria de la última foto, ampliado), `left_click`, `right_click`, `middle_click`, `double_click`, `triple_click`, `left_click_drag`, `mouse_move`, `left_mouse_down`, `left_mouse_up`, `cursor_position` (última posición que Fénix puso), `scroll`, `type`, `key` (con `repeat`), `hold_key`, `wait`. Modificadores en `text` de los clics.
- Cada resultado lleva `toolset_name: "computer"`. Lote: en orden; al primer error, `is_error` con descripción y los siguientes con exactamente «Not executed: an earlier computer action in this turn failed.».
- Si un lote no termina con foto, se añade una foto al último resultado.
- Fotos viejas: no se podan en el cliente (rompería el pensamiento preservado); el tope de 40 pasos acota el tamaño.

### Barra y «Fénix, para»
- Barra: ventana Compose sin bordes, siempre encima, arriba y centrada, que no roba el foco. Visible solo durante la tarea. Clic = parar.
- Voz: durante una tarea de escritorio el detector Vosk queda **encendido** (hoy se apaga mientras Fénix está ocupado) con una gramática que acepta «fénix para» (además de «fénix despierta»). Al oír «fénix para» se cancela la tarea. El modelo Vosk es español, así que la frase es «Fénix, para» en los 4 idiomas (decisión mía; la barra sirve en cualquier idioma). Mientras Fénix habla (TTS) el detector se pausa para no oírse a sí mismo; durante la tarea casi no habla.
- Parar = cancelar la corrutina del agente, cerrar la sesión del portal (suelta teclas/botones apretados: antes se mandan los «soltar» de lo que esté apretado), ocultar la barra y decir «Paré.». Si el ajuste «escuchar frase» está apagado o no hay modelo Vosk, solo queda la barra (y GNOME para cortar).

### Ventanas de Fénix y fotos (decisión mía, tras la revisión)
- Al empezar la tarea se esconden la bolita, el chat y la pantalla grande de Fénix; vuelven al terminar. Así Claude no las ve ni hace clic en ellas.
- La barra va justo **debajo** del panel superior de GNOME (no tapa el reloj). Se esconde solo durante cada foto (un parpadeo de ~0,1 s) para que Claude no la lea ni la pulse; además se descarta cualquier clic cuyo punto caiga dentro de la barra (error de la acción).

### Escribir texto (decisión mía)
- Primero keysyms por el portal. Si un carácter no existe en la distribución de teclado activa de Juan (se lee de `org.gnome.desktop.input-sources`), ese trozo se pega: se guarda el portapapeles de Juan, se pone el texto, ctrl+v, y se **restaura** el portapapeles.

### Voz durante la tarea (decisión mía)
- El cambio del detector es solo del PC: no se toca el código compartido con Android de forma que cambie su comportamiento (se puede añadir algo, no cambiar lo existente).
- Durante una tarea, «Fénix, despierta» se ignora; solo «Fénix, para» cuenta.
- Mientras Fénix espera un permiso hablado («¿lo envío?»), Vosk se pausa (el micrófono lo usa Whisper para el sí/no) y la barra y la sesión de GNOME siguen abiertas; un «no» o el silencio terminan la tarea y cierran la sesión.

### Permisos y errores
- Juan niega el permiso de GNOME → «Necesito tu permiso de GNOME para usar el ratón y el teclado.» y no se llama a Claude (no gasta).
- Foto negada → mensaje existente `mensajePantallaNegada`.
- Sin clave de Claude → mismo error que el navegador (apunta a `configurar-claude.fish`).
- GNOME corta la sesión desde su indicador → la tarea para con «Cortaste el control desde GNOME; paré.».

## Lo que queda al constructor

- Estructura de clases y si se comparte código con `AgenteNavegador` (respetar sus pruebas).
- Tabla exacta carácter→keysym y nombres de teclas.
- Cómo se prueba el portal sin GNOME (bus falso como `BusPortal` en `CapturaPortal`).
- Redacción del prompt de sistema (en inglés, como el del navegador) con las reglas de arriba.
- Frases de atajo exactas por idioma, con pruebas negativas para no robar órdenes («usa el escritorio» ≠ «abre el escritorio», «hazlo en el PC» ≠ «apaga el PC»).

## No probado hasta el PC de Juan

Portal RemoteDesktop real (y si recuerda el permiso), API real con `computer_toolset_20260801`, costo real por tarea, Vosk oyendo «fénix para».

# Fénix

Asistente de voz para Android que funciona **dentro del celular y sin internet**. Se despierta con «Fénix,
despierta», piensa con un modelo local (llama.cpp + Qwen2.5-1.5B) y responde en voz alta.

- Diseño: `docs/superpowers/specs/2026-12-08-fenix-publicacion-design.md`
- Plan: `docs/superpowers/plans/2026-12-08-fenix-publicacion.md`
- Publicar en Google Play: `publicar/GUIA-PLAY.md` (firmar: `publicar/LEEME.md`)
- Textos e imágenes de la tienda: `tienda/`

Todos los comandos son para **fish en CachyOS**.

---

## Preparar el PC (una sola vez)

### 1. Java y adb

```fish
sudo pacman -S --needed jdk21-openjdk android-tools unzip
archlinux-java status
```

Si `archlinux-java status` no marca `java-21-openjdk` como *default*:

```fish
sudo archlinux-java set java-21-openjdk
```

### 2. Android SDK (sin Android Studio)

```fish
set -Ux ANDROID_HOME ~/Android/Sdk
mkdir -p $ANDROID_HOME/cmdline-tools
cd /tmp
curl -LO https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip
unzip -q -o commandlinetools-linux-17093898_latest.zip -d $ANDROID_HOME/cmdline-tools
rm -rf $ANDROID_HOME/cmdline-tools/latest
mv $ANDROID_HOME/cmdline-tools/cmdline-tools $ANDROID_HOME/cmdline-tools/latest
fish_add_path $ANDROID_HOME/cmdline-tools/latest/bin
yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;36.0.0"
sdkmanager "ndk;30.0.16248370" "cmake;3.31.6"
```

El NDK ocupa ~1 GB; hace falta para compilar llama.cpp. El código de llama.cpp es un *submódulo* de git:

```fish
cd ~/f-nix
git submodule update --init --depth 1
```

### 3. Depuración USB en el Motorola

1. *Ajustes → Acerca del teléfono* → toca **Número de compilación** 7 veces.
2. *Ajustes → Sistema → Opciones de desarrollador* → activa **Depuración USB**.
3. Conecta el celular por USB, acepta «¿Permitir depuración USB?» y comprueba:

```fish
adb devices
```

Debe aparecer tu dispositivo con la palabra `device`. Si dice `unauthorized`, desbloquea el teléfono y acepta el aviso.

---

## Compilar e instalar

```fish
cd ~/f-nix
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

O instala directamente el APK que te entrego (`fenix-1.1.0-prueba.apk`):

```fish
adb install -r ~/Descargas/fenix-1.1.0-prueba.apk
```

### Actualizar a la 1.2.0 sin perder tus datos

La APK que te entrego (`fenix-1.2.0-sin-firmar.apk`) va **sin firmar**: tu clave solo está en tu PC. Fírmala con la
misma clave de la 1.1.0 y se instala encima, sin borrar notas, memoria ni ajustes:

```fish
cd ~/f-nix
fish publicar/firmar-apk.fish ~/Descargas/fenix-1.2.0-sin-firmar.apk
```

Antes de instalar, mira de dónde vino la Fénix que tienes:

```fish
adb shell pm list packages -i com.fenixasistente.app
```

- Si dice `installer=com.android.vending`, la instalaste desde Google Play: Google la firmó con su clave y esta APK
  **no** se puede instalar encima (sale `INSTALL_FAILED_UPDATE_INCOMPATIBLE`). No desinstales; avísame.
- Si dice otra cosa (o `installer=null`), instala:

```fish
adb install -r ~/Descargas/fenix.apk
```

Para Google Play: `./gradlew bundleRelease` genera `app/build/outputs/bundle/release/app-release.aab` (sin firmar;
se firma con `publicar/firmar.fish`).

---

## Probar Fénix en el teléfono

Haz cada paso antes de seguir y cuéntame qué pasó. Si algo falla, copia el **texto exacto** del error.

**Antes de empezar:** Fénix es una app distinta de Jarvis (otro identificador), así que las dos pueden estar
instaladas a la vez. Pero **no pueden escuchar el micrófono las dos**: en Jarvis apaga «Oye Jarvis», o desinstala
Jarvis:

```fish
adb uninstall com.jarvis.movil
```

(Las notas y la memoria de Jarvis no pasan a Fénix; lo decidimos así.)

### Paso 1 — Instalación limpia y bienvenida

1. Instala el APK. **Esperado:** en el cajón de apps aparece **Fénix** con el ícono de anillo y llama naranja.
2. Ábrelo. **Esperado:** la bienvenida, en este orden:
   1. **Nombre:** escribe tu nombre → «Siguiente».
   2. **Cerebro:** descarga el modelo (1,1 GB, con WiFi) con barra de progreso, o **Importar** el `.gguf` (por ejemplo,
      después de `adb push qwen2.5-1.5b-instruct-q4_k_m.gguf /sdcard/Download/`). Se puede saltar.
   3. **Voz:** primero el **aviso** «Fénix escuchará el micrófono en segundo plano solo para reconocer “Fénix,
      despierta”. El audio no sale del teléfono.» Después descarga el detector (40 MB) y pide micrófono y
      notificaciones.
   4. **Bolita:** permiso para mostrarse sobre otras apps, con la bolita de muestra.
   5. **Batería:** el botón abre los ajustes de batería del teléfono → pon a Fénix en **Sin restricciones**.
   6. **Listo.**
3. Cierra la app del todo y ábrela otra vez. **Esperado:** ya no sale la bienvenida; va directo al chat.
4. Pregunta «¿Cómo me llamo?» o «¿Quién eres?». **Esperado:** se presenta como Fénix (y usa tu nombre si viene al caso).

### Paso 2 — «Fénix, despierta» con voz real (en modo avión, pantalla apagada)

1. «Fénix, despierta» → suena el **pitido** → «¿Qué hora es?» → te contesta.
2. Frases que **no** deben activarlo (dilas normal, a 1–2 metros):
   - «Oye Fénix»
   - «Despierta, que es tarde»
   - «El fénix renace»
   - «Félix ya despertó»
3. «Félix, despierta» dicho rápido: en el PC lo activó 1 de cada 2 veces. Cuéntame qué pasa en el teléfono.
4. Llamada: pide que te llamen y di «Fénix, despierta» durante la llamada → **no** debe activarse.
5. Notificación → **Detener** → deja de escuchar. Reinicia el celular → aparece «Toca para que Fénix vuelva a
   escuchar».
6. Ajustes → apaga y vuelve a encender **Despertar con la voz**. **Esperado:** antes de activarse sale el aviso del
   micrófono con «Entiendo, activar» y «Cancelar». «Cancelar» lo deja apagado.
7. Ajustes → **Tu nombre** → cámbialo y «Guardar». Pregúntale «¿Cómo me llamo?».
8. Deja el celular una hora en silencio y otra cerca de la TV. Mira en Ajustes de Fénix cuántas veces se activó
   solo y en Ajustes de Android → Batería cuánto gastó.

Si te cuesta que te oiga, prueba la sensibilidad **Alta**; si se activa solo, **Baja**.

### Paso 3 — Bolita naranja y colores

1. Con la pantalla encendida en el inicio: «Fénix, despierta» → aparece la **bolita de fuego** (naranja). Tócala:
   abre el chat. Deslízala hacia abajo: se calla.
2. Ajustes (⚙) → **Colores de la bolita**. **Esperado:** «Fuego» elegido; Zafiro, Esmeralda y Amatista con 🔒.
3. Toca uno con candado. **Esperado:** abre la pantalla «Apoya el proyecto» (en esta versión de prueba dirá que el
   apoyo solo está en Google Play) y el color **no** cambia.

### Paso 4 — «Apoya» no aparece fuera de Play

En el APK de prueba no hay Google Play Billing conectado (la app no viene de la tienda).
**Esperado:** en Ajustes **no** aparece el botón «Apoya el proyecto», y nada se rompe.

### Paso 5 — Acerca de y licencias

1. Ajustes → **Acerca de Fénix**. **Esperado:** bolita, «Fénix 1.1.0» y los botones.
2. **Política de privacidad** y **Página de Fénix** abren el navegador. (Darán error 404 hasta que actives
   GitHub Pages: paso 0 de `publicar/GUIA-PLAY.md`.)
3. **Licencias de terceros** → el texto de llama.cpp (MIT), Vosk y Qwen (Apache 2.0). «← Volver» regresa.

### Paso 6 — Reportar una respuesta

1. En el chat, **mantén pulsada una respuesta de Fénix** (no una tuya). **Esperado:** «Reportar esta respuesta»
   con cuatro motivos.
2. Elige uno → **Reportar**. **Esperado:** el navegador abre un reporte nuevo en GitHub con esa respuesta. **No lo
   envíes** si era solo la prueba.
3. Mantén pulsado un mensaje tuyo. **Esperado:** no pasa nada.

### Paso 7 — Sin modelo y con todos los permisos negados

1. Ajustes de Android → Apps → Fénix → **Almacenamiento → Borrar datos**. Abre Fénix y **salta** la bienvenida
   sin descargar nada y negando todos los permisos.
2. Escribe un mensaje. **Esperado:** un aviso de que falta el modelo, sin cerrarse.
3. Toca el micrófono. **Esperado:** vuelve a pedir el permiso; si lo niegas, un mensaje claro y sin cierre.
4. En Ajustes, activa «Despertar con la voz» sin detector. **Esperado:** pide descargarlo, sin cerrarse.

**Sin probar por mí en el teléfono:** todo lo de esta sección. En el PC pasan las pruebas automáticas (211), el
detector con voz sintética (12/12) y el modelo real con llama.cpp. Google Play Billing solo se puede probar cuando
la app esté subida a la prueba cerrada (ver la guía).

### Paso 8 — Recordatorios y alarmas

1. «Recuérdame en 2 minutos tomar agua» → «Te lo recuerdo a las …». La primera vez, en Android 14 o más, se abre la
   pantalla **Alarmas y recordatorios**: activa Fénix y vuelve (sin ese permiso puede sonar unos minutos tarde).
2. Cierra Fénix del todo, pon el **modo avión** y espera. **Esperado:** a los 2 minutos sale la notificación
   «Fénix: tomar agua» y lo dice en voz alta.
3. «Recuérdame a las ‹hora dentro de 5 minutos› llamar a mamá», luego «¿Qué recordatorios tengo?» → lo lee.
4. «Pon una alarma a las 6 y media de la mañana» → «Alarma puesta para mañana a las 6:30…». Ábrela en la app Reloj.
5. Pide un recordatorio para dentro de 5 minutos y **reinicia el teléfono**. **Esperado:** suena igual.
6. Durante una llamada no debe hablar (solo la notificación).

### Paso 9 — Llamar, mensajes y WhatsApp

**Preparar:** Ajustes → **Contactos y llamadas** → «Permitir contactos y llamadas» → acepta los dos permisos.

1. «Llama a ‹un contacto tuyo›» → tarjeta y «¿Llamo a …, al 3 0 0 …?». Di **«no»** → «Cancelado.». Repite y di
   **«sí»** → llama.
2. «Envíale un mensaje a ‹contacto› que diga hola» → confirma con «sí» → se abre tu app de mensajes con el texto;
   **tú tocas enviar** (Fénix no envía SMS solo).
3. «Escríbele por WhatsApp a ‹contacto› que ya voy» → «sí» → abre el chat de WhatsApp con el texto; tocas enviar.
4. Un nombre que tengas dos veces (por ejemplo, dos «Ana») → «Tengo varios: … ¿Cuál?». **Nunca** debe elegir uno solo.
5. Un nombre que no exista → «No encontré a … en tus contactos.».
6. Con el teléfono bloqueado: «Fénix, despierta» → «Llama a …» → «Desbloquea el celular para eso.».
7. Quita el permiso de contactos (Ajustes de Android → Apps → Fénix → Permisos) → «Llama a …» → te dice que lo des en
   Ajustes.

### Paso 10 — Clima y noticias

1. Ajustes → **Ciudad para el clima** → escribe tu ciudad → Guardar.
2. Con datos o WiFi: «¿Qué clima hace?» → «En ‹tu ciudad›: …, N grados (sensación N), viento N km/h.».
3. «¿Qué clima hace en Bogotá?» y «¿Va a llover?».
4. «Dame las noticias» → lee algunos titulares. «Noticias de fútbol» → solo las que hablen de eso.
5. En **modo avión**: «¿Qué clima hace?» → «No tengo internet para eso.» (sin quedarse pensando).
6. Anota cuánto tarda en responder la **primera** pregunta después de abrir la app (las instrucciones de Fénix
   crecieron con las funciones nuevas).

### Paso 11 — Widget y atajo «Hablar con Fénix»

1. Mantén pulsado un espacio vacío del escritorio → **Widgets** → **Fénix** → arrastra la llama (1×1).
2. Cierra Fénix (deslízala fuera de las apps recientes) y espera 5 minutos para que suelte el modelo.
3. Pon el **modo avión**, toca el widget y di enseguida «¿Qué hora es?». Debe escuchar al instante; mientras el modelo
   carga, el estado dice **«cargando el modelo…»** y luego responde. Anota los **segundos en frío** (desde que tocas
   hasta que habla).
4. Vuelve a tocar el widget y pregunta otra cosa: anota los **segundos en caliente**.
5. Mantén pulsado el icono de Fénix → **Hablar con Fénix**: hace lo mismo que el widget.
6. Con el permiso de micrófono quitado (Ajustes de Android → Apps → Fénix → Permisos), toca el widget: debe pedir
   el permiso y, al darlo, empezar a escuchar.

### Paso 12 — Mi panel

«Mi panel» muestra en el teléfono lo de hoy de tu panel: resumen, decisiones, avisos, publicaciones de la semana,
proyectos e ideas. Fénix lo saca del borrador de Gmail con asunto **FENIX-PANEL** que la tarea de cada mañana deja
listo. Solo lo **lee**: no lo marca como leído, no lo cambia y no lo envía. Viene **apagado**.

**Activarlo (una vez):**

1. Crea una **contraseña de aplicación** de Google (no es tu contraseña de siempre): entra a
   **myaccount.google.com → Seguridad → Contraseñas de aplicaciones**. Si no aparece, primero activa la
   **verificación en dos pasos** en esa misma página. Ponle un nombre como «Fénix teléfono» y copia las 16 letras.
2. En Fénix: **Ajustes → Mi panel** → enciende «Ver mi panel del día».
3. Escribe tu correo de Gmail y pega la contraseña de aplicación → **Guardar y activar**.

La contraseña se guarda cifrada (Android Keystore), solo en el teléfono: no va en las copias de seguridad de Google
ni sale en los registros. Nunca la escribas en un chat. **Quitar** la borra junto con la copia del panel.

**Probarlo:**

1. En la pantalla principal toca **Mi panel** (arriba, junto a ⚙). Debe salir la fecha de hoy y las secciones.
2. **Abrir panel completo** abre tu panel en el navegador o en la app de Claude. Los **agentes** y marcar
   **«resuelto»** se usan allí: en el teléfono no hay agentes por voz (en el PC dependen de Claude Code).
3. Di «¿qué tengo hoy?» → Fénix lee la parte «PARA LEER». Di «abre mi panel» → se abre la pantalla.
4. Pon el **modo avión** y abre Mi panel: sale la última copia guardada. Si no es de hoy, arriba aparece un
   recuadro negro que lo dice («No es de hoy: es la copia del …»).
5. Si Gmail no acepta la contraseña, el recuadro lo dice: crea otra contraseña de aplicación y vuelve a guardarla.

---

## Probar el modelo en el PC (opcional)

Compila llama.cpp para el PC y ejecuta las pruebas con el modelo real:

```fish
cd ~/f-nix
git submodule update --init --depth 1
cmake -S pruebas-pc -B /tmp/fenix-pc -DCMAKE_BUILD_TYPE=Release
cmake --build /tmp/fenix-pc --target fenix_llama -j
set -x FENIX_LIB_HOST /tmp/fenix-pc
set -x FENIX_MODELO ~/Descargas/qwen2.5-1.5b-instruct-q4_k_m.gguf
./gradlew testDebugUnitTest --tests '*LlamaNativoIntegracionTest' --tests '*AsistenteIntegracionTest'
```

(Necesita `sudo pacman -S --needed cmake gcc`.) El detector de la frase se prueba con
`pruebas-pc/vosk/probar_gramatica.py`.

---

## Fénix para PC

La versión de escritorio (Linux con GNOME) está en [`pc/LEEME.md`](pc/LEEME.md).

## Problemas comunes

- **«voz: falta el español sin conexión (el teléfono tiene: …)»**: el reconocedor del teléfono no tiene el español
  para usarlo sin internet. Quita el modo avión, toca el micrófono una vez y espera un par de minutos. A mano:
  *Ajustes → Sistema → Idiomas → Reconocimiento de voz en el dispositivo* → añade **Español (Estados Unidos)**.
- **La descarga del modelo se corta**: vuelve a tocar «Descargar»; sigue donde quedó.
- **`Java heap space` al compilar**: `gradle.properties` ya pide 4 GB; cierra otros programas pesados.
- **`SDK location not found`**: falta `local.properties`; ejecuta la línea `echo "sdk.dir=…"` de arriba.
- **`adb: no devices`**: revisa que el cable sea de datos y que la depuración USB esté activa.
- **Motorola cierra Fénix o «Fénix, despierta» deja de oír**: *Ajustes → Batería → Uso de batería de apps → Fénix →
  **Sin restricciones***.
- **Los recordatorios llegan con unos minutos de retraso**: falta el permiso de alarmas exactas:
  *Ajustes de Android → Apps → Fénix → Alarmas y recordatorios* → actívalo.
- **El widget no aparece en la lista**: reinicia el lanzador (o el teléfono) después de instalar una versión nueva.
- **Ver qué falló** (con el teléfono conectado por USB): `adb logcat -s Fenix` mientras repites lo que falló;
  copia aquí el texto exacto del error.
- **`INSTALL_FAILED_UPDATE_INCOMPATIBLE`**: había una versión firmada con otra clave (por ejemplo, la de Play):
  `adb uninstall com.fenixasistente.app` y vuelve a instalar.

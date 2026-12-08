# Jarvis Móvil

Asistente de voz que funciona **dentro del celular y sin internet**: oye en español, piensa con un modelo local (llama.cpp) y responde en voz alta.
Diseño: `docs/2026-12-08-jarvis-movil-design.md` · Plan: `docs/superpowers/plans/2026-12-08-jarvis-movil.md`.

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
```
sdkmanager "ndk;30.0.16248370" "cmake;3.31.6"
```
(El NDK ocupa ~1 GB; hace falta para compilar llama.cpp.)

Además, el código de llama.cpp es un *submódulo* de git: tras descomprimir el zip, ejecuta una vez:
```fish
cd ~/jarvis-movil
git submodule update --init --depth 1

Opcional: Android Studio está en el AUR (`paru -S android-studio`) si quieres un editor con vista previa. No hace falta para compilar.

### 3. Activar la depuración en el Motorola

1. *Ajustes → Acerca del teléfono* → toca **Número de compilación** 7 veces.
2. *Ajustes → Sistema → Opciones de desarrollador* → activa **Depuración USB**.
3. Conecta el celular por USB, acepta el aviso «¿Permitir depuración USB?» y comprueba:

```fish
adb devices
```
Debe aparecer una línea con tu dispositivo y la palabra `device`. Si dice `unauthorized`, desbloquea el teléfono y acepta el aviso.

---

## Compilar e instalar

```fish
cd ~/jarvis-movil
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
La primera compilación tarda varios minutos (descarga Gradle y librerías).

---

## Pruebas en el teléfono

Haz cada paso antes de seguir con el siguiente y cuéntame qué pasó (si algo falla, el texto exacto del error).

### Paso 1 — App instalada

1. Instala la app (`adb install -r …` como arriba, o el APK que te pasé).
2. **Esperado:** aparece el icono de Jarvis (anillo turquesa con un punto) en el cajón de apps.
3. Ábrela. **Esperado:** arriba dice «Jarvis» y «listo»; en el centro, «Toca el micrófono y habla, o escribe abajo.».
4. Escribe «hola» y pulsa enviar en el teclado. **Esperado:** aparece una burbuja a la derecha «Tú · HH:mm / hola».
5. Toca el micrófono. **Esperado:** un aviso «La voz llega en el paso 2».
6. Gira el teléfono y cambia entre tema claro y oscuro. **Esperado:** se ve bien en ambos.

**Sin probar por mí:** no tengo un teléfono ni un emulador aquí; solo comprobé que compila y que pasan las pruebas automáticas.

### Paso 2 — Voz de ida y vuelta (eco), en modo avión

1. Activa el **modo avión**.
2. Abre Jarvis y toca el micrófono. La primera vez pedirá **permiso para el micrófono**: acéptalo.
3. Di «hola Jarvis». **Esperado:** el botón late mientras escucha; aparece tu burbuja «hola Jarvis» y Jarvis **dice en voz alta** «Dijiste: hola Jarvis.» (también en una burbuja).
4. Sin tocar nada, di otra frase en los segundos siguientes. **Esperado:** la entiende y responde (modo conversación).
5. Quédate callado. **Esperado:** tras unos segundos el estado vuelve a «listo».
6. Toca el micrófono y no digas nada. **Esperado:** «no te escuché».
7. Toca el micrófono mientras escucha o habla. **Esperado:** se detiene y vuelve a «listo».
8. Escribe un mensaje. **Esperado:** responde en voz, pero no se pone a escuchar.

Si sale «voz: …» en el estado, anota el texto exacto. Si la voz suena con acento raro o no habla: *Ajustes → Sistema → Idiomas → Texto a voz* y descarga la voz en español.

**Sin probar por mí:** el micrófono y la voz reales (no tengo teléfono aquí). Las pruebas automáticas cubren el orden de oír → responder → volver a escuchar y los mensajes de error.

### Paso 3 — Descargar el modelo y probarlo (pasos 3 y 4 del plan)

1. Conéctate a **wifi** (el modelo pesa 1.1 GB).
2. Abre Jarvis. **Esperado:** arriba dice «falta descargar el modelo (toca ⚙)».
3. Toca ⚙ → en «Qwen2.5 1.5B» toca **Descargar**. **Esperado:** barra de progreso con «N de 1117 MB». Deja la app abierta y la pantalla encendida hasta que termine (unos minutos).
4. **Esperado al terminar:** «Comprobando el archivo…» y luego los botones «Borrar» (y el modelo marcado «· en uso»).
5. Activa el **modo avión** y toca **Probar modelo**. **Esperado:** primero «cargando y generando…», luego un saludo en español, y arriba «Cargado: … · N tokens/s · RAM: N MB».
6. **Anota los tokens/s y la RAM** que muestra; con eso decidimos si probar el 3B.
7. Vuelve (← Volver). **Esperado:** el aviso desapareció y el estado dice «listo». El chat sigue en eco: el modelo contesta de verdad a partir del siguiente paso.
8. Prueba también: cambiar la velocidad de la voz y comprobar que Jarvis habla más rápido o más lento en el eco.

Alternativa sin descargar desde el teléfono: baja el `.gguf` en el PC, cópialo con `adb push qwen2.5-1.5b-instruct-q4_k_m.gguf /sdcard/Download/`, y en Ajustes usa **Importar archivo**.

**Sin probar por mí:** la descarga real en el teléfono y la velocidad en el Snapdragon. Sí probé llama.cpp en el PC con el mismo modelo (ver «Probar el modelo en el PC»).

### Paso 4 — Jarvis piensa y usa herramientas (pasos 5 y 6 del plan)

Todo en **modo avión**. Para cada frase, anota si eligió bien (en el estado aparece «usando …» cuando usa una herramienta) y cuánto tardó en empezar a hablar.

1. «¿Quién eres?» → responde con su propio texto, y empieza a hablar antes de terminar de pensar.
2. «¿Qué hora es?» → «Son las … » (sin herramienta: la hora ya la sabe).
3. «¿Cuánto es 15 por 23?» → «usando calcular…» y «15 por 23 es 345.»
4. «¿Cuánto es el 20 por ciento de 150?» → «… es 30.»
5. «Enciende la linterna» / «Apaga la linterna» → se enciende y se apaga.
6. «Abre la cámara» / «Abre WhatsApp» → abre la app.
7. Una pregunta de seguimiento: «¿y cuánto es eso por 2?» justo después del punto 3 (recuerda la conversación).

**Ojo con la primera pregunta tras abrir la app**: carga el modelo y lee las instrucciones, así que tarda más (anota cuánto). Las siguientes deberían ir más rápido.

**Probado por Juan en el teléfono (paso 4c):** linterna, cámara y WhatsApp funcionan.

### Paso 5 — Notas, memoria y confirmación (paso 7 del plan)

Todo en **modo avión**.

1. «Anota que debo comprar pan» → «Anotado.»
2. «Anota que mañana tengo médico» → «Anotado.»
3. «Léeme mis notas» → «1. mañana tengo médico. 2. debo comprar pan.» (la más reciente primero).
4. «Borra la nota 2» → aparece una **tarjeta** y Jarvis pregunta «¿Borro la nota 2: debo comprar pan?».
   - Di **«no»** (o quédate callado 10 s) → «Cancelado.» y la nota sigue ahí (compruébalo con «léeme mis notas»).
   - Repite «Borra la nota 2» y di **«sí»** → «Nota borrada.»
   - Repite con otra nota y toca el botón **Confirmar** (o **Cancelar**) en vez de hablar.
5. «Recuerda que mi color favorito es el azul» → «Lo recordaré.»
6. **Cierra la app del todo** (deslízala fuera de las recientes) y ábrela otra vez.
7. «¿Qué sabes de mi color favorito?» → «Sé que tu color favorito es el azul.» También prueba «¿Te acuerdas de cuál es mi color favorito?».
8. «Léeme mis notas» → las notas siguen ahí después de cerrar la app.

**Cómo funciona:** las frases típicas («anota…», «léeme mis notas», «borra la nota N», «recuerda que…», «¿qué sabes de…?», «¿te acuerdas de…?», «¿cuál es mi…?») van directas a la herramienta, sin pasar por el modelo, así que responden casi al instante. Si lo dices de otra forma, decide el modelo; dime qué frases no entendió.

**Probado por Juan en el teléfono:** notas, memoria y confirmación funcionan.

### Paso 6 — «Oye Jarvis» con la pantalla apagada (solo voz)

**Preparar (una vez):**
1. Ajustes de Jarvis (⚙) → sección **Oye Jarvis** → **Descargar** el detector (40 MB, necesita internet esta vez).
2. Activa **Escuchar «Oye Jarvis»**. Acepta los permisos de micrófono y notificaciones. Debe aparecer la notificación fija «Jarvis escucha “Oye Jarvis”».
3. Para que Motorola no lo cierre: Ajustes de Android → **Apps** → **Jarvis** → **Batería** → **Sin restricciones**.

**Probar (en modo avión, con la pantalla apagada y el celular en la mesa):**
1. «Oye Jarvis» → suena un **pitido** → «¿Qué hora es?» → te contesta.
2. «Oye Jarvis» y te quedas callado → no dice nada y vuelve a esperar. En Ajustes, «sin pregunta» sube en 1.
3. «Oye Javier», «Oye Carlos», «hoy hace calor» → **no** debe activarse.
4. «Oye Jarvis» → «Abre WhatsApp» con la pantalla bloqueada → «Desbloquea el celular para abrir WhatsApp.»
5. «Oye Jarvis» → «Enciende la linterna» → se enciende aunque la pantalla esté apagada.
6. Baja el **volumen multimedia a 0** → «Oye Jarvis, ¿qué hora es?» → **vibra** en vez de hablar (la respuesta queda en el chat).
7. Pide a alguien que te llame y di «Oye Jarvis» durante la llamada → **no** debe activarse.
8. Toca **Detener** en la notificación → deja de escuchar (el interruptor de Ajustes se apaga).
9. **Reinicia el celular** → aparece «Toca para que Jarvis vuelva a escuchar». Tócala → vuelve la notificación fija.
10. **Batería:** deja el celular una hora en una mesa en silencio, y otra hora cerca de la TV. Mira en Ajustes de Android → Batería cuánto gastó Jarvis, y en Ajustes de Jarvis los contadores de hoy.

**Lo que más necesito saber:**
- Si en el punto 1, con la pantalla apagada, **suena el pitido pero no entiende la pregunta** (se queda callado o da error). Es el riesgo que dejamos anotado; tiene arreglo.
- Cuántas veces se activó solo sin que lo llamaras (contadores) y el gasto de batería.
- Si te cuesta que te oiga: prueba la sensibilidad **Alta**. Si se activa solo: **Baja**.

**Sin probar por mí en el teléfono.** En el PC: el detector con voz sintética acepta «oye jarvis» (también «oye yarvis») y rechaza «oye Javier», «oye Travis», «oye Carlos» y «hoy hace calor»; la lógica (puerta de sonido, reglas de escucha, conversación, vibración) tiene pruebas en verde. Pruebas del detector en el PC: `pruebas-pc/vosk/probar_gramatica.py`.

### Paso 7 — La bolita azul (pantalla encendida)

**Preparar (una vez):** Ajustes de Jarvis (⚙) → sección **Oye Jarvis** → **Permitir mostrar sobre otras apps** → activa Jarvis en la lista y vuelve.

**Probar (con la pantalla encendida y desbloqueada, en la pantalla de inicio o en otra app):**
1. «Oye Jarvis» → aparece la **bolita azul** abajo, en el centro. Mientras te oye dice «escuchando…», luego «pensando…» y «hablando…», y la animación cambia.
2. Cuando termina de responder, la bolita se va sola a los 4 segundos.
3. «Oye Jarvis» → **toca la bolita** → se abre el chat de Jarvis.
4. «Oye Jarvis» → «Cuéntame un chiste largo» → **desliza la bolita hacia abajo** → Jarvis se calla y la bolita desaparece.
5. «Oye Jarvis» → «Borra la nota 1» → debajo de la bolita se lee la pregunta «¿Borro la nota 1: …?». Di «sí» o «no».
6. Con la app de Jarvis **abierta** → «Oye Jarvis» → **no** sale la bolita (ya ves el chat).
7. Con la pantalla **bloqueada o apagada** → solo voz, sin bolita (como en el Paso 6).
8. Quita el permiso (Ajustes de Android → Apps → Jarvis → Mostrar sobre otras apps) → solo voz, sin bolita ni errores.

**Sin probar por mí en el teléfono:** la bolita, los gestos y cuándo aparece. En el PC compila y pasan las pruebas de los estados de la bolita y de las reglas de cuándo mostrarla. Cuéntame si se ve lenta o entrecortada, o si tocarla/deslizarla no responde bien.

---

## Probar el modelo en el PC (opcional)

Compila llama.cpp para el PC y ejecuta las pruebas de integración con un modelo real:

```fish
cd ~/jarvis-movil
git submodule update --init --depth 1
cmake -S pruebas-pc -B /tmp/jarvis-pc -DCMAKE_BUILD_TYPE=Release
cmake --build /tmp/jarvis-pc --target jarvis_llama -j
set -x JARVIS_LIB_HOST /tmp/jarvis-pc
set -x JARVIS_MODELO ~/Descargas/qwen2.5-1.5b-instruct-q4_k_m.gguf
./gradlew testDebugUnitTest --tests '*LlamaNativoIntegracionTest'
```
(Necesita `sudo pacman -S --needed cmake gcc`.)

---

## Problemas comunes

- **«voz: falta el español sin conexión (el teléfono tiene: …)»**: el reconocedor no tiene descargado el español para usarlo sin internet. Desactiva el modo avión, toca el micrófono una vez (la app pide al sistema que lo descargue) y espera un par de minutos. También puedes hacerlo a mano: *Ajustes → Sistema → Idiomas → Reconocimiento de voz en el dispositivo* (o *Servicios de voz de Google → Reconocimiento de voz sin conexión*) → añade **Español (Estados Unidos)**. Luego vuelve a probar en modo avión.
- **La descarga del modelo se corta**: vuelve a tocar «Descargar»; sigue donde quedó.
- **`Java heap space` al compilar**: `gradle.properties` ya pide 4 GB; cierra otros programas pesados.
- **`SDK location not found`**: falta `local.properties`; ejecuta la línea `echo "sdk.dir=…"` de arriba.
- **`adb: no devices`**: revisa el cable (que sea de datos) y que la depuración USB esté activa.
- **`INSTALL_FAILED_UPDATE_INCOMPATIBLE`**: había una versión firmada con otra clave; `adb uninstall com.jarvis.movil` y vuelve a instalar.

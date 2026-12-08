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
(En pasos posteriores añadiremos el NDK y CMake para el modelo).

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

---

## Problemas comunes

- **«voz: falta el español sin conexión (el teléfono tiene: …)»**: el reconocedor no tiene descargado el español para usarlo sin internet. Desactiva el modo avión, toca el micrófono una vez (la app pide al sistema que lo descargue) y espera un par de minutos. También puedes hacerlo a mano: *Ajustes → Sistema → Idiomas → Reconocimiento de voz en el dispositivo* (o *Servicios de voz de Google → Reconocimiento de voz sin conexión*) → añade **Español (Estados Unidos)**. Luego vuelve a probar en modo avión.
- **`SDK location not found`**: falta `local.properties`; ejecuta la línea `echo "sdk.dir=…"` de arriba.
- **`adb: no devices`**: revisa el cable (que sea de datos) y que la depuración USB esté activa.
- **`INSTALL_FAILED_UPDATE_INCOMPATIBLE`**: había una versión firmada con otra clave; `adb uninstall com.jarvis.movil` y vuelve a instalar.

# Firmar Fénix para Google Play (en tu PC con CachyOS)

Google Play exige que el archivo que subes (`.aab`) vaya firmado con **tu** clave de subida. Esa clave vive solo en
tu PC: nunca la subas a GitHub, nunca la mandes por chat y nunca escribas su contraseña en un comando.

## Una sola vez

1. Instala Java (trae `keytool` y `jarsigner`):

   ```fish
   sudo pacman -S --needed jdk-openjdk
   ```

2. Crea la clave (te pedirá una contraseña y unos datos; con tu nombre y país basta):

   ```fish
   fish publicar/crear-clave.fish
   ```

3. **Guarda dos copias** de `~/fenix-subida.jks` (por ejemplo, una USB y tu nube) y la contraseña en un gestor de
   contraseñas. Si la pierdes, Play permite pedir una clave de subida nueva («Firma de apps de Google Play»), pero es
   un trámite lento con soporte de Google.

## Cada versión

1. Descarga el `.aab` que te entrego (por ejemplo, `fenix-1.1.0.aab`).
2. Fírmalo:

   ```fish
   fish publicar/firmar.fish ~/Descargas/fenix-1.1.0.aab
   ```

   Te pide la contraseña y al final debe decir `jar verified.` y «Firmado».
3. Súbelo a Play Console (ver `publicar/GUIA-PLAY.md`).

La primera vez que subas, Play Console te ofrece **«Firma de apps de Google Play»**: acéptala. Google guarda la clave
que firma la app para los teléfonos; tu clave de subida solo demuestra que la subida es tuya.

## APK para GitHub (descarga directa, sin Play)

El APK de GitHub lleva el botón «Apoya el proyecto con una donación ☕», que abre tu página de Ko-fi. Se compila con
`./gradlew assembleRelease -Pdonar=https://ko-fi.com/tu-usuario`. El AAB de Play se compila **sin** `-Pdonar`:
Google Play prohíbe enlaces a pagos externos. En el APK de GitHub los colores de la bolita quedan libres para todos.

1. Descarga el `fenix-1.1.0-sin-firmar.apk` que te entrego a `~/Descargas`.
2. Fírmalo (pide la contraseña de tu clave; al final dice «Firmado: …/fenix.apk»):

   ```fish
   cd ~/f-nix
   git pull
   fish publicar/firmar-apk.fish ~/Descargas/fenix-1.1.0-sin-firmar.apk
   ```

3. Súbelo como «Release» a la página web:

   ```fish
   gh release create v1.1.0 ~/Descargas/fenix.apk --repo juanjodz1/fenix-web --title "Fénix 1.1.0" --notes "Recordatorios y alarmas, llamar y escribir a tus contactos, clima y noticias, y un widget para hablar con Fénix."
   ```

   El botón «Descargar APK» de la página baja siempre el `fenix.apk` de la última versión.

**Ojo:** si después publicas en Play con «Firma de apps de Google Play», Google firma con otra clave. Quien instaló el
APK de GitHub no podrá actualizar desde Play (ni al revés) sin desinstalar antes, y al desinstalar pierde sus notas.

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

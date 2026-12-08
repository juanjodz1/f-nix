#!/usr/bin/env fish
# Firma el APK de Fénix (para descargar desde GitHub) con tu clave de subida y lo verifica.
# Uso:  fish publicar/firmar-apk.fish ~/Descargas/fenix-1.1.0-sin-firmar.apk
# Deja el APK firmado como ~/Descargas/fenix.apk (nombre fijo: así el enlace de la página web siempre funciona).
set clave ~/fenix-subida.jks
set salida ~/Descargas/fenix.apk
if test (count $argv) -ne 1; or not test -e $argv[1]
    echo "Uso: fish publicar/firmar-apk.fish <archivo-sin-firmar.apk>"
    exit 1
end
if not test -e $clave
    echo "No encuentro $clave. Créala primero con: fish publicar/crear-clave.fish"
    exit 1
end
set sdk $ANDROID_HOME
test -n "$sdk"; or set sdk ~/Android/Sdk
# Sin «ls»: en CachyOS «ls» es un alias con colores y detalles. El comodín de fish da las rutas tal cual.
set -l candidatos $sdk/build-tools/*/apksigner
set firmador $candidatos[-1]
if test -z "$firmador"; or not test -x "$firmador"
    echo "No encuentro apksigner en $sdk/build-tools. Instálalo con: sdkmanager \"build-tools;36.0.0\""
    exit 1
end
$firmador sign --ks $clave --ks-key-alias fenix --out $salida $argv[1]
and $firmador verify $salida
and echo "Firmado: $salida. Súbelo a GitHub (ver publicar/LEEME.md, «APK para GitHub»)."

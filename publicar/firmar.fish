#!/usr/bin/env fish
# Firma el AAB de Fénix con tu clave de subida y lo verifica.
# Uso:  fish publicar/firmar.fish ~/Descargas/fenix-1.0.0.aab
set clave ~/fenix-subida.jks
if test (count $argv) -ne 1; or not test -e $argv[1]
    echo "Uso: fish publicar/firmar.fish <archivo.aab>"
    exit 1
end
if not test -e $clave
    echo "No encuentro $clave. Créala primero con: fish publicar/crear-clave.fish"
    exit 1
end
jarsigner -keystore $clave $argv[1] fenix
and jarsigner -verify $argv[1]
and echo "Firmado. Ya puedes subir $argv[1] a Play Console."

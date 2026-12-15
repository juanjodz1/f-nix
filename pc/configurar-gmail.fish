#!/usr/bin/env fish
# Le da a Fénix acceso a tu Gmail para enviar correos (siempre después de que digas «sí»).
# La dirección y la contraseña de aplicación se guardan en el llavero de GNOME, no en archivos.
# Se puede correr otra vez para cambiarlas.
# Uso: fish ~/f-nix/pc/configurar-gmail.fish
#
# Antes: en tu cuenta de Google activa la verificación en dos pasos y crea una contraseña de aplicación
# en https://myaccount.google.com/apppasswords (son 16 letras). No es tu contraseña normal.

if not command -q secret-tool
    echo "Falta secret-tool. Instálalo con:  sudo pacman -S libsecret"
    exit 1
end

read -P "Tu dirección de Gmail: " correo
set correo (string trim -- $correo)
if not string match -qr '^[^@ ]+@[^@ ]+\.[^@ ]+$' -- $correo
    echo "Eso no parece una dirección de correo. No guardé nada."
    exit 1
end

read -s -P "Contraseña de aplicación (no se ve al escribir): " clave
echo
# Google la muestra en grupos de 4 con espacios: se guardan solo las letras.
set clave (string replace -a ' ' '' -- $clave)
if test (string length -- $clave) -ne 16
    echo "La contraseña de aplicación tiene 16 letras y esta tiene "(string length -- $clave)". No guardé nada."
    exit 1
end

printf '%s' $correo | secret-tool store --label='Fénix: dirección de Gmail' aplicacion fenix servicio gmail-cuenta
or begin; echo "No pude guardar la dirección en el llavero. Copia el error y pásamelo."; exit 1; end
printf '%s' $clave | secret-tool store --label='Fénix: contraseña de aplicación de Gmail' aplicacion fenix servicio gmail-clave
or begin; echo "No pude guardar la contraseña en el llavero. Copia el error y pásamelo."; exit 1; end
set -e clave

echo "Listo. Fénix ya puede enviar correos desde $correo (siempre te pregunta antes)."

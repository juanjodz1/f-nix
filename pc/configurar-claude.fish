#!/usr/bin/env fish
# Le da a Fénix la clave de la API de Claude, para que pueda usar el navegador por ti («usa el navegador para…»).
# La clave se guarda en el llavero de GNOME, no en archivos. Se puede correr otra vez para cambiarla.
# Uso: fish ~/f-nix/pc/configurar-claude.fish
#
# Antes: entra a https://console.anthropic.com, crea una cuenta, pon saldo y crea una clave en «API Keys»
# (empieza por sk-ant-). Te recomiendo poner un límite de gasto mensual en «Limits» (por ejemplo 10 dólares):
# cada tarea del navegador cuesta centavos, pero así nunca te llevas una sorpresa.

if not command -q secret-tool
    echo "Falta secret-tool. Instálalo con:  sudo pacman -S libsecret"
    exit 1
end

read -s -P "Clave de la API de Claude (no se ve al escribir): " clave
echo
set clave (string trim -- $clave)
set clave (string replace -a ' ' '' -- $clave)
if not string match -q 'sk-ant-*' -- $clave
    echo "Esa clave no empieza por sk-ant-. Cópiala otra vez desde console.anthropic.com. No guardé nada."
    set -e clave
    exit 1
end

printf '%s' $clave | secret-tool store --label='Fénix: clave de la API de Claude' aplicacion fenix servicio claude-api
or begin; set -e clave; echo "No pude guardar la clave en el llavero. Copia el error y pásamelo."; exit 1; end
set -e clave

if not test -x /usr/bin/chromium; and not test -x /usr/bin/google-chrome-stable
    echo "Ojo: no encontré Chromium. Instálalo con:  sudo pacman -S chromium"
end
echo "Listo. Reinicia Fénix y dile, por ejemplo: «usa el navegador para ver el precio del dólar hoy»."

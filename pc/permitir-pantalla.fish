#!/usr/bin/env fish
# Borra el «No» que GNOME guardó para la foto de pantalla de Fénix, para que la próxima vez vuelva a preguntar.
# Uso: fish ~/f-nix/pc/permitir-pantalla.fish
set salida (gdbus call --session --dest org.freedesktop.impl.portal.PermissionStore \
    --object-path /org/freedesktop/impl/portal/PermissionStore \
    --method org.freedesktop.impl.portal.PermissionStore.DeletePermission screenshot screenshot '' 2>&1)
if test $status -eq 0
    echo "Listo: la próxima vez que me preguntes por la pantalla, GNOME te pregunta otra vez. Dale «Permitir»."
else if string match -q '*No entry*' -- $salida; or string match -q '*not found*' -- $salida
    echo "GNOME no tenía guardado ningún «No» para Fénix."
else
    echo "No pude cambiar el permiso. Copia esto y pásamelo:"
    echo $salida
    exit 1
end

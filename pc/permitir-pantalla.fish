#!/usr/bin/env fish
# Le da a Fénix permiso de GNOME para tomar fotos de la pantalla (lo corres tú: es tu «sí»).
# GNOME reconoce a Fénix por cómo arrancó (desde la terminal, o desde fenix.desktop al iniciar sesión), así que el
# permiso se guarda para cada nombre con que puede verlo. Sin esto, cuando Fénix esconde sus ventanas para trabajar,
# GNOME no puede preguntarte y contesta «no».
# Uso: fish ~/f-nix/pc/permitir-pantalla.fish   (mejor con Fénix abierto)
set nombres ''
set pid (pgrep -f com.fenixasistente.pc.MainKt | head -1)
if test -n "$pid"
    # p. ej. «0::/user.slice/user-1000.slice/user@1000.service/app.slice/app-gnome-fenix-1234.scope»
    set unidad (string match -r 'app-[^/]+\.(?:scope|service)' < /proc/$pid/cgroup)[1]
    if test -n "$unidad"
        echo "Fénix corre en: $unidad"
        set tallo (string replace -r '^app-' '' -- $unidad | string replace -r '\.(scope|service)$' '' | string replace -r '(@[^@]*|-[0-9]+)$' '')
        set nombres $nombres $tallo
        # Sin el lanzador («gnome-fenix» → «fenix»).
        set sin (string replace -r '^[^-]+-' '' -- $tallo)
        test "$sin" != "$tallo"; and set nombres $nombres $sin
    end
else
    echo "Fénix no está abierto; doy permiso a «fenix» por si arranca con la sesión."
    set nombres $nombres fenix gnome-fenix
end
set fallo 0
for n in $nombres
    set salida (gdbus call --session --dest org.freedesktop.impl.portal.PermissionStore \
        --object-path /org/freedesktop/impl/portal/PermissionStore \
        --method org.freedesktop.impl.portal.PermissionStore.SetPermission screenshot true screenshot "$n" "['yes']" 2>&1)
    if test $status -eq 0
        echo "Permiso dado a «$n»."
    else
        echo "No pude dar permiso a «$n»: $salida"
        set fallo 1
    end
end
if test $fallo -eq 0
    echo "Listo: pídeme otra vez lo de la pantalla."
else
    echo "Copia todo esto y pásamelo."
    exit 1
end

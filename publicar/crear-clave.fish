#!/usr/bin/env fish
# Crea UNA sola vez la clave de subida de Fénix en ~/fenix-subida.jks.
# keytool pide las contraseñas por teclado: nunca las escribas en un comando ni las pegues en ningún chat.
set clave ~/fenix-subida.jks
if test -e $clave
    echo "Ya existe $clave. No la sobrescribo: si la pierdes o la cambias, Play no aceptará tus subidas."
    exit 1
end
keytool -genkeypair -v -keystore $clave -alias fenix -keyalg RSA -keysize 4096 -validity 10000
and chmod 600 $clave
and echo "Listo: $clave. Haz DOS copias de seguridad (p. ej. una USB y tu nube) y guarda la contraseña en un gestor de contraseñas."

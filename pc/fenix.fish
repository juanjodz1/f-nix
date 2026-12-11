#!/usr/bin/env fish
# Abre Fénix para PC. Uso: fish pc/fenix.fish   (desde cualquier carpeta)
set repo (path resolve (status dirname)/..)
cd $repo; or exit 1
# Gradle configura también la app Android: necesita saber dónde está el SDK.
if not test -e local.properties
    echo "sdk.dir=$HOME/Android/Sdk" > local.properties
    echo "Creé local.properties con sdk.dir=$HOME/Android/Sdk"
end
# Nombres de archivo con ñ, tildes o emojis (etapa 5): Java solo los maneja si el idioma del sistema es UTF-8.
# (Se mira `env`: fish se pone su propio LC_CTYPE sin exportarlo, y Java no lo ve.)
if not env | string match -qir '^(LC_ALL|LC_CTYPE|LANG)=.*utf-?8'
    set -gx LC_ALL C.UTF-8
end
exec ./gradlew -q --console=plain :pc:run

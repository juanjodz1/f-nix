#!/usr/bin/env fish
# Abre Fénix para PC. Uso: fish pc/fenix.fish   (desde cualquier carpeta)
set repo (path resolve (status dirname)/..)
cd $repo; or exit 1
# Gradle configura también la app Android: necesita saber dónde está el SDK.
if not test -e local.properties
    echo "sdk.dir=$HOME/Android/Sdk" > local.properties
    echo "Creé local.properties con sdk.dir=$HOME/Android/Sdk"
end
exec ./gradlew -q --console=plain :pc:run

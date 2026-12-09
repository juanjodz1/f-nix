#!/usr/bin/env fish
# Compila llama-server (llama.cpp) con Vulkan para Fénix en el PC.
# Vulkan y no CUDA: las versiones nuevas de CUDA ya no compilan para la GTX 1070 (Pascal).
# Uso: fish ~/f-nix/pc/instalar-llama.fish
set repo (path resolve (status dirname)/..)
set fuente $repo/app/src/main/cpp/llama.cpp
set obra $HOME/.cache/fenix/llama
set destino $HOME/.local/share/fenix/llama

echo "1/4 · Paquetes necesarios (te pedirá tu contraseña)…"
sudo pacman -S --needed cmake gcc make vulkan-headers vulkan-icd-loader shaderc spirv-headers; or begin
    echo "No pude instalar los paquetes. Copia el error y pásamelo."; exit 1
end

echo "2/4 · Código de llama.cpp (unos 45 MB)…"
# Solo la versión que usa Fénix, sin toda la historia (que pesa cientos de MB).
git -C $repo submodule update --init --depth 1 --progress app/src/main/cpp/llama.cpp; or begin
    echo "No pude bajar llama.cpp. Copia el error y pásamelo."; exit 1
end

echo "3/4 · Compilando (unos minutos)…"
rm -f $obra/CMakeCache.txt  # por si un intento anterior quedó a medias
cmake -B $obra -S $fuente -DCMAKE_BUILD_TYPE=Release -DGGML_VULKAN=ON -DLLAMA_BUILD_SERVER=ON -DLLAMA_CURL=OFF -DBUILD_SHARED_LIBS=OFF; or exit 1
cmake --build $obra --target llama-server -j6; or exit 1

echo "4/4 · Copiando a $destino…"
mkdir -p $destino
cp $obra/bin/llama-server $destino/llama-server; or exit 1
echo "Listo. Ahora abre Fénix: fish $repo/pc/fenix.fish"

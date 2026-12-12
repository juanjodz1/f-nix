#!/usr/bin/env fish
# Instala la voz de Fénix en el PC: whisper-server (oír), Piper (hablar) y Vosk («Fénix, despierta»).
# Todo queda en ~/.local/share/fenix/voz. Se puede correr otra vez: salta lo que ya está bien.
# Uso: fish ~/f-nix/pc/instalar-voz.fish
set obra $HOME/.cache/fenix/whisper.cpp
set voz $HOME/.local/share/fenix/voz

function fallo
    echo "$argv[1] Copia el error y pásamelo."
    exit 1
end

# bajar URL ARCHIVO SHA256: baja (o termina de bajar) y revisa que llegó entero.
function bajar
    set url $argv[1]; set archivo $argv[2]; set sha $argv[3]
    if test -f $archivo; and echo "$sha  $archivo" | sha256sum -c --quiet - 2>/dev/null
        echo "   ya estaba: "(path basename $archivo)
        return 0
    end
    echo "   bajando "(path basename $archivo)"…"
    curl -L --fail -# -C - -o $archivo $url; or begin
        # Si el servidor no acepta continuar, empezar de cero una vez.
        rm -f $archivo
        curl -L --fail -# -o $archivo $url; or return 1
    end
    echo "$sha  $archivo" | sha256sum -c --quiet -; or begin
        rm -f $archivo
        echo "   el archivo llegó dañado; lo borré."
        return 1
    end
end

echo "1/4 · Paquetes necesarios (te pedirá tu contraseña)…"
if test "$FENIX_SIN_PACMAN" = 1
    echo "   (saltado)"
else
    # Solo los que faltan: no se actualiza nada que ya tengas (PipeWire, por ejemplo, ya lo usa GNOME; actualizarlo
    # suelto rompe pipewire-pulse y compañía). pacman -T lista los que no están instalados.
    set faltan (pacman -T cmake gcc make git vulkan-headers vulkan-icd-loader shaderc spirv-headers pipewire libarchive)
    if test (count $faltan) -eq 0
        echo "   ya tienes todo"
    else
        echo "   faltan: $faltan"
        sudo pacman -S --needed $faltan; or fallo "No pude instalar los paquetes. Si dice que se rompen dependencias, primero actualiza todo con: sudo pacman -Syu  (y reinicia) y vuelve a correr este instalador."
    end
end

echo "2/4 · Compilando whisper-server (unos minutos)…"
if not test -d $obra/.git
    rm -rf $obra
    git clone --depth 1 --branch v1.9.6 --progress https://github.com/ggml-org/whisper.cpp $obra; or fallo "No pude bajar whisper.cpp."
end
rm -f $obra/build/CMakeCache.txt  # por si un intento anterior quedó a medias
cmake -B $obra/build -S $obra -DCMAKE_BUILD_TYPE=Release -DGGML_VULKAN=ON -DBUILD_SHARED_LIBS=OFF -DWHISPER_BUILD_EXAMPLES=ON -DWHISPER_BUILD_SERVER=ON -DWHISPER_BUILD_TESTS=OFF -DWHISPER_SDL2=OFF; or fallo "No pude preparar la compilación."
cmake --build $obra/build --target whisper-server -j6; or fallo "No pude compilar whisper-server."
mkdir -p $voz
# Copia y cambia de nombre: así funciona aunque Fénix tenga whisper-server abierto («Text file busy»).
cp $obra/build/bin/whisper-server $voz/whisper-server.nuevo; and mv -f $voz/whisper-server.nuevo $voz/whisper-server; or fallo "No pude copiar whisper-server."

echo "3/4 · Bajando modelos (unos 900 MB la primera vez)…"
bajar https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin $voz/ggml-large-v3-turbo-q5_0.bin 394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2; or fallo "No pude bajar el modelo de whisper."

set hf https://huggingface.co/rhasspy/piper-voices/resolve/v1.0.0/es/es_MX/claude/high
bajar $hf/es_MX-claude-high.onnx $voz/es_MX-claude-high.onnx 3ef40a71ea63852cd8ab7e6fa7d2ecdcfa67a0b47c9c48e3f10e02ee02083ea0; or fallo "No pude bajar la voz."
bajar $hf/es_MX-claude-high.onnx.json $voz/es_MX-claude-high.onnx.json 1afc81f703c0e4cb3b4d7c0dca096b8b54a98806807f0170cf5eb5557723c12d; or fallo "No pude bajar la voz."

# Voces de los otros idiomas (italiano, francés, inglés). La francesa suena a 44100 Hz; Fénix lo lee del .json.
set hf https://huggingface.co/rhasspy/piper-voices/resolve/v1.0.0
bajar $hf/it/it_IT/paola/medium/it_IT-paola-medium.onnx $voz/it_IT-paola-medium.onnx 6fc918b5a0ea6137382833dddfa567bffbe6a5060c02043c87192ee59c04210c; or fallo "No pude bajar la voz italiana."
bajar $hf/it/it_IT/paola/medium/it_IT-paola-medium.onnx.json $voz/it_IT-paola-medium.onnx.json aea19c0a7fce29fbc359b93f10e7902854401e4c95ae2ea328ae516b15d296cf; or fallo "No pude bajar la voz italiana."
bajar $hf/fr/fr_FR/tom/medium/fr_FR-tom-medium.onnx $voz/fr_FR-tom-medium.onnx bf65074ccdeeeeaa832e75edb1c0a513c01c9a972bdf085ff8a6e71ea234fd41; or fallo "No pude bajar la voz francesa."
bajar $hf/fr/fr_FR/tom/medium/fr_FR-tom-medium.onnx.json $voz/fr_FR-tom-medium.onnx.json 2f7f885ad5a0aad802e3cc24e4f57239febdcb142b4876de5d238094674361cc; or fallo "No pude bajar la voz francesa."
bajar $hf/en/en_US/ryan/high/en_US-ryan-high.onnx $voz/en_US-ryan-high.onnx b3990d7606e183ec8dbfba70a4607074f162de1a0c412e0180d1ff60bb154eca; or fallo "No pude bajar la voz inglesa."
bajar $hf/en/en_US/ryan/high/en_US-ryan-high.onnx.json $voz/en_US-ryan-high.onnx.json c6d3b98f08315cb4bebf0d49d50fc4ff491b503c64b940cd3d5ca28543b48011; or fallo "No pude bajar la voz inglesa."

bajar https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz $voz/piper.tar.gz a50cb45f355b7af1f6d758c1b360717877ba0a398cc8cbe6d2a7a3a26e225992; or fallo "No pude bajar Piper."
# La marca .listo se pone solo si la descompresión terminó entera (binario, librerías y espeak-ng-data).
if not test -f $voz/piper/.listo
    rm -rf $voz/piper
    bsdtar -xf $voz/piper.tar.gz -C $voz; or fallo "No pude descomprimir Piper."
    touch $voz/piper/.listo
end

bajar https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip $voz/vosk.zip 09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f; or fallo "No pude bajar el modelo de Vosk."
if not test -f $voz/vosk/.listo
    rm -rf $voz/vosk
    mkdir -p $voz/vosk
    bsdtar -xf $voz/vosk.zip -C $voz/vosk; or fallo "No pude descomprimir Vosk."
    touch $voz/vosk/.listo
end

echo "4/4 · Listo. Cierra Fénix (⚙ → Cerrar Fénix) y vuelve a abrirlo."

cmake_minimum_required(VERSION 3.22.1)
project(jarvis_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Solo la librería de llama.cpp: nada de ejemplos, pruebas ni servidor.
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL        OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS    OFF CACHE BOOL "" FORCE)

# CPU del Motorola Edge 50 Fusion (Cortex-A78 + A55): NEON + dotprod + fp16. No tiene i8mm.
set(GGML_NATIVE       OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
set(GGML_OPENMP       OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE    ON  CACHE BOOL "" FORCE)

add_subdirectory(llama.cpp build-llama)

add_library(jarvis_llama SHARED jarvis_llama.cpp)
target_link_libraries(jarvis_llama llama android log)
target_compile_options(jarvis_llama PRIVATE -O3)

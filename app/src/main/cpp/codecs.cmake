# SPDX-License-Identifier: GPL-3.0-or-later
# Los decodificadores de Opus (libopus) y de AAC (faad2), como bibliotecas estáticas: los usan
# decoder.cpp en la aplicación y las pruebas en el ordenador. TOP es la carpeta del proyecto.
#
# De libopus se guarda solo lo que decodifica (celt, silk con su versión en coma flotante, src e
# include), sin las redes neuronales de dnn/, que están apagadas aquí como en su compilación por
# omisión. Las listas de archivos se leen de sus propios *.mk.

set(OPUS ${TOP}/third_party/opus-1.6.1)
set(FAAD ${TOP}/third_party/faad2-2.11.4)

# The files of the variable NAME in one of libopus's *.mk («NAME = a.c \ b.c …»)
function(opus_sources out mk name)
  file(READ ${OPUS}/${mk} text)
  string(REGEX MATCH "\n${name} = ([^\n]*\\\\\n)*[^\n]*" block "\n${text}")
  string(REGEX REPLACE "\n${name} = " "" block "${block}")
  string(REGEX REPLACE "[\\\\\n\t ]+" ";" block "${block}")
  set(files)
  foreach(f ${block})
    if(f)
      list(APPEND files ${OPUS}/${f})
    endif()
  endforeach()
  if(NOT files)
    message(FATAL_ERROR "no ${name} in ${mk}")
  endif()
  set(${out} ${files} PARENT_SCOPE)
endfunction()

opus_sources(celt celt_sources.mk CELT_SOURCES)
opus_sources(silk silk_sources.mk SILK_SOURCES)
opus_sources(silk_float silk_sources.mk SILK_SOURCES_FLOAT)
opus_sources(opus_src opus_sources.mk OPUS_SOURCES)
opus_sources(opus_float opus_sources.mk OPUS_SOURCES_FLOAT)

add_library(opus STATIC ${celt} ${silk} ${silk_float} ${opus_src} ${opus_float})
target_include_directories(opus PUBLIC ${OPUS}/include)
target_include_directories(opus PRIVATE ${OPUS}/celt ${OPUS}/silk ${OPUS}/silk/float ${OPUS}/src)
# Como su CMakeLists.txt por omisión: en coma flotante, con arreglos de longitud variable
target_compile_definitions(opus PRIVATE OPUS_BUILD VAR_ARRAYS HAVE_LRINT HAVE_LRINTF ENABLE_HARDENING)
target_compile_options(opus PRIVATE -O2 -w)
set_target_properties(opus PROPERTIES C_STANDARD 99 POSITION_INDEPENDENT_CODE ON)

# faad2, with the fixed definitions of its CMakeLists.txt (only the library, not its faad program)
file(GLOB faad_sources ${FAAD}/libfaad/*.c ${FAAD}/libfaad/codebook/*.c)
add_library(faad STATIC ${faad_sources})
target_include_directories(faad PUBLIC ${FAAD}/include)
target_include_directories(faad PRIVATE ${FAAD}/libfaad)
target_compile_definitions(faad PRIVATE HAVE_INTTYPES_H=1 HAVE_MEMCPY=1 HAVE_STRING_H=1 HAVE_STRINGS_H=1
                           HAVE_SYS_STAT_H=1 HAVE_SYS_TYPES_H=1 HAVE_LRINTF=1 APPLY_DRC PACKAGE_VERSION="2.11.4")
target_compile_options(faad PRIVATE -O2 -w)
set_target_properties(faad PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_link_libraries(faad PUBLIC m)

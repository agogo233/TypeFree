# SPDX-FileCopyrightText: 2015 - 2024 Rime community
# SPDX-License-Identifier: GPL-3.0-or-later

option(TYPEFREE_ENABLE_OCTAGRAM "Enable BSD-3-Clause librime-octagram plugin" ON)

if(TYPEFREE_ENABLE_OCTAGRAM)
  set(_octagram_license_file "${CMAKE_SOURCE_DIR}/librime-octagram/LICENSE")
  if(NOT EXISTS "${_octagram_license_file}")
    message(FATAL_ERROR "librime-octagram/LICENSE not found; run fetch_librime_deps before building with TYPEFREE_ENABLE_OCTAGRAM=ON")
  endif()
  file(READ "${_octagram_license_file}" _octagram_license_text)
  string(FIND "${_octagram_license_text}" "GNU GENERAL PUBLIC LICENSE" _octagram_gpl_pos)
  string(FIND "${_octagram_license_text}" "Redistribution and use in source and binary forms" _octagram_bsd_pos)
  if(NOT _octagram_gpl_pos EQUAL -1 OR _octagram_bsd_pos EQUAL -1)
    message(FATAL_ERROR "Refusing to link non-BSD librime-octagram! Refresh librime-octagram to BSD-3-Clause commit 57d18b9f via fetch_librime_deps.")
  endif()
  set(RIME_PLUGINS librime-lua librime-octagram librime-predict)
  # Ensure Windows copied plugin mirrors the refreshed BSD-3-Clause source
  if(WIN32 AND EXISTS "${CMAKE_SOURCE_DIR}/librime/plugins/librime-octagram/LICENSE")
    file(READ "${CMAKE_SOURCE_DIR}/librime/plugins/librime-octagram/LICENSE" _staged_octagram_license)
    string(FIND "${_staged_octagram_license}" "GNU GENERAL PUBLIC LICENSE" _staged_gpl_pos)
    if(NOT _staged_gpl_pos EQUAL -1)
      file(REMOVE_RECURSE "${CMAKE_SOURCE_DIR}/librime/plugins/librime-octagram")
    endif()
  endif()
else()
  set(RIME_PLUGINS librime-lua librime-predict)
  if(EXISTS "${CMAKE_SOURCE_DIR}/librime/plugins/librime-octagram")
    file(REMOVE_RECURSE "${CMAKE_SOURCE_DIR}/librime/plugins/librime-octagram")
  endif()
endif()

file(MAKE_DIRECTORY "${CMAKE_SOURCE_DIR}/librime/plugins")

foreach(plugin ${RIME_PLUGINS})
  if(NOT EXISTS "${CMAKE_SOURCE_DIR}/librime/plugins/${plugin}")
    if(WIN32)
      file(COPY "${CMAKE_SOURCE_DIR}/${plugin}"
           DESTINATION "${CMAKE_SOURCE_DIR}/librime/plugins")
    else()
      file(CREATE_LINK "${CMAKE_SOURCE_DIR}/${plugin}"
           "${CMAKE_SOURCE_DIR}/librime/plugins/${plugin}" COPY_ON_ERROR SYMBOLIC)
    endif()
  endif()
endforeach()

if(NOT EXISTS "${CMAKE_SOURCE_DIR}/librime/plugins/librime-lua/thirdparty")
  if(WIN32)
    file(MAKE_DIRECTORY "${CMAKE_SOURCE_DIR}/librime/plugins/librime-lua/thirdparty")
    file(COPY "${CMAKE_SOURCE_DIR}/librime-lua-deps/"
         DESTINATION "${CMAKE_SOURCE_DIR}/librime/plugins/librime-lua/thirdparty")
  else()
    file(CREATE_LINK "${CMAKE_SOURCE_DIR}/librime-lua-deps"
         "${CMAKE_SOURCE_DIR}/librime/plugins/librime-lua/thirdparty"
         COPY_ON_ERROR SYMBOLIC)
  endif()
endif()

set(BUILD_TEST OFF CACHE BOOL "" FORCE)
set(BUILD_SAMPLE OFF CACHE BOOL "" FORCE)
set(BUILD_DATA OFF CACHE BOOL "" FORCE)
set(BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(BUILD_SEPARATE_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_EXTERNAL_PLUGINS OFF CACHE BOOL "" FORCE)
set(BUILD_STATIC ON CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(BUILD_MERGED_PLUGINS ON CACHE BOOL "" FORCE)

add_subdirectory(librime)

if(NOT MSVC)
  target_compile_options(
    rime PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=." "-Wno-error=deprecated-declarations")
endif()

set_target_properties(rime PROPERTIES
  VERSION ""
  SOVERSION ""
  LIBRARY_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}"
)

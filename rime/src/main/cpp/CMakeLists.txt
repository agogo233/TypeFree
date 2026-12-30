# SPDX-FileCopyrightText: 2015 - 2026 Rime community / TypeFree v2.7
# SPDX-License-Identifier: GPL-3.0-or-later

cmake_minimum_required(VERSION 3.22.1)

if(POLICY CMP0091)
  cmake_policy(SET CMP0091 NEW)
endif()
set(CMAKE_POLICY_DEFAULT_CMP0091 NEW)

if(WIN32 AND NOT MINGW AND NOT DEFINED CMAKE_MSVC_RUNTIME_LIBRARY)
  set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>" CACHE STRING "MSVC runtime library" FORCE)
endif()

project(typefree_rime VERSION 2.7.0 LANGUAGES C CXX)

if(MSVC)
  set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>" CACHE STRING "MSVC runtime library" FORCE)
endif()

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(ANDROID)
  add_link_options("LINKER:--build-id=none" "LINKER:--strip-debug" "LINKER:--gc-sections")
elseif(APPLE)
  set(CMAKE_MACOSX_RPATH ON)
elseif(MSVC)
  add_compile_options(
    "$<$<COMPILE_LANG_AND_ID:C,MSVC>:/utf-8>"
    "$<$<COMPILE_LANG_AND_ID:CXX,MSVC>:/utf-8;/Zc:__cplusplus>"
  )
  add_compile_definitions(_CRT_SECURE_NO_WARNINGS NOMINMAX WIN32_LEAN_AND_MEAN)
endif()

# Ensure upstream librime & dependencies are fetched before configuring subdirectories
if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/librime/CMakeLists.txt")
  if(WIN32 AND NOT MINGW)
    message(STATUS "Fetching upstream librime & dependencies via fetch_librime_deps.ps1...")
    execute_process(
      COMMAND powershell -NoProfile -ExecutionPolicy Bypass -File "${CMAKE_CURRENT_SOURCE_DIR}/fetch_librime_deps.ps1"
      WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
      RESULT_VARIABLE FETCH_RES
    )
  else()
    message(STATUS "Fetching upstream librime & dependencies via fetch_librime_deps.sh...")
    execute_process(
      COMMAND bash "${CMAKE_CURRENT_SOURCE_DIR}/fetch_librime_deps.sh"
      WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
      RESULT_VARIABLE FETCH_RES
    )
  endif()
  if(NOT FETCH_RES EQUAL 0)
    message(FATAL_ERROR "Failed to fetch upstream librime dependencies")
  endif()
endif()

# Always sync tracked TypeFree librime C++ overlays (patches/librime/** -> librime/**)
# even when librime/ already exists on a reused build machine or CI cache.
# Using CONFIGURE_DEPENDS + SHA-256 comparison triggers incremental recompilation
# whenever any tracked patch changes while preserving mtimes when unchanged.
set(_TF_LIBRIME_PATCH_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/patches/librime")
if(EXISTS "${_TF_LIBRIME_PATCH_ROOT}")
  file(GLOB_RECURSE _TF_LIBRIME_PATCH_FILES
    CONFIGURE_DEPENDS
    RELATIVE "${_TF_LIBRIME_PATCH_ROOT}"
    "${_TF_LIBRIME_PATCH_ROOT}/*"
  )
  foreach(_tf_patch_rel IN LISTS _TF_LIBRIME_PATCH_FILES)
    set(_tf_patch_src "${_TF_LIBRIME_PATCH_ROOT}/${_tf_patch_rel}")
    set(_tf_patch_dst "${CMAKE_CURRENT_SOURCE_DIR}/librime/${_tf_patch_rel}")
    if(IS_DIRECTORY "${_tf_patch_src}")
      continue()
    endif()
    set(_tf_need_copy TRUE)
    if(EXISTS "${_tf_patch_dst}")
      file(SHA256 "${_tf_patch_src}" _tf_src_sha)
      file(SHA256 "${_tf_patch_dst}" _tf_dst_sha)
      if(_tf_src_sha STREQUAL _tf_dst_sha)
        set(_tf_need_copy FALSE)
      endif()
    endif()
    if(_tf_need_copy)
      get_filename_component(_tf_dst_dir "${_tf_patch_dst}" DIRECTORY)
      file(MAKE_DIRECTORY "${_tf_dst_dir}")
      configure_file("${_tf_patch_src}" "${_tf_patch_dst}" COPYONLY)
      message(STATUS "[typefree-overlay] synced patches/librime/${_tf_patch_rel} -> librime/${_tf_patch_rel}")
    endif()
  endforeach()
endif()

set(CMAKE_MODULE_PATH "${CMAKE_CURRENT_SOURCE_DIR}/cmake" ${CMAKE_MODULE_PATH})

# Static build for all third-party dependencies (glog, yaml-cpp, snappy, leveldb, marisa, opencc)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)

include(Boost)

set(WITH_GFLAGS OFF CACHE BOOL "Use gflags" FORCE)
set(WITH_GTEST OFF CACHE BOOL "Use googletest" FORCE)
set(WITH_UNWIND none CACHE STRING "unwind driver" FORCE)
add_subdirectory(librime/deps/glog)
if(NOT MSVC)
  target_compile_options(
    glog_internal PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")
endif()

set(YAML_MSVC_SHARED_RT OFF CACHE BOOL "" FORCE)
set(YAML_CPP_BUILD_CONTRIB OFF CACHE BOOL "" FORCE)
set(YAML_CPP_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(YAML_CPP_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(YAML_CPP_INSTALL OFF CACHE BOOL "" FORCE)
add_subdirectory(librime/deps/yaml-cpp)

set(SNAPPY_MSVC_STATIC_RUNTIME ON CACHE BOOL "" FORCE)
set(SNAPPY_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(SNAPPY_BUILD_BENCHMARKS OFF CACHE BOOL "" FORCE)
set(SNAPPY_INSTALL OFF CACHE BOOL "" FORCE)
add_subdirectory(snappy)

set(HAVE_SNAPPY TRUE CACHE BOOL "" FORCE)
set(LEVELDB_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LEVELDB_BUILD_BENCHMARKS OFF CACHE BOOL "" FORCE)
set(LEVELDB_INSTALL OFF CACHE BOOL "" FORCE)
add_subdirectory(librime/deps/leveldb)

set(ENABLE_TOOLS OFF CACHE BOOL "" FORCE)
add_subdirectory(librime/deps/marisa-trie)
if(NOT MSVC)
  target_compile_options(
    marisa PRIVATE "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")
endif()

set(LIBMARISA marisa CACHE FILEPATH "" FORCE)
set(USE_SYSTEM_MARISA ON CACHE BOOL "" FORCE)
set(BUILD_DOCUMENTATION OFF CACHE BOOL "" FORCE)
add_subdirectory(librime/deps/opencc)
include(OpenccWorkarounds)

set(X11Keysym "${CMAKE_SOURCE_DIR}/librime/include")
include_directories("${X11Keysym}")

# Build upstream librime (librime.so / librime.dylib / rime.dll) + merged plugins
include(Rime)

find_package(Opencc REQUIRED)
if(ANDROID)
  find_library(ANDROID_LOG_LIB log)
elseif(DEFINED JNI_INCLUDE_DIRS)
  message(STATUS "Using explicit JNI_INCLUDE_DIRS: ${JNI_INCLUDE_DIRS}")
else()
  find_package(JNI COMPONENTS JVM REQUIRED)
endif()

# Build thin JNI bridge (librime_jni.so / librime_jni.dylib / rime_jni.dll) over librime C API (rime_get_api())
add_library(rime_jni SHARED rime_jni.cpp)
if(WIN32 AND NOT MINGW)
  target_compile_definitions(rime_jni PRIVATE RIME_IMPORTS)
endif()
if(TYPEFREE_ENABLE_OCTAGRAM)
  target_compile_definitions(rime_jni PRIVATE TYPEFREE_ENABLE_OCTAGRAM=1)
endif()
target_include_directories(rime_jni PRIVATE
  "${CMAKE_BINARY_DIR}/librime/src"
  "${CMAKE_SOURCE_DIR}/librime/src"
  "${Opencc_INCLUDE_PATH}"
  $<$<NOT:$<BOOL:${ANDROID}>>:${JNI_INCLUDE_DIRS}>
)
target_link_libraries(rime_jni
  rime
  ${Opencc_LIBRARY}
  $<$<BOOL:${ANDROID}>:${ANDROID_LOG_LIB}>
)
if(APPLE)
  set_target_properties(rime rime_jni PROPERTIES
    BUILD_RPATH "@loader_path"
    INSTALL_RPATH "@loader_path"
    LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
  )
elseif(MINGW)
  set_target_properties(rime rime_jni PROPERTIES
    PREFIX ""
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
    LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
    ARCHIVE_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
  )
  target_link_options(rime PRIVATE
    -Wl,--gc-sections
    -static
    -static-libgcc
    -static-libstdc++
    -Wl,-Bstatic -lstdc++ -lwinpthread
  )
  target_link_options(rime_jni PRIVATE
    -Wl,--kill-at,--gc-sections
    -static
    -static-libgcc
    -static-libstdc++
    -Wl,-Bstatic -lstdc++ -lwinpthread
  )
elseif(WIN32)
  set_target_properties(rime rime_jni PROPERTIES
    PREFIX ""
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
    RUNTIME_OUTPUT_DIRECTORY_RELEASE "${CMAKE_BINARY_DIR}"
    RUNTIME_OUTPUT_DIRECTORY_DEBUG "${CMAKE_BINARY_DIR}"
    RUNTIME_OUTPUT_DIRECTORY_RELWITHDEBINFO "${CMAKE_BINARY_DIR}"
    RUNTIME_OUTPUT_DIRECTORY_MINSIZEREL "${CMAKE_BINARY_DIR}"
    LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
    LIBRARY_OUTPUT_DIRECTORY_RELEASE "${CMAKE_BINARY_DIR}"
    ARCHIVE_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}"
    ARCHIVE_OUTPUT_DIRECTORY_RELEASE "${CMAKE_BINARY_DIR}"
  )
endif()

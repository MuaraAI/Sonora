cmake_minimum_required(VERSION 3.22.1)
project(sonora_jni C)

set(MEDIORA_SO_PATH "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libmediora.so")
set(MEDIORA_HEADER_DIR "${CMAKE_SOURCE_DIR}/../../../../../native/mediora_bridge")

add_library(sonora_jni SHARED mediora_jni.c)

target_include_directories(sonora_jni PRIVATE "${MEDIORA_HEADER_DIR}")

if(EXISTS "${MEDIORA_SO_PATH}")
    add_library(mediora SHARED IMPORTED)
    set_target_properties(mediora PROPERTIES IMPORTED_LOCATION "${MEDIORA_SO_PATH}")
    target_compile_definitions(sonora_jni PRIVATE SONORA_HAS_MEDIORA=1)
    target_link_libraries(sonora_jni mediora log)
else()
    message(WARNING "libmediora.so not found for ${ANDROID_ABI} at ${MEDIORA_SO_PATH}. Run native/mediora_bridge/build-android.sh first.")
    target_link_libraries(sonora_jni log)
endif()

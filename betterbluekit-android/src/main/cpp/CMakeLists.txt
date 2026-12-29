cmake_minimum_required(VERSION 3.22.1)
project(betterbluekit_jni C)

add_library(BetterBlueKitC SHARED IMPORTED)
set_target_properties(BetterBlueKitC PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libBetterBlueKitC.so"
)

add_library(betterbluekit_jni SHARED
    betterbluekit_jni.c
)

target_include_directories(betterbluekit_jni PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/include"
)

target_link_options(betterbluekit_jni PRIVATE
    "-Wl,-z,max-page-size=16384"
)

find_library(log-lib log)

target_link_libraries(betterbluekit_jni
    BetterBlueKitC
    ${log-lib}
)

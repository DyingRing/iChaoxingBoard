cmake_minimum_required(VERSION 3.22.1)
project(ichaoxingboard_shell CXX)

add_library(native-lib SHARED src/main/cpp/native-lib.cpp)

include_directories(${CMAKE_CURRENT_SOURCE_DIR}/libnode/include/node)

add_library(libnode SHARED IMPORTED)
set_target_properties(libnode PROPERTIES
    IMPORTED_LOCATION ${CMAKE_CURRENT_SOURCE_DIR}/src/main/jniLibs/${ANDROID_ABI}/libnode.so)

find_library(log-lib log)

target_compile_options(native-lib PRIVATE -std=c++20 -fexceptions)
target_link_libraries(native-lib libnode ${log-lib})

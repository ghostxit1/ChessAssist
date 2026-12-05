cmake_minimum_required(VERSION 3.22.1)
project("ChessAssist" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Stockfish source directory
set(STOCKFISH_SRC_DIR ${CMAKE_SOURCE_DIR}/stockfish)

# Find Stockfish source files
file(GLOB_RECURSE STOCKFISH_SOURCES
    ${STOCKFISH_SRC_DIR}/src/*.cpp
    ${STOCKFISH_SRC_DIR}/src/*.c
)

# Remove main.cpp and any test files from Stockfish
list(FILTER STOCKFISH_SOURCES EXCLUDE REGEX ".*main\\.cpp$")
list(FILTER STOCKFISH_SOURCES EXCLUDE REGEX ".*test.*\\.cpp$")
list(FILTER STOCKFISH_SOURCES EXCLUDE REGEX ".*bench.*\\.cpp$")

# JNI wrapper
set(JNI_WRAPPER ${CMAKE_SOURCE_DIR}/stockfish_jni.cpp)

# Include directories
include_directories(${STOCKFISH_SRC_DIR}/src)

# Create native library
add_library(
    chessassist_jni
    SHARED
    ${STOCKFISH_SOURCES}
    ${JNI_WRAPPER}
)

# Link libraries
target_link_libraries(
    chessassist_jni
    android
    log
    m
)

# Compiler flags for Stockfish
target_compile_options(chessassist_jni PRIVATE
    -O3
    -DNDEBUG
    -DUSE_NNUE
    -DNNUE_EMBEDDING_OFF
    -DIS_64BIT
    -DNO_PREFETCH
    -fvisibility=hidden
    -fvisibility-inlines-hidden
)

# Android-specific flags
if(ANDROID)
    target_compile_options(chessassist_jni PRIVATE -DANDROID)
endif()
cmake_minimum_required(VERSION 3.22.1)

project(prav_ai_native)

include(FetchContent)

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG master
    GIT_SHALLOW TRUE
)

FetchContent_MakeAvailable(llama_cpp)

add_library(
    pravllama
    SHARED
    pravllama.cpp
)

target_compile_features(pravllama PRIVATE cxx_std_17)

find_library(log-lib log)

target_link_libraries(
    pravllama
    PRIVATE
    llama
    ${log-lib}
)

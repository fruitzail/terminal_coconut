cmake_minimum_required(VERSION 3.22)
project(coconut_llm C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(BUILD_SHARED_LIBS ON)
set(LLAMA_BUILD_COMMON OFF)
set(LLAMA_BUILD_TESTS OFF)
set(LLAMA_BUILD_TOOLS OFF)
set(LLAMA_BUILD_EXAMPLES OFF)
set(LLAMA_BUILD_SERVER OFF)
set(GGML_NATIVE OFF)
set(GGML_OPENMP OFF)
set(GGML_LLAMAFILE OFF)
# One small backend per ARM feature level; the best match for the phone's CPU is chosen at runtime.
set(GGML_BACKEND_DL ON)
set(GGML_CPU_ALL_VARIANTS ON)
add_subdirectory(${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/llama.cpp llama.cpp)

add_library(coconut_llm SHARED engine.cpp jni.cpp)
target_link_libraries(coconut_llm llama ggml)
# A program, named like a library so that Android puts it where programs may be started.
add_executable(coconut_root root.c)
set_target_properties(coconut_root PROPERTIES OUTPUT_NAME libcoconut_root SUFFIX .so RUNTIME_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")
add_dependencies(coconut_llm coconut_root)
# The CPU backends are loaded at runtime, so nothing links them; build them alongside.
get_property(all_targets DIRECTORY ${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/llama.cpp/ggml/src PROPERTY BUILDSYSTEM_TARGETS)
foreach(t ${all_targets})
  if(t MATCHES "^ggml-cpu-")
    add_dependencies(coconut_llm ${t})
    # Gradle only packages libraries found in its own output directory.
    set_target_properties(${t} PROPERTIES LIBRARY_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")
  endif()
endforeach()

cmake_minimum_required(VERSION 3.22)
project(kaoripif LANGUAGES CXX)

# Read-only diagnostic engine. Strictly no property writes.
add_library(kaoripif_diagnostic SHARED diagnostic.cpp jni_bridge.cpp)
target_include_directories(kaoripif_diagnostic PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_features(kaoripif_diagnostic PRIVATE cxx_std_20)
target_compile_options(kaoripif_diagnostic PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_options(kaoripif_diagnostic PRIVATE -Wl,--no-undefined)

# In-process property installer. Replaces the calling process's prop_area
# mappings; this is the only target that performs writes.
add_library(kaoripif SHARED installer.cpp installer_jni.cpp)
target_include_directories(kaoripif PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_features(kaoripif PRIVATE cxx_std_20)
target_compile_options(kaoripif PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_options(kaoripif PRIVATE -Wl,--no-undefined)

if(ANDROID)
    target_link_libraries(kaoripif_diagnostic PRIVATE log)
    target_link_libraries(kaoripif PRIVATE log)
endif()

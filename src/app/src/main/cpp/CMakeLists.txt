cmake_minimum_required(VERSION 3.22.1)
project(kaorios_toolbox LANGUAGES CXX)

add_library(kaorios_toolbox SHARED kaorios_toolbox.cpp)
target_compile_features(kaorios_toolbox PRIVATE cxx_std_20)
target_compile_options(kaorios_toolbox PRIVATE
        -Wall
        -Wextra
        -Werror
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections)
target_link_options(kaorios_toolbox PRIVATE -Wl,--gc-sections)

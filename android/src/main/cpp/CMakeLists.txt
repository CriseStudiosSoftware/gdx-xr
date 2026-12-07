cmake_minimum_required(VERSION 3.22.1)
project(gdxxr LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Khronos OpenXR loader for Android (prefab package from the openxr_loader_for_android AAR)
find_package(OpenXR REQUIRED CONFIG)

add_library(gdxxr SHARED gdxxr.cpp)
target_compile_options(gdxxr PRIVATE -Wall -Wextra -Wno-missing-field-initializers -fno-exceptions)
target_link_libraries(gdxxr PRIVATE OpenXR::openxr_loader EGL GLESv3 log)

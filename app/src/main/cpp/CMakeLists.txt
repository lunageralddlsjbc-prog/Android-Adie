cmake_minimum_required(VERSION 3.22.1)
project("adie_native")

add_library(adie_native SHARED native-lib.cpp)

find_library(log-lib log)
target_link_libraries(adie_native ${log-lib})

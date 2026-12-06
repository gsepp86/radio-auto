cmake_minimum_required(VERSION 3.18)
project(fmradio C)

add_library(fmradio SHARED fm.c)

find_library(log-lib log)
target_link_libraries(fmradio ${log-lib})

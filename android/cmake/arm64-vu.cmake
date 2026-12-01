# Loaded by project(PS2Runtime) through CMAKE_PROJECT_PS2Runtime_INCLUDE.
if(NOT ANDROID)
    return()
endif()

# Enable MPEG decoding for the Gradle runner, including existing native build caches.
set(PS2X_ENABLE_FFMPEG ON)

# The project hook runs before ps2EntryRunner exists.
cmake_language(DEFER CALL target_sources ps2EntryRunner PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/../android/cmake/android_output_aspect.cpp")

# The built-in preparation keeps generated VU code apart from the parent checkout's sources.
if(PS2X_ANDROID_GAME_OVERRIDES_DIR)
    if(NOT EXISTS "${PS2X_GAME_SRC_DIR}/../prepared")
        message(FATAL_ERROR "Run 'python prepare_game.py --iso <disc.iso>' from the Android project first.")
    endif()
    file(GLOB drakengard_overrides CONFIGURE_DEPENDS "${PS2X_ANDROID_GAME_OVERRIDES_DIR}/drakengard_*.cpp")
    cmake_language(DEFER CALL target_sources ps2EntryRunner PRIVATE ${drakengard_overrides})
endif()

if(ANDROID_ABI STREQUAL "arm64-v8a")
    file(GLOB vu_programs CONFIGURE_DEPENDS "${PS2X_GAME_SRC_DIR}/vu*_programs_*.cpp")
    set_property(SOURCE
        src/lib/ps2_runtime.cpp
        src/lib/vu/ps2_vu1_native.cpp
        ${vu_programs}
        APPEND PROPERTY INCLUDE_DIRECTORIES "${CMAKE_CURRENT_LIST_DIR}/compat"
    )
endif()

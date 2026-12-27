set(MODERN_IMGUI_SOURCES
    vendor/modern/imgui/imgui.cpp
    vendor/modern/imgui/imgui_draw.cpp
    vendor/modern/imgui/imgui_tables.cpp
    vendor/modern/imgui/imgui_widgets.cpp
    vendor/modern/imgui/backends/imgui_impl_opengl2.cpp
    vendor/modern/framework/elements/button.cpp
    vendor/modern/framework/elements/checkbox.cpp
    vendor/modern/framework/elements/child.cpp
    vendor/modern/framework/elements/colorpicker.cpp
    vendor/modern/framework/elements/draw.cpp
    vendor/modern/framework/elements/dropdown.cpp
    vendor/modern/framework/elements/helpers.cpp
    vendor/modern/framework/elements/keybind.cpp
    vendor/modern/framework/elements/section.cpp
    vendor/modern/framework/elements/slider.cpp
    vendor/modern/framework/elements/textfield.cpp
    vendor/modern/framework/elements/window.cpp
)

add_library(Dev1ceNative SHARED
    src/DllMain.cpp
    src/Logger.cpp
    src/JvmManager.cpp
    src/MinecraftDetector.cpp
    src/NativeBridge.cpp
    src/PayloadLoader.cpp
    src/StreamOverlay.cpp
    src/GuiBridge.cpp
    ${MODERN_IMGUI_SOURCES}
    Dev1ceNative.rc
)

target_include_directories(Dev1ceNative PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include
    ${CMAKE_CURRENT_SOURCE_DIR}/include/jdk
    ${CMAKE_CURRENT_SOURCE_DIR}/include/jdk/win32
    ${CMAKE_CURRENT_SOURCE_DIR}/vendor/modern/imgui
    ${CMAKE_CURRENT_SOURCE_DIR}/vendor/modern
)

target_compile_definitions(Dev1ceNative PRIVATE
    _CRT_SECURE_NO_WARNINGS
    WIN32_LEAN_AND_MEAN
    NOMINMAX
)

if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/payload/dev1ce-named.jar" AND
   EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/payload/dev1ce-srg.jar" AND
   EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/payload/dev1ce-official.jar")
    target_compile_definitions(Dev1ceNative PRIVATE EMBED_PAYLOADS)
endif()

target_link_libraries(Dev1ceNative PRIVATE opengl32 gdi32 user32 advapi32)

set_target_properties(Dev1ceNative PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    OUTPUT_NAME "Dev1ceNative"
)

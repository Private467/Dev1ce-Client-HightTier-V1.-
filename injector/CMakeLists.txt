add_executable(Dev1ce
    src/Main.cpp
    src/Injector.cpp
    src/ProcessUtil.cpp
    src/ConsoleUI.cpp
    Dev1ce.rc
)

target_include_directories(Dev1ce PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include
)

target_compile_definitions(Dev1ce PRIVATE
    _CRT_SECURE_NO_WARNINGS
    WIN32_LEAN_AND_MEAN
)

set_target_properties(Dev1ce PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    OUTPUT_NAME "Dev1ce"
)

if(MSVC)
    target_link_options(Dev1ce PRIVATE "/MANIFESTUAC:level='requireAdministrator' uiAccess='false'")
endif()

target_link_libraries(Dev1ce PRIVATE advapi32)

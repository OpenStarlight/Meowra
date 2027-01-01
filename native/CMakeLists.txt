cmake_minimum_required(VERSION 3.22.1...3.29)

project(Meowra LANGUAGES CXX)

if(NOT ANDROID)
    message(FATAL_ERROR "请通过 Gradle 或 Android CMake 预设打开本项目")
endif()

# 让独立打开的 VS 工程使用 Gradle 为同一配置和 ABI 解析的 Prefab 包
set(prefabRoots "${CMAKE_CURRENT_SOURCE_DIR}/../app/.cxx/meowra/${CMAKE_BUILD_TYPE}-${ANDROID_ABI}.txt")
if(MEOWRA_VISUAL_STUDIO)
    if(EXISTS "${prefabRoots}")
        file(READ "${prefabRoots}" roots)
        file(TO_CMAKE_PATH "${roots}" roots)
        list(PREPEND CMAKE_FIND_ROOT_PATH ${roots})
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${prefabRoots}")
    endif()
elseif(DEFINED CACHE{CMAKE_FIND_ROOT_PATH})
    file(GENERATE OUTPUT "${prefabRoots}" CONTENT "$CACHE{CMAKE_FIND_ROOT_PATH}")
endif()

add_library(meowra SHARED
    src/Meowra.cpp
    src/Bridge/NativeBridge.cpp
    src/Bridge/NativeBridge.h
    src/Feature/ImageCodec/ImageCodec.cpp
    src/Feature/ImageCodec/ImageCodec.h
    src/Feature/ImageCodec/JpegThumbnail.cpp
    src/Feature/ImageCodec/JpegThumbnail.h
)
target_include_directories(meowra PRIVATE src)
target_link_options(meowra PRIVATE "-Wl,--exclude-libs,ALL")
include(cmake/Jpeg.cmake)
# 用 APK 的原生库目录分发独立的 PIE 程序，应用进程不加载它
add_executable(RootAccess
    src/Feature/RootAccess/RootAccess.cpp
    src/Feature/RootAccess/GalleryFiles.cpp
    src/Feature/RootAccess/GalleryFiles.h
)
set_target_properties(RootAccess PROPERTIES
    OUTPUT_NAME "libmeowra_root.so"
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}"
    POSITION_INDEPENDENT_CODE ON
)
target_compile_definitions(RootAccess PRIVATE _FILE_OFFSET_BITS=64)
target_compile_options(RootAccess PRIVATE -fno-exceptions -fno-rtti -Wall -Wextra)
set_target_properties(meowra RootAccess PROPERTIES
    CXX_STANDARD 23
    CXX_STANDARD_REQUIRED ON
    CXX_EXTENSIONS OFF
    CXX_VISIBILITY_PRESET hidden
    VISIBILITY_INLINES_HIDDEN ON
)

if(MEOWRA_VISUAL_STUDIO)
    # VS 的 Android 解析器只认到 C++20，Clang 以最后的 C++23 选项为准
    set(CMAKE_CXX23_STANDARD_COMPILE_OPTION "-std=c++20;${CMAKE_CXX23_STANDARD_COMPILE_OPTION}")
    target_compile_options(meowra PRIVATE -include "${CMAKE_CURRENT_SOURCE_DIR}/cmake/IntelliSense.h")
    target_compile_options(RootAccess PRIVATE -include "${CMAKE_CURRENT_SOURCE_DIR}/cmake/IntelliSense.h")
    get_target_property(meowraSources meowra SOURCES)
    get_target_property(rootSources RootAccess SOURCES)
    source_group(TREE "${CMAKE_CURRENT_SOURCE_DIR}" FILES ${meowraSources} ${rootSources})
    set_property(TARGET meowra RootAccess PROPERTY EXCLUDE_FROM_ALL TRUE)
    add_custom_target(apk ALL
        COMMAND "${CMAKE_CURRENT_SOURCE_DIR}/../gradlew.bat" :app:assembleDebug
        WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}/.."
        USES_TERMINAL VERBATIM
    )
endif()

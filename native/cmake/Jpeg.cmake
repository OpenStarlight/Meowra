set(jpegDir "${CMAKE_CURRENT_BINARY_DIR}/jpeg")
set(jpegLocation "${CMAKE_CURRENT_SOURCE_DIR}/../app/.cxx/meowra/${CMAKE_BUILD_TYPE}-${ANDROID_ABI}-jpeg.txt")

if(MEOWRA_VISUAL_STUDIO)
    if(EXISTS "${jpegLocation}")
        file(READ "${jpegLocation}" jpegDir)
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${jpegLocation}")
    endif()
else()
    # 上游要求独立配置，沿用当前 ABI 和 NDK，仅编译静态 libjpeg
    include(ExternalProject)
    ExternalProject_Add(jpeg_turbo
        PREFIX "${jpegDir}"
        URL "${MEOWRA_JPEG_ARCHIVE}"
        URL_HASH SHA256=6d47c2b56790451c118a7a5d6a905c7a0f0ca51ba7adeaf5321f576d95ed385a
        SOURCE_DIR "${jpegDir}/source"
        BINARY_DIR "${jpegDir}/build"
        CMAKE_ARGS
            "-DCMAKE_TOOLCHAIN_FILE:FILEPATH=${CMAKE_TOOLCHAIN_FILE}"
            "-DCMAKE_MAKE_PROGRAM:FILEPATH=${CMAKE_MAKE_PROGRAM}"
            "-DANDROID_ABI=${ANDROID_ABI}"
            "-DANDROID_PLATFORM=${ANDROID_PLATFORM}"
            -DCMAKE_BUILD_TYPE=Release
            -DCMAKE_POSITION_INDEPENDENT_CODE=ON
            -DENABLE_SHARED=OFF
            -DWITH_TOOLS=OFF
            -DWITH_TURBOJPEG=OFF
            -DWITH_ARITH_DEC=OFF
            -DWITH_ARITH_ENC=OFF
        BUILD_COMMAND "${CMAKE_COMMAND}" --build <BINARY_DIR> --target jpeg-static --parallel 2
        BUILD_BYPRODUCTS "${jpegDir}/build/libjpeg.a"
        INSTALL_COMMAND ""
    )
    add_dependencies(meowra jpeg_turbo)
    file(GENERATE OUTPUT "${jpegLocation}" CONTENT "${jpegDir}")
endif()

target_include_directories(meowra SYSTEM PRIVATE "${jpegDir}/source/src" "${jpegDir}/build")
target_link_libraries(meowra PRIVATE "${jpegDir}/build/libjpeg.a" jnigraphics)
# 在静态库实际申请内存前核对渐进解码预算
target_link_options(meowra PRIVATE "-Wl,--wrap=jpeg_get_small,--wrap=jpeg_get_large")

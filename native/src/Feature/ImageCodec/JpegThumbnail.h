#pragma once

#include <cstdint>
#include <span>

namespace Meowra::Image {
struct JpegTarget {
    uint8_t* pixels = nullptr;
    uint32_t stride = 0;
    uint32_t width = 0, height = 0;
    uint32_t scaledWidth = 0, scaledHeight = 0;

    virtual bool IsCancelled() const = 0;
    virtual int Prepare(int width, int height, std::span<const uint8_t> exif) = 0;
};

bool DecodeJpegThumbnail(int fd, JpegTarget& target);
}

#include "Feature/ImageCodec/JpegThumbnail.h"
#include <atomic>
#include <cerrno>
#include <csetjmp>
#include <cstdio>
#include <cstring>
#include <jpeglib.h>
#include <sys/stat.h>
#include <unistd.h>
#if defined(__ARM_NEON)
#include <arm_neon.h>
#endif

namespace Meowra::Image {
namespace {
constexpr size_t MiB = 1024 * 1024;
std::atomic<size_t> progressiveBytes{0};

// 按整张缩放图的像素中心取样
uint32_t Coordinate(uint32_t position, uint32_t source, uint32_t scaled) {
    return (uint32_t)((uint64_t)(position * 2 + 1) * source * 8 / scaled) - 8;
}

constexpr uint64_t channels = 0x00FF00FF00FF00FFULL;

uint64_t Expand(const uint8_t* address) {
    uint32_t pixel;
    std::memcpy(&pixel, address, sizeof(pixel));
    return (pixel | ((uint64_t)pixel << 24)) & channels;
}

void Filter(uint8_t* output, const uint8_t* top, const uint8_t* bottom,
            const uint32_t* columns, uint32_t width, uint32_t y) {
    uint32_t x = 0;
#if defined(__ARM_NEON)
    const auto upper = vdup_n_u8(16 - y);
    const auto lower = vdup_n_u8(y);
    const auto Interpolate = [&](uint32_t point) {
        const auto offset = (point >> 4) * 4;
        const auto pair = vmlal_u8(vmull_u8(vld1_u8(top + offset), upper), vld1_u8(bottom + offset), lower);
        return vmla_n_u16(vmul_n_u16(vget_low_u16(pair), 16 - (point & 15)), vget_high_u16(pair), point & 15);
    };
    // 每次读取两个相邻源像素
    for (; x + 2 < width; x += 2) {
        const auto pair = vcombine_u16(Interpolate(columns[x]), Interpolate(columns[x + 1]));
        vst1_u8(output + x * 4, vshrn_n_u16(pair, 8));
    }
#endif
    for (; x < width; ++x) {
        const auto point = columns[x];
        const auto left = (point >> 4) * 4;
        const auto right = ((point + 15) >> 4) * 4;
        const auto weight = point & 15;
        const auto a = Expand(top + left) * (16 - weight) + Expand(top + right) * weight;
        const auto b = Expand(bottom + left) * (16 - weight) + Expand(bottom + right) * weight;
        const auto value = ((a * (16 - y) + b * y) >> 8) & channels;
        const auto pixel = (uint32_t)(value | (value >> 24));
        std::memcpy(output + x * 4, &pixel, sizeof(pixel));
    }
}

struct Decoder {
    int fd;
    JpegTarget& target;
    jpeg_decompress_struct jpeg{};
    jpeg_error_mgr errors{};
    jpeg_source_mgr input{};
    jpeg_progress_mgr progress{};
    std::jmp_buf error;
    JOCTET buffer[32 * 1024];
    size_t bytes = 0;
    size_t limit = 256 * 1024;
    size_t allocated = 0;
    size_t reserved = 0;
    size_t threshold = 0;

    Decoder(int fd, JpegTarget& target) : fd(fd), target(target) {}

    static void Fail(j_common_ptr info) {
        std::longjmp(((Decoder*)info->client_data)->error, 1);
    }

    // 逐分量按 MCU 补齐系数块，另留出行缓冲、指针表、文件头和库工作区
    bool ReserveProgressive(size_t length) {
        if (!allocated || length > 8 * MiB || jpeg.image_width > 4096 || jpeg.image_height > 4096 ||
            (uint64_t)jpeg.image_width * jpeg.image_height > 4 * MiB ||
            jpeg.Ss != 0 || jpeg.Se != 0 || jpeg.Ah != 0) return false;
        size_t need = 2 * MiB;
        for (int i = 0; i < jpeg.num_components; ++i) {
            const auto& part = jpeg.comp_info[i];
            const auto h = part.h_samp_factor;
            const auto v = part.v_samp_factor;
            if (h < 1 || h > 2 || v < 1 || v > 2) return false;
            const size_t cols = (part.width_in_blocks + h - 1) / h * h;
            const size_t rows = (part.height_in_blocks + v - 1) / v * v;
            need += rows * (cols * sizeof(JBLOCK) + sizeof(JBLOCKROW));
        }
        if (need > 16 * MiB || allocated > need) return false;
        auto used = progressiveBytes.load(std::memory_order_relaxed);
        do {
            if (used > 32 * MiB - need) return false;
        } while (!progressiveBytes.compare_exchange_weak(used, used + need, std::memory_order_relaxed));
        reserved = need;
        jpeg.mem->max_memory_to_use = (long)need;
        progress.progress_monitor = [](j_common_ptr info) {
            auto& self = *(Decoder*)info->client_data;
            if (self.jpeg.input_scan_number > 16 || self.target.IsCancelled()) Fail(info);
        };
        jpeg.progress = &progress;
        return true;
    }

    void Read(size_t keep) {
        if (target.IsCancelled() || bytes >= limit) std::longjmp(error, 1);
        if (keep) std::memmove(buffer, input.next_input_byte, keep);
        size_t size = limit - bytes;
        if (size > sizeof(buffer) - keep) size = sizeof(buffer) - keep;
        ssize_t count;
        do {
            count = ::read(fd, buffer + keep, size);
        } while (count < 0 && errno == EINTR && !target.IsCancelled());
        if (count <= 0) std::longjmp(error, 1);
        bytes += count;
        input.next_input_byte = buffer;
        input.bytes_in_buffer = keep + count;
    }

    static boolean Fill(j_decompress_ptr jpeg) {
        ((Decoder*)jpeg->client_data)->Read(0);
        return TRUE;
    }

    static void Skip(j_decompress_ptr jpeg, long bytes) {
        if (bytes <= 0) return;
        auto& input = *jpeg->src;
        auto left = (size_t)bytes;
        while (left > input.bytes_in_buffer) {
            left -= input.bytes_in_buffer;
            Fill(jpeg);
        }
        input.next_input_byte += left;
        input.bytes_in_buffer -= left;
    }

    bool ReadRow(JSAMPROW row) {
        if ((jpeg.output_scanline & 7) == 0 && target.IsCancelled()) return false;
        // 在完整扫描行之间补齐输入，尽量走快速霍夫曼解码
        if (input.bytes_in_buffer < threshold && bytes < limit) Read(input.bytes_in_buffer);
        return jpeg_read_scanlines(&jpeg, &row, 1) == 1;
    }

    bool WriteRows() {
        const auto width = jpeg.output_width;
        const auto height = jpeg.output_height;
        if (width == target.width && height == target.height) {
            while (jpeg.output_scanline < height) {
                if (!ReadRow(target.pixels + (size_t)jpeg.output_scanline * target.stride)) return false;
            }
            return true;
        }

        const auto left = (target.scaledWidth - target.width) / 2;
        const auto top = (target.scaledHeight - target.height) / 2;
        const auto begin = Coordinate(left, width, target.scaledWidth) >> 4;
        const auto end = ((Coordinate(left + target.width - 1, width, target.scaledWidth) + 15) >> 4) + 1;
        // 横裁向两边保留色度插值邻域
        JDIMENSION origin = 0;
        if (begin >= 32 && width - end >= 32) {
            origin = begin - 16;
            JDIMENSION span = end - begin + 32;
            jpeg_crop_scanline(&jpeg, &origin, &span);
            if (origin > begin || span != jpeg.output_width || span < end - origin || span > width - origin) return false;
        }
        auto* info = (j_common_ptr)&jpeg;
        auto rows = jpeg.mem->alloc_sarray(info, JPOOL_IMAGE, jpeg.output_width * 4, 2);
        if (width == target.scaledWidth && height == target.scaledHeight) {
            for (uint32_t y = 0; y < height; ++y) {
                if (!ReadRow(rows[0])) return false;
                if (y >= top && y - top < target.height)
                    std::memcpy(target.pixels + (size_t)(y - top) * target.stride, rows[0] + (left - origin) * 4, target.width * 4);
            }
            return true;
        }
        auto* columns = (uint32_t*)jpeg.mem->alloc_large(info, JPOOL_IMAGE, target.width * sizeof(uint32_t));
        for (uint32_t x = 0; x < target.width; ++x)
            columns[x] = Coordinate(x + left, width, target.scaledWidth) - origin * 16;
        for (uint32_t y = 0; y < target.height; ++y) {
            const auto point = Coordinate(y + top, height, target.scaledHeight);
            const auto first = point >> 4;
            const auto last = (point + 15) >> 4;
            while (jpeg.output_scanline <= last) {
                if (!ReadRow(rows[jpeg.output_scanline & 1])) return false;
            }
            auto* output = target.pixels + (size_t)y * target.stride;
            Filter(output, rows[first & 1], rows[last & 1], columns, target.width, point & 15);
        }
        while (jpeg.output_scanline < height) if (!ReadRow(rows[0])) return false;
        return true;
    }

    bool Decode(size_t length) {
        if (setjmp(error)) return false;
        jpeg.client_data = this;
        jpeg.err = jpeg_std_error(&errors);
        errors.error_exit = Fail;
        errors.emit_message = [](j_common_ptr info, int level) {
            if (level < 0) Fail(info);
        };
        jpeg_create_decompress(&jpeg);
        input.init_source = [](j_decompress_ptr) {};
        input.fill_input_buffer = Fill;
        input.skip_input_data = Skip;
        input.resync_to_restart = jpeg_resync_to_restart;
        input.term_source = [](j_decompress_ptr) {};
        jpeg.src = &input;
        if (length < limit) limit = length;

        // APP1 仅接受单段 EXIF
        jpeg_save_markers(&jpeg, JPEG_APP0 + 1, 65535);
        const auto unsupported = [](j_decompress_ptr) -> boolean { return FALSE; };
        for (int i = 2; i <= 15; ++i) jpeg_set_marker_processor(&jpeg, JPEG_APP0 + i, unsupported);
        if (jpeg_read_header(&jpeg, TRUE) != JPEG_HEADER_OK || target.IsCancelled() || jpeg.data_precision != 8 ||
            jpeg.arith_code || (jpeg.jpeg_color_space != JCS_YCbCr && jpeg.jpeg_color_space != JCS_GRAYSCALE) ||
            !jpeg.image_width || !jpeg.image_height || (uint64_t)jpeg.image_width * jpeg.image_height > 64 * MiB) return false;

        std::span<const uint8_t> exif;
        if (const auto* marker = jpeg.marker_list) {
            if (marker->next || marker->data_length != marker->original_length || marker->data_length < 14 ||
                std::memcmp(marker->data, "Exif\0\0", 6) != 0) return false;
            exif = {marker->data, marker->data_length};
        }
        jpeg_set_marker_processor(&jpeg, JPEG_APP0 + 1, unsupported);
        if (jpeg.progressive_mode) {
            if (!ReserveProgressive(length)) return false;
        } else if (jpeg_has_multiple_scans(&jpeg) || jpeg.Ss != 0 || jpeg.Se != 63 || jpeg.Ah != 0 || jpeg.Al != 0) {
            return false;
        }

        const int scale = target.Prepare(jpeg.image_width, jpeg.image_height, exif);
        if (scale < 1 || scale > 8 || !target.pixels || target.IsCancelled()) return false;
        limit = length;
        jpeg.scale_num = scale;
        jpeg.scale_denom = 8;
        jpeg.out_color_space = JCS_EXT_RGBA;
        if (!jpeg_start_decompress(&jpeg) || jpeg.output_components != 4 ||
            jpeg.output_width != (jpeg.image_width * scale + 7) / 8 ||
            jpeg.output_height != (jpeg.image_height * scale + 7) / 8 ||
            !target.width || !target.height || target.width > target.scaledWidth || target.height > target.scaledHeight ||
            target.scaledWidth > jpeg.output_width || target.scaledHeight > jpeg.output_height ||
            target.stride < target.width * 4 || (uint64_t)target.stride * target.height > 8 * MiB) return false;

        if (jpeg.progressive_mode) {
            jpeg.progress = nullptr;
            if (!jpeg_input_complete(&jpeg) || !jpeg.coef_bits || jpeg.input_scan_number > 16) return false;
            for (int c = 0; c < jpeg.num_components; ++c)
                for (int bit : jpeg.coef_bits[c]) if (bit != 0) return false;
        } else if (!jpeg.restart_interval) {
            threshold = (size_t)jpeg.blocks_in_MCU * 512;
        }
        return WriteRows() && !target.IsCancelled() && jpeg_finish_decompress(&jpeg) && !target.IsCancelled();
    }
};

// max_memory_to_use 只约束虚拟数组，在实际分配入口检查申请量
bool AllowAllocation(j_common_ptr info, size_t size) {
    if (info->err->error_exit != Decoder::Fail) return true;
    auto& self = *(Decoder*)info->client_data;
    const auto budget = self.reserved ? self.reserved : 4 * MiB;
    if (size > budget - self.allocated) return false;
    self.allocated += size;
    return true;
}
}

extern "C" void* __real_jpeg_get_small(j_common_ptr, size_t);
extern "C" void* __real_jpeg_get_large(j_common_ptr, size_t);

extern "C" void* __wrap_jpeg_get_small(j_common_ptr info, size_t size) {
    return AllowAllocation(info, size) ? __real_jpeg_get_small(info, size) : nullptr;
}

extern "C" void* __wrap_jpeg_get_large(j_common_ptr info, size_t size) {
    return AllowAllocation(info, size) ? __real_jpeg_get_large(info, size) : nullptr;
}

bool DecodeJpegThumbnail(int fd, JpegTarget& target) {
    struct stat info{};
    if (fd < 0 || target.IsCancelled() || fstat(fd, &info) != 0 || !S_ISREG(info.st_mode) ||
        info.st_size <= 0 || info.st_size > 64 * MiB) return false;
    Decoder decoder(fd, target);
    const bool complete = decoder.Decode((size_t)info.st_size);
    jpeg_destroy_decompress(&decoder.jpeg);
    if (decoder.reserved) progressiveBytes.fetch_sub(decoder.reserved, std::memory_order_relaxed);
    return complete;
}
}

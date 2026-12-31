#include "Feature/ImageCodec/JpegThumbnail.h"
#include <cerrno>
#include <csetjmp>
#include <cstdio>
#include <cstring>
#include <jpeglib.h>
#include <sys/stat.h>
#include <unistd.h>

namespace Meowra::Image {
namespace {
struct Decoder {
    int fd;
    JpegTarget& target;
    jpeg_decompress_struct jpeg{};
    jpeg_error_mgr errors{};
    jpeg_source_mgr input{};
    std::jmp_buf error;
    JOCTET buffer[32 * 1024];
    size_t bytes = 0;
    size_t limit = 256 * 1024;

    Decoder(int fd, JpegTarget& target) : fd(fd), target(target) {}

    static boolean Fill(j_decompress_ptr jpeg) {
        auto& self = *static_cast<Decoder*>(jpeg->client_data);
        if (self.target.IsCancelled() || self.bytes >= self.limit) std::longjmp(self.error, 1);
        size_t size = self.limit - self.bytes;
        if (size > sizeof(self.buffer)) size = sizeof(self.buffer);
        ssize_t count;
        do {
            count = ::read(self.fd, self.buffer, size);
        } while (count < 0 && errno == EINTR && !self.target.IsCancelled());
        if (count <= 0) std::longjmp(self.error, 1);
        self.bytes += count;
        self.input.next_input_byte = self.buffer;
        self.input.bytes_in_buffer = count;
        return TRUE;
    }

    static void Skip(j_decompress_ptr jpeg, long bytes) {
        if (bytes <= 0) return;
        auto& input = *jpeg->src;
        auto left = static_cast<size_t>(bytes);
        while (left > input.bytes_in_buffer) {
            left -= input.bytes_in_buffer;
            Fill(jpeg);
        }
        input.next_input_byte += left;
        input.bytes_in_buffer -= left;
    }

    bool Decode() {
        if (setjmp(error)) return false;
        jpeg.client_data = this;
        jpeg.err = jpeg_std_error(&errors);
        errors.error_exit = [](j_common_ptr info) {
            std::longjmp(static_cast<Decoder*>(info->client_data)->error, 1);
        };
        errors.emit_message = [](j_common_ptr info, int level) {
            if (level < 0) info->err->error_exit(info);
        };
        jpeg_create_decompress(&jpeg);
        input.init_source = [](j_decompress_ptr) {};
        input.fill_input_buffer = Fill;
        input.skip_input_data = Skip;
        input.resync_to_restart = jpeg_resync_to_restart;
        input.term_source = [](j_decompress_ptr) {};
        jpeg.src = &input;

        // APP1 仅接受单段 EXIF
        jpeg_save_markers(&jpeg, JPEG_APP0 + 1, 65535);
        const auto unsupported = [](j_decompress_ptr) -> boolean { return FALSE; };
        for (int i = 2; i <= 15; ++i) jpeg_set_marker_processor(&jpeg, JPEG_APP0 + i, unsupported);
        if (jpeg_read_header(&jpeg, TRUE) != JPEG_HEADER_OK || target.IsCancelled() || jpeg.data_precision != 8 ||
            jpeg.progressive_mode || jpeg.arith_code || jpeg_has_multiple_scans(&jpeg) ||
            jpeg.Ss != 0 || jpeg.Se != 63 || jpeg.Ah != 0 || jpeg.Al != 0 ||
            (jpeg.jpeg_color_space != JCS_YCbCr && jpeg.jpeg_color_space != JCS_GRAYSCALE) ||
            !jpeg.image_width || !jpeg.image_height ||
            uint64_t{jpeg.image_width} * jpeg.image_height > 64 * 1024 * 1024) return false;

        std::span<const uint8_t> exif;
        if (const auto* marker = jpeg.marker_list) {
            if (marker->next || marker->data_length != marker->original_length || marker->data_length < 14 ||
                std::memcmp(marker->data, "Exif\0\0", 6) != 0) return false;
            exif = {marker->data, marker->data_length};
        }
        jpeg_set_marker_processor(&jpeg, JPEG_APP0 + 1, unsupported);
        const int scale = target.Prepare(jpeg.image_width, jpeg.image_height, exif);
        if (scale < 1 || scale > 8 || !target.pixels || target.IsCancelled()) return false;
        limit = 64 * 1024 * 1024;
        jpeg.scale_num = scale;
        jpeg.scale_denom = 8;
        jpeg.out_color_space = JCS_EXT_RGBA;
        if (!jpeg_start_decompress(&jpeg) || jpeg.output_components != 4 ||
            jpeg.output_width != (jpeg.image_width * scale + 7) / 8 ||
            jpeg.output_height != (jpeg.image_height * scale + 7) / 8 ||
            jpeg.output_width * 4 > target.stride) return false;

        JSAMPROW rows[16];
        while (jpeg.output_scanline < jpeg.output_height) {
            if (target.IsCancelled()) return false;
            const auto remaining = jpeg.output_height - jpeg.output_scanline;
            const auto count = remaining < 16 ? remaining : 16;
            for (JDIMENSION i = 0; i < count; ++i)
                rows[i] = target.pixels + size_t{jpeg.output_scanline + i} * target.stride;
            for (JDIMENSION i = 0; i < count;) {
                const auto read = jpeg_read_scanlines(&jpeg, rows + i, count - i);
                if (!read) return false;
                i += read;
            }
        }
        return !target.IsCancelled() && jpeg_finish_decompress(&jpeg) && !target.IsCancelled();
    }
};
}

bool DecodeJpegThumbnail(int fd, JpegTarget& target) {
    struct stat info{};
    if (fd < 0 || target.IsCancelled() || fstat(fd, &info) != 0 || !S_ISREG(info.st_mode) ||
        info.st_size <= 0 || info.st_size > 64 * 1024 * 1024) return false;
    Decoder decoder(fd, target);
    const bool complete = decoder.Decode();
    jpeg_destroy_decompress(&decoder.jpeg);
    return complete;
}
}

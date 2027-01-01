#pragma once

#include <cstdint>
#include <span>
#include <string_view>
#include <sys/stat.h>
#include <unistd.h>

namespace Meowra::RootAccess {

struct Descriptor final {
    int fd = -1;

    Descriptor() = default;
    Descriptor(const Descriptor&) = delete;
    Descriptor& operator=(const Descriptor&) = delete;
    ~Descriptor() { Reset(); }

    void Reset(int next = -1) {
        if (fd >= 0) close(fd);
        fd = next;
    }
};

struct Name final {
    char text[50]{};

    bool Valid(size_t size) const;
    bool IsIndex() const { return std::string_view(text) == "albums.json"; }
};

struct Entry final {
    Name name;
    uint64_t inode = 0;
};

class GalleryFiles final {
    Descriptor data, gallery, images, source, staging;
    struct stat sourceInfo{}, targetInfo{}, stagedInfo{};
    Name target{};
    char temporary[46]{};
    int64_t written = 0;
    bool sealed = false, indexOpened = false;

    int Parent(const Name& name) const { return name.IsIndex() ? gallery.fd : images.fd; }
    bool CheckDirectories() const;

public:
    ~GalleryFiles();
    bool Connect(bool create);
    bool StorageBytes(uint64_t& bytes) const;
    bool Open(const Name& name, bool& missing, uint64_t& size);
    bool Inspect(const Name& name, bool& missing, uint64_t& inode, uint64_t published);
    bool Read(bool staged, uint64_t position, std::span<uint8_t> bytes);
    bool Begin(const Name& name);
    bool Write(uint64_t position, std::span<const uint8_t> bytes);
    bool Seal(uint64_t size, uint64_t& inode);
    bool Publish(uint64_t inode);
    bool Existing(std::span<const Entry> entries, uint64_t& mask) const;
    bool Remove(std::span<const Entry> entries);
};
}

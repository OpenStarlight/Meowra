#include "GalleryFiles.h"

#include <cerrno>
#include <csignal>
#include <endian.h>
#include <sys/prctl.h>
#include <sys/syscall.h>

namespace Meowra::RootAccess {
namespace {
// 管道使用大端序，每次只允许一个请求在途
enum class Operation : uint32_t {
    Prepare = 1, Open, Read, Begin, Write, Seal, Verify, Publish, Inspect, Remove, End, Cancel, StorageBytes, Existing
};

bool Transfer(int fd, void* buffer, size_t size) {
    auto* cursor = (uint8_t*)buffer;
    while (size > 0) {
        const auto n = fd == STDIN_FILENO ? read(fd, cursor, size) : write(fd, cursor, size);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return false;
        cursor += n;
        size -= (size_t)n;
    }
    return true;
}

bool ReadName(Name& name, uint32_t length) {
    return length > 0 && length < sizeof(name.text) && Transfer(STDIN_FILENO, name.text, length) && name.Valid(length);
}

bool ReadBatch(GalleryFiles& files, Operation op, uint32_t count, uint64_t& value) {
    if (count == 0 || count > 32) return false;
    Entry entries[32]{};
    for (uint32_t i = 0; i < count; ++i) {
        uint64_t inode = 0;
        uint8_t length;
        if ((op == Operation::Remove && !Transfer(STDIN_FILENO, &inode, sizeof(inode))) ||
            !Transfer(STDIN_FILENO, &length, sizeof(length)) ||
            !ReadName(entries[i].name, length)) return false;
        entries[i].inode = be64toh(inode);
    }
    return op == Operation::Remove ? files.Remove({entries, count}) : files.Existing({entries, count}, value);
}

int Run() {
    uint32_t hello[] = {htobe32(0x4D525441), htobe32(2)};
    if (!Transfer(STDOUT_FILENO, hello, sizeof(hello))) return 1;
    GalleryFiles files;
    static uint8_t buffer[512 * 1024];
    bool video = false;
    for (uint32_t id = 1; id != 0; ++id) {
        alarm(video ? 0 : 120);
        uint32_t header[5];
        if (!Transfer(STDIN_FILENO, header, sizeof(header)) || be32toh(header[0]) != id) return 1;
        const auto op = (Operation)be32toh(header[1]);
        const uint64_t position = ((uint64_t)be32toh(header[2]) << 32) | be32toh(header[3]);
        const uint32_t size = be32toh(header[4]);
        alarm(video ? 25 : 120);
        const bool finish = op == Operation::End || op == Operation::Cancel;
        const bool block = size > 0 && size <= sizeof(buffer);
        bool missing = false, ok = false;
        uint64_t value = 0;
        uint32_t payload = 0;
        Name name{};
        errno = 0;
        if (finish) {
            ok = position == 0 && size == 0;
        } else if (op == Operation::Prepare) {
            ok = id == 1 && size == 0 && position == 0 && files.Connect(true);
        } else if ((id != 1 || files.Connect(false)) && (!video || op == Operation::Read)) {
            switch (op) {
                case Operation::Open:
                    ok = position <= 1 && ReadName(name, size) && files.Open(name, missing, value);
                    video = ok && !missing && position == 1;
                    break;
                case Operation::Read:
                case Operation::Verify:
                    ok = block && files.Read(op == Operation::Verify, position, {buffer, size});
                    if (ok) value = payload = size;
                    break;
                case Operation::Begin:
                    ok = position == 0 && ReadName(name, size) && files.Begin(name);
                    break;
                case Operation::Write:
                    ok = block && Transfer(STDIN_FILENO, buffer, size) && files.Write(position, {buffer, size});
                    if (ok) value = size;
                    break;
                case Operation::Seal:
                    ok = size == 0 && files.Seal(position, value);
                    break;
                case Operation::Publish:
                    ok = size == 0 && files.Publish(position);
                    break;
                case Operation::Inspect:
                    ok = ReadName(name, size) && files.Inspect(name, missing, value, position);
                    break;
                case Operation::Remove:
                case Operation::Existing:
                    ok = position == 0 && ReadBatch(files, op, size, value);
                    break;
                case Operation::StorageBytes:
                    ok = id == 1 && position == 0 && size == 0 && files.StorageBytes(value);
                    break;
                default:
                    break;
            }
        }
        if (!ok) value = errno ? (uint64_t)errno : EIO;
        uint32_t reply[] = {htobe32(id), htobe32(ok ? (missing ? 1u : 0u) : 2u),
                            htobe32((uint32_t)(value >> 32)), htobe32((uint32_t)value)};
        if (!Transfer(STDOUT_FILENO, reply, sizeof(reply)) || !ok ||
            (payload != 0 && !Transfer(STDOUT_FILENO, buffer, payload))) return 1;
        if (finish) return 0;
    }
    return 1;
}
}
}

int main(int argc, char**) {
    if (argc != 1 || geteuid() != 0 || prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) != 0 ||
        prctl(PR_SET_DUMPABLE, 0, 0, 0, 0) != 0) return 1;
    umask(077);
    signal(SIGPIPE, SIG_IGN);
    if (syscall(SYS_renameat2, -1, "", -1, "", 1u) == -1 && errno == ENOSYS) return 126;
    return Meowra::RootAccess::Run();
}

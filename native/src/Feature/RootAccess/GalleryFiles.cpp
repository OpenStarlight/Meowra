#include "GalleryFiles.h"

#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <dirent.h>
#include <fcntl.h>
#include <sys/file.h>
#include <sys/syscall.h>
#include <sys/wait.h>

namespace Meowra::RootAccess {
namespace {
static_assert(sizeof(off_t) == 8);

bool IsUuid(std::string_view name) {
    if (name.size() != 36) return false;
    for (size_t i = 0; i < name.size(); ++i) {
        const char c = name[i];
        if (i == 8 || i == 13 || i == 18 || i == 23) {
            if (c != '-') return false;
        } else if (!(c >= '0' && c <= '9') && !(c >= 'a' && c <= 'f')) return false;
    }
    return true;
}

bool IsDirectory(const struct stat& info) {
    return S_ISDIR(info.st_mode) && (info.st_mode & 07777) == 0700 && info.st_uid == 0 && info.st_gid == 0;
}

bool IsFile(const struct stat& info) {
    return S_ISREG(info.st_mode) && (info.st_mode & 07777) == 0600 && info.st_uid == 0 && info.st_gid == 0 &&
           info.st_nlink == 1 && info.st_size >= 0 && info.st_ino != 0;
}

bool SameObject(const struct stat& a, const struct stat& b) {
    return a.st_dev == b.st_dev && a.st_ino == b.st_ino;
}

bool Unchanged(const struct stat& a, const struct stat& b) {
    return SameObject(a, b) && a.st_size == b.st_size &&
           a.st_ctim.tv_sec == b.st_ctim.tv_sec && a.st_ctim.tv_nsec == b.st_ctim.tv_nsec;
}

bool CheckDirectory(int parent, const char* name, int fd) {
    struct stat path{}, actual{};
    return fstat(fd, &actual) == 0 && IsDirectory(actual) &&
           fstatat(parent, name, &path, AT_SYMLINK_NOFOLLOW) == 0 && SameObject(actual, path);
}

bool OpenDirectory(int parent, const char* name, Descriptor& dir, bool create) {
    bool created = false;
    if (create) {
        created = mkdirat(parent, name, 0700) == 0;
        if (!created && errno != EEXIST) return false;
    }
    dir.Reset(openat(parent, name, O_DIRECTORY | O_RDONLY | O_NOFOLLOW | O_CLOEXEC));
    if (dir.fd < 0) return false;
    if (created) {
        struct stat info{};
        if (fstat(dir.fd, &info) != 0 || info.st_uid != 0 || (info.st_mode & 07777) != 0700 ||
            (info.st_gid != 0 && fchown(dir.fd, 0, 0) != 0) || fsync(dir.fd) != 0 || fsync(parent) != 0) return false;
    }
    return CheckDirectory(parent, name, dir.fd);
}

bool CheckFile(int parent, const char* name, struct stat& info, bool& missing) {
    missing = false;
    if (fstatat(parent, name, &info, AT_SYMLINK_NOFOLLOW) == 0) return IsFile(info);
    missing = errno == ENOENT;
    return missing;
}

bool OpenFile(int parent, const char* name, Descriptor& file, struct stat& info, bool& missing) {
    file.Reset();
    struct stat path{};
    if (!CheckFile(parent, name, path, missing)) return false;
    if (missing) return true;
    file.Reset(openat(parent, name, O_RDONLY | O_CLOEXEC | O_NOFOLLOW | O_NONBLOCK | O_NOCTTY));
    return file.fd >= 0 && fstat(file.fd, &info) == 0 && IsFile(info) && Unchanged(info, path);
}

// 只清理由图库创建、超过两天且没有其他链接的临时文件
bool CleanTemporary(int parent) {
    const int copy = fcntl(parent, F_DUPFD_CLOEXEC, 3);
    if (copy < 0) return false;
    DIR* dir = fdopendir(copy);
    if (dir == nullptr) {
        close(copy);
        return false;
    }
    const time_t now = time(nullptr);
    bool ok = true;
    while (ok) {
        errno = 0;
        const auto* entry = readdir(dir);
        if (!entry) {
            ok = errno == 0;
            break;
        }
        const std::string_view name(entry->d_name);
        if (!name.starts_with(".gallery-") || !IsUuid(name.substr(9))) continue;
        struct stat path{}, current{};
        if (fstatat(parent, entry->d_name, &path, AT_SYMLINK_NOFOLLOW) != 0 || !IsFile(path) ||
            now <= 0 || path.st_mtime > now - 48 * 3600) continue;
        if (fstatat(parent, entry->d_name, &current, AT_SYMLINK_NOFOLLOW) == 0 && IsFile(current) && Unchanged(path, current)) {
            ok = unlinkat(parent, entry->d_name, 0) == 0 || errno == ENOENT;
        }
    }
    closedir(dir);
    return ok;
}

struct Lock final {
    int fd;
    explicit Lock(int dir) : fd(flock(dir, LOCK_EX) == 0 ? dir : -1) {}
    ~Lock() { if (fd >= 0) flock(fd, LOCK_UN); }
};
}

bool Name::Valid(size_t size) const {
    if (size == 0 || size >= sizeof(text) || text[size] != '\0') return false;
    const std::string_view name(text, size);
    if (name == "albums.json") return true;
    if (size < 38 || name[36] != '.' || !IsUuid(name.substr(0, 36))) return false;
    for (char c : name.substr(37)) {
        if (!(c >= '0' && c <= '9') && !(c >= 'a' && c <= 'z')) return false;
    }
    return true;
}

GalleryFiles::~GalleryFiles() {
    if (staging.fd < 0 || !temporary[0] || !CheckDirectories()) return;
    struct stat held{}, path{};
    const int parent = Parent(target);
    if (fstat(staging.fd, &held) == 0 && IsFile(held) &&
        fstatat(parent, temporary, &path, AT_SYMLINK_NOFOLLOW) == 0 && SameObject(held, path)) {
        unlinkat(parent, temporary, 0);
    }
}

bool GalleryFiles::CheckDirectories() const {
    struct stat current{}, original{};
    return fstat(data.fd, &original) == 0 && lstat("/data", &current) == 0 && SameObject(original, current) &&
           CheckDirectory(data.fd, "meowra", gallery.fd) && CheckDirectory(gallery.fd, "images", images.fd);
}

bool GalleryFiles::Connect(bool create) {
    if (data.fd >= 0) return !create && CheckDirectories();
    data.Reset(open("/data", O_DIRECTORY | O_RDONLY | O_NOFOLLOW | O_CLOEXEC));
    if (data.fd < 0 || !OpenDirectory(data.fd, "meowra", gallery, create) ||
        !OpenDirectory(gallery.fd, "images", images, create) || !CheckDirectories()) return false;
    if (!create) return true;
    const Lock guard(gallery.fd);
    return guard.fd >= 0 && CheckDirectories() && CleanTemporary(gallery.fd) && CleanTemporary(images.fd);
}

// 沿用 du 的实际磁盘占用口径，固定在已经验证的目录内
bool GalleryFiles::StorageBytes(uint64_t& bytes) const {
    int ends[2];
    if (!CheckDirectories() || pipe2(ends, O_CLOEXEC) != 0) return false;
    const pid_t child = fork();
    if (child == 0) {
        alarm(20);
        close(STDIN_FILENO);
        if (fchdir(gallery.fd) == 0 && dup2(ends[1], STDOUT_FILENO) >= 0) {
            execl("/system/bin/du", "du", "-sk", ".", (char*)nullptr);
        }
        _exit(1);
    }
    close(ends[1]);
    char text[64]{};
    size_t size = 0;
    while (size < sizeof(text)) {
        const auto count = read(ends[0], text + size, sizeof(text) - size);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) break;
        size += (size_t)count;
    }
    close(ends[0]);
    int status;
    if (child < 0 || TEMP_FAILURE_RETRY(waitpid(child, &status, 0)) != child ||
        !WIFEXITED(status) || WEXITSTATUS(status) != 0 || size == 0 || size == sizeof(text)) return false;
    char* end;
    const uint64_t kib = std::strtoull(text, &end, 10);
    if (end == text || (*end != '\t' && *end != ' ') || kib > INT64_MAX / 1024) return false;
    bytes = kib * 1024;
    return true;
}

bool GalleryFiles::Open(const Name& name, bool& missing, uint64_t& size) {
    if (staging.fd >= 0 || !CheckDirectories() || !OpenFile(Parent(name), name.text, source, sourceInfo, missing)) return false;
    indexOpened = name.IsIndex();
    if (!missing) size = (uint64_t)sourceInfo.st_size;
    return true;
}

bool GalleryFiles::Inspect(const Name& name, bool& missing, uint64_t& inode, uint64_t published) {
    Descriptor file;
    struct stat info{};
    const Lock guard(gallery.fd);
    if (guard.fd < 0 || !CheckDirectories() || !OpenFile(Parent(name), name.text, file, info, missing)) return false;
    if (!missing) inode = info.st_ino;
    return published == 0 || published != inode || fsync(Parent(name)) == 0;
}

bool GalleryFiles::Read(bool staged, uint64_t position, std::span<uint8_t> bytes) {
    const int fd = staged ? staging.fd : source.fd;
    const auto& info = staged ? stagedInfo : sourceInfo;
    if (fd < 0 || (staged && !sealed) || position > (uint64_t)info.st_size ||
        bytes.size() > (uint64_t)info.st_size - position) return false;
    while (!bytes.empty()) {
        const auto n = pread(fd, bytes.data(), bytes.size(), (off_t)position);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return false;
        position += (size_t)n;
        bytes = bytes.subspan((size_t)n);
    }
    struct stat actual{};
    return fstat(fd, &actual) == 0 && IsFile(actual) && Unchanged(info, actual);
}

bool GalleryFiles::Begin(const Name& name) {
    if (staging.fd >= 0 || !CheckDirectories()) return false;
    target = name;
    const int parent = Parent(name);
    bool missing = false;
    if (!CheckFile(parent, name.text, targetInfo, missing)) return false;
    // 核验摘要和开始暂存之间，索引也可能被另一个会话替换
    if (target.IsIndex() && indexOpened &&
        (missing != (source.fd < 0) || (!missing && !Unchanged(sourceInfo, targetInfo)))) return false;
    if (missing) targetInfo = {};
    else if (!target.IsIndex()) {
        errno = EEXIST;
        return false;
    }

    uint8_t random[16];
    arc4random_buf(random, sizeof(random));
    std::memcpy(temporary, ".gallery-", 9);
    size_t next = 9;
    for (size_t i = 0; i < sizeof(random); ++i) {
        if (i == 4 || i == 6 || i == 8 || i == 10) temporary[next++] = '-';
        temporary[next++] = "0123456789abcdef"[random[i] >> 4];
        temporary[next++] = "0123456789abcdef"[random[i] & 0x0F];
    }
    temporary[next] = '\0';
    staging.Reset(openat(parent, temporary, O_RDWR | O_CREAT | O_EXCL | O_CLOEXEC | O_NOFOLLOW, 0600));
    written = 0;
    sealed = false;
    return staging.fd >= 0 && fchown(staging.fd, 0, 0) == 0 &&
           fstat(staging.fd, &stagedInfo) == 0 && IsFile(stagedInfo) && stagedInfo.st_size == 0;
}

bool GalleryFiles::Write(uint64_t position, std::span<const uint8_t> bytes) {
    if (staging.fd < 0 || sealed || position != (uint64_t)written || bytes.size() > (uint64_t)(INT64_MAX - written)) return false;
    while (!bytes.empty()) {
        const auto n = write(staging.fd, bytes.data(), bytes.size());
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return false;
        written += n;
        bytes = bytes.subspan((size_t)n);
    }
    return true;
}

bool GalleryFiles::Seal(uint64_t size, uint64_t& inode) {
    if (staging.fd < 0 || sealed || (uint64_t)written != size || (target.IsIndex() && size == 0) ||
        fsync(staging.fd) != 0 || fstat(staging.fd, &stagedInfo) != 0 || !IsFile(stagedInfo) ||
        stagedInfo.st_size != written) return false;
    sealed = true;
    inode = stagedInfo.st_ino;
    return true;
}

bool GalleryFiles::Publish(uint64_t inode) {
    const Lock guard(gallery.fd);
    if (guard.fd < 0 || !sealed || inode != stagedInfo.st_ino || !CheckDirectories()) return false;
    const int parent = Parent(target);
    bool missing = false;
    struct stat info{};
    if (!CheckFile(parent, temporary, info, missing) || missing || !Unchanged(info, stagedInfo) ||
        !CheckFile(parent, target.text, info, missing)) return false;
    if (targetInfo.st_ino == 0) {
        // 旧版 Bionic 没有 renameat2 包装，内核原子拒绝同名目标
        if (!missing || syscall(SYS_renameat2, parent, temporary, parent, target.text, RENAME_NOREPLACE) != 0) return false;
    } else {
        if (missing || !target.IsIndex() || !Unchanged(targetInfo, info) ||
            renameat(parent, temporary, parent, target.text) != 0) return false;
    }
    temporary[0] = '\0';
    sealed = false;
    if (target.IsIndex()) indexOpened = false;
    staging.Reset();
    return fsync(parent) == 0 && CheckFile(parent, target.text, info, missing) && !missing &&
           SameObject(stagedInfo, info) && info.st_size == written;
}

bool GalleryFiles::Existing(std::span<const Entry> entries, uint64_t& mask) const {
    if (entries.empty() || entries.size() > 32) return false;
    const Lock guard(gallery.fd);
    if (guard.fd < 0 || !CheckDirectories()) return false;
    mask = 0;
    for (size_t i = 0; i < entries.size(); ++i) {
        const auto& name = entries[i].name;
        Descriptor file;
        struct stat info{};
        bool missing = false;
        if (!OpenFile(Parent(name), name.text, file, info, missing)) return false;
        if (!missing) mask |= 1ULL << i;
    }
    return CheckDirectories();
}

bool GalleryFiles::Remove(std::span<const Entry> entries) {
    if (staging.fd >= 0 || entries.empty() || entries.size() > 32) return false;
    const Lock guard(gallery.fd);
    if (guard.fd < 0 || !CheckDirectories()) return false;
    Descriptor files[32];
    struct stat snapshots[32]{};
    for (size_t i = 0; i < entries.size(); ++i) {
        const auto& entry = entries[i];
        bool missing = false;
        if (!OpenFile(Parent(entry.name), entry.name.text, files[i], snapshots[i], missing)) return false;
        if (entry.name.IsIndex() && indexOpened &&
            (missing != (source.fd < 0) || (!missing && !Unchanged(sourceInfo, snapshots[i])))) return false;
        if (!missing && entry.inode != 0 && entry.inode != snapshots[i].st_ino) files[i].Reset();
    }
    bool indexChanged = false, imagesChanged = false;
    for (size_t i = 0; i < entries.size(); ++i) {
        if (files[i].fd < 0) continue;
        const auto& name = entries[i].name;
        const int parent = Parent(name);
        struct stat info{};
        bool missing = false;
        if (!CheckFile(parent, name.text, info, missing) || missing || !Unchanged(info, snapshots[i]) ||
            unlinkat(parent, name.text, 0) != 0) return false;
        if (name.IsIndex()) {
            indexChanged = true;
            indexOpened = false;
        }
        else imagesChanged = true;
    }
    return (!indexChanged || fsync(gallery.fd) == 0) && (!imagesChanged || fsync(images.fd) == 0);
}
}

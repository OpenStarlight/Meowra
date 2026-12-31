#pragma once

#include <jni.h>
#include <span>

namespace Meowra {
class NativeBridge final {
    JNIEnv* env;

public:
    explicit NativeBridge(JNIEnv* env) : env(env) {}

    bool RegisterClass(const char* name, std::span<const JNINativeMethod> methods, bool (*bind)(JNIEnv*, jclass) = nullptr) const;
};
}

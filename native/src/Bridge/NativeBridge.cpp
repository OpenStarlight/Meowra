#include "Bridge/NativeBridge.h"

namespace Meowra {

bool NativeBridge::RegisterClass(const char* name, std::span<const JNINativeMethod> methods,
                                 bool (*bind)(JNIEnv*, jclass)) const {
    const auto type = env->FindClass(name);
    if (!type) return false;

    const bool registered = (!bind || bind(env, type)) && env->RegisterNatives(type, methods.data(), static_cast<jint>(methods.size())) == JNI_OK;

    env->DeleteLocalRef(type);
    return registered;
}

}

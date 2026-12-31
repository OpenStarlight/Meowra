#include "Bridge/NativeBridge.h"
#include "Feature/ImageCodec/ImageCodec.h"

extern "C" 
JNIEXPORT 
jint
JNICALL 
JNI_OnLoad(JavaVM* vm, void*) {
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) 
        return JNI_ERR;

    const Meowra::NativeBridge bridge(env);

    if (!Meowra::Image::RegisterNatives(bridge)) 
        return JNI_ERR;

    return JNI_VERSION_1_6;
}

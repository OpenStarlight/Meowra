#include "Feature/ImageCodec/ImageCodec.h"
#include "Feature/ImageCodec/JpegThumbnail.h"
#include <android/bitmap.h>

namespace Meowra::Image {
namespace {

jfieldID cancelledField;
jfieldID pixelsField;
jfieldID scaledWidthField;
jfieldID scaledHeightField;
jmethodID prepareMethod;

class BitmapTarget final : public JpegTarget {
    JNIEnv* env;
    jobject request;

public:
    jobject bitmap = nullptr;

    BitmapTarget(JNIEnv* env, jobject request) : env(env), request(request) {}

    bool IsCancelled() const override {
        return env->GetBooleanField(request, cancelledField) == JNI_TRUE;
    }

    int Prepare(int sourceWidth, int sourceHeight, std::span<const uint8_t> exif) override {
        jbyteArray metadata = nullptr;
        if (!exif.empty()) {
            const auto size = (jsize)exif.size();
            metadata = env->NewByteArray(size);
            if (!metadata) return 0;
            env->SetByteArrayRegion(metadata, 0, size, (const jbyte*)exif.data());
            if (env->ExceptionCheck()) return 0;
        }
        const int scale = env->CallIntMethod(request, prepareMethod, sourceWidth, sourceHeight, metadata);
        if (env->ExceptionCheck() || scale < 1 || scale > 8 || IsCancelled()) return 0;
        scaledWidth = env->GetIntField(request, scaledWidthField);
        scaledHeight = env->GetIntField(request, scaledHeightField);
        bitmap = env->GetObjectField(request, pixelsField);
        AndroidBitmapInfo info{};
        if (!bitmap || AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
            info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
            !info.width || !info.height || info.width > scaledWidth || info.height > scaledHeight ||
            scaledWidth > (uint32_t)((sourceWidth * scale + 7) / 8) ||
            scaledHeight > (uint32_t)((sourceHeight * scale + 7) / 8) ||
            info.stride < info.width * 4 || (uint64_t)info.stride * info.height > 8 * 1024 * 1024) return 0;

        void* address = nullptr;
        if (AndroidBitmap_lockPixels(env, bitmap, &address) != ANDROID_BITMAP_RESULT_SUCCESS) return 0;
        if (!address) {
            AndroidBitmap_unlockPixels(env, bitmap);
            return 0;
        }
        pixels = (uint8_t*)address;
        stride = info.stride;
        width = info.width;
        height = info.height;
        return scale;
    }
};

jboolean JNICALL DecodeJpeg(JNIEnv* env, jobject request, jint fd) {
    BitmapTarget target(env, request);
    const bool decoded = DecodeJpegThumbnail(fd, target);
    if (target.pixels && AndroidBitmap_unlockPixels(env, target.bitmap) != ANDROID_BITMAP_RESULT_SUCCESS) return JNI_FALSE;
    return decoded ? JNI_TRUE : JNI_FALSE;
}
}

bool RegisterNatives(const NativeBridge& bridge) {
    const JNINativeMethod methods[] = {
        {"decodeNative", "(I)Z", (void*)DecodeJpeg},
    };

    return bridge.RegisterClass("cn/starlight/meowra/gallery/media/JpegThumbnail",
        methods, [](JNIEnv* env, jclass jpeg) {
        cancelledField = env->GetFieldID(jpeg, "cancelled", "Z");
        if (!cancelledField) return false;

        pixelsField = env->GetFieldID(jpeg, "pixels", "Landroid/graphics/Bitmap;");
        if (!pixelsField) return false;

        scaledWidthField = env->GetFieldID(jpeg, "scaledWidth", "I");
        if (!scaledWidthField) return false;
        scaledHeightField = env->GetFieldID(jpeg, "scaledHeight", "I");
        if (!scaledHeightField) return false;

        prepareMethod = env->GetMethodID(jpeg, "prepare", "(II[B)I");
        return prepareMethod != nullptr;
    });
}
}

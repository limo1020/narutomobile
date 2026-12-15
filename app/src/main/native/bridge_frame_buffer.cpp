#include "bridge_frame_buffer.h"

#include <android/bitmap.h>

#include "latest_frame.h"
#include <android/hardware_buffer.h>

#include "rgba_to_bgr.h"

static LatestFrame<CapturedImage> frames;

void InitFrameBuffers(int width, int height) { frames.reset(width, height); }
void ReleaseFrameBuffers() { frames.reset(); }
CapturedImage LatestImage() { return frames.latest(); }
bool PublishImage(const CapturedImage &image) { return frames.offer(image); }
int64_t GetFrameCount() { return frames.count(); }
bool BlankFrame(int64_t expected) { return frames.blank(expected); }

static bool Convert(const CapturedImage &image, BgrFrame &target) {
    AHardwareBuffer *buffer = nullptr;
    if (AImage_getHardwareBuffer(image.get(), &buffer) != AMEDIA_OK || !buffer) return false;
    AHardwareBuffer_Desc desc{};
    AHardwareBuffer_describe(buffer, &desc);
    if (desc.width != uint32_t(target.width) || desc.height != uint32_t(target.height) ||
        desc.stride < desc.width ||
        (desc.format != AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM &&
         desc.format != AHARDWAREBUFFER_FORMAT_R8G8B8X8_UNORM)) return false;
    void *src = nullptr;
    if (AHardwareBuffer_lock(buffer, AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN, -1, nullptr, &src) != 0)
        return false;
    if (src) ProcessFrameDataV2(static_cast<uint8_t *>(src), target.data.get(),
                               target.width, target.height, int(desc.stride) * 4);
    AHardwareBuffer_unlock(buffer, nullptr);
    return src != nullptr;
}

using FrameLease = LatestFrame<CapturedImage>::Lease;

BRIDGE_API FrameInfo GetLockedPixels() {
    auto frame = frames.read(Convert);
    if (!frame) return {};
    auto *lease = new (std::nothrow) FrameLease(frame);
    if (!lease) return {};
    return {uint32_t(frame->width), uint32_t(frame->height), uint32_t(frame->width * 3),
            uint32_t(frame->bytes), frame->data.get(), lease};
}

BRIDGE_API int UnlockPixels(FrameInfo info) {
    delete static_cast<FrameLease *>(info.frame_ref);
    return 0;
}

static jobject BuildArgb8888BitmapFromBgr(JNIEnv *env, const uint8_t *bgr, int width, int height) {
    jclass bitmapClass = env->FindClass("android/graphics/Bitmap");
    jclass configClass = env->FindClass("android/graphics/Bitmap$Config");
    if (!bitmapClass || !configClass) {
        env->ExceptionClear();
        return nullptr;
    }

    jfieldID argb8888Field = env->GetStaticFieldID(
            configClass, "ARGB_8888", "Landroid/graphics/Bitmap$Config;");
    jmethodID createBitmapMethod = env->GetStaticMethodID(
            bitmapClass, "createBitmap",
            "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
    if (!argb8888Field || !createBitmapMethod) {
        env->ExceptionClear();
        return nullptr;
    }

    jobject argb8888Config = env->GetStaticObjectField(configClass, argb8888Field);
    if (!argb8888Config) {
        env->ExceptionClear();
        return nullptr;
    }

    jobject bitmap = env->CallStaticObjectMethod(bitmapClass, createBitmapMethod, width, height,
                                                 argb8888Config);
    if (env->ExceptionCheck()) {
        // createBitmap 可能因 OOM 抛异常，清除后按失败处理
        env->ExceptionClear();
        return nullptr;
    }
    if (!bitmap) {
        return nullptr;
    }

    void *pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS ||
        !pixels) {
        return nullptr;
    }

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        AndroidBitmap_unlockPixels(env, bitmap);
        return nullptr;
    }

    uint8_t *dst = static_cast<uint8_t *>(pixels);
    const uint8_t *src = bgr;
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            dst[x * 4 + 0] = src[x * 3 + 2];
            dst[x * 4 + 1] = src[x * 3 + 1];
            dst[x * 4 + 2] = src[x * 3 + 0];
            dst[x * 4 + 3] = 255;
        }
        dst += info.stride;
        src += static_cast<size_t>(width) * 3;
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return bitmap;
}

jobject CreateFrameBufferBitmap(JNIEnv *env) {
    auto frame = frames.read(Convert);
    return frame ? BuildArgb8888BitmapFromBgr(env, frame->data.get(), frame->width, frame->height)
                 : nullptr;
}

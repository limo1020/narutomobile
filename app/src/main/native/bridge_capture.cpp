#include "bridge_capture.h"

#include "bridge_frame_buffer.h"
#include "bridge_preview.h"

#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <media/NdkImage.h>
#include <media/NdkImageReader.h>
#include <mutex>

// Serialize setup/release separately from the callback. A rendering frame retains its reader,
// so a slow EGL swap can never block a display restart or race AImageReader_delete.
static std::mutex lifecycleMutex;
static std::mutex callbackMutex;
static std::shared_ptr<AImageReader> activeReader;

static void onImageAvailable(void *, AImageReader *reader) {
    std::lock_guard<std::mutex> lock(callbackMutex);
    if (activeReader.get() != reader) return;
    AImage *image = nullptr;
    if (AImageReader_acquireLatestImage(reader, &image) != AMEDIA_OK || !image) return;
    CapturedImage frame(image, [owner = activeReader](AImage *p) { AImage_delete(p); });
    if (PublishImage(frame) && IsPreviewEnabled()) DispatchPreview();
}

static void releaseLocked() {
    std::shared_ptr<AImageReader> old;
    {
        std::lock_guard<std::mutex> lock(callbackMutex);
        old = std::move(activeReader);
    }
    if (old) AImageReader_setImageListener(old.get(), nullptr);
    DrainPreviewQueue();
    ReleaseFrameBuffers();
    if (old) BlankPreview(GetFrameCount());
}

jobject SetupNativeCapturer(JNIEnv *env, int width, int height) {
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    releaseLocked();
    AImageReader *reader = nullptr;
    // One latest + one being displayed + one pending + two slots for acquireLatestImage.
    media_status_t status = AImageReader_newWithUsage(
            width, height, AIMAGE_FORMAT_RGBA_8888,
            AHARDWAREBUFFER_USAGE_CPU_READ_OFTEN | AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE, 5,
            &reader);
    if (status != AMEDIA_OK || !reader) {
        LOGE("AImageReader_newWithUsage failed: %d", status);
        return nullptr;
    }
    std::shared_ptr<AImageReader> owner(reader, AImageReader_delete);
    ANativeWindow *window = nullptr;
    AImageReader_ImageListener listener{nullptr, onImageAvailable};
    if (AImageReader_getWindow(reader, &window) != AMEDIA_OK || !window ||
        AImageReader_setImageListener(reader, &listener) != AMEDIA_OK) {
        LOGE("Failed to attach capture window or listener");
        return nullptr;
    }
    jobject surface = ANativeWindow_toSurface(env, window);
    if (!surface) return nullptr;
    InitFrameBuffers(width, height);
    {
        std::lock_guard<std::mutex> guard(callbackMutex);
        activeReader = std::move(owner);
    }
    return surface;
}

void ReleaseNativeCapturer() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    releaseLocked();
}

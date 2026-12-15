#ifndef BRIDGE_FRAME_BUFFER_H
#define BRIDGE_FRAME_BUFFER_H

#include "bridge_internal.h"

#include <media/NdkImage.h>
#include <memory>

using CapturedImage = std::shared_ptr<AImage>;
CapturedImage LatestImage();
bool PublishImage(const CapturedImage &image);
void InitFrameBuffers(int width, int height);
void ReleaseFrameBuffers();
jobject CreateFrameBufferBitmap(JNIEnv *env);
int64_t GetFrameCount();

// 把当前帧换成黑帧，换了才返回 true。截图照常成功，尺寸不变
// expectedFrameCount 为调用方判定时读到的帧计数，对不上就不换
bool BlankFrame(int64_t expectedFrameCount);

#endif // BRIDGE_FRAME_BUFFER_H

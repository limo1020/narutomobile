#pragma once

#include <cstdint>

namespace man_preview {
constexpr int64_t interval(int fps) { return 1000000000LL / fps; }

// These limits affect only EGL swaps. The image reader and frame cache run independently.
constexpr int64_t cadence(int64_t target, bool small) {
    if (target == interval(8)) return interval(small ? 4 : 8);
    if (target == interval(20)) return interval(small ? 8 : 15);
    return small ? interval(12) : target;
}
}  // namespace man_preview

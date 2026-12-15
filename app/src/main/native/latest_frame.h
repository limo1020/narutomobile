#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <new>
#include <utility>

// Camera/display rate and the number of screenshots requested by the task are independent.
// Retain the source, not just the hardware buffer: returning an AImage to its reader
// would allow the producer to overwrite even a reference-counted hardware buffer.
struct BgrFrame {
    int width, height;
    size_t bytes;
    std::unique_ptr<uint8_t[]> data;
    BgrFrame(int w, int h) : width(w), height(h), bytes(size_t(w) * h * 3),
                             data(new (std::nothrow) uint8_t[bytes]) {}
};

template<class Source>
class LatestFrame {
    std::mutex mutex;
    int width = 0, height = 0;
    std::atomic<int64_t> arrivals{0};
    Source pending{};
    // Read leases survive release/reconfiguration. Never overwrite a leased slot.
    std::array<std::shared_ptr<BgrFrame>, 3> slots{};
    int cached = -1;

public:
    using Lease = std::shared_ptr<const BgrFrame>;

    void reset(int w = 0, int h = 0) {
        std::lock_guard<std::mutex> lock(mutex);
        width = w;
        height = h;
        pending = {};
        cached = -1;
        slots = {};
        arrivals.store(0);
    }

    int64_t count() const { return arrivals.load(); }

    Source latest() {
        std::lock_guard<std::mutex> lock(mutex);
        return pending;
    }

    bool offer(Source source) {
        std::lock_guard<std::mutex> lock(mutex);
        if (!source || width <= 0 || height <= 0) return false;
        pending = std::move(source);
        cached = -1;
        ++arrivals;
        return true;
    }

    bool blank(int64_t expected) {
        std::lock_guard<std::mutex> lock(mutex);
        if (!pending || count() != expected) return false;
        pending = {};
        cached = -1;
        return true;
    }

    template<class Convert>
    Lease read(Convert convert) {
        std::lock_guard<std::mutex> lock(mutex);
        if (width <= 0 || height <= 0) return {};
        if (cached >= 0) return slots[cached];
        for (int i = 0; i < int(slots.size()); ++i) {
            auto &slot = slots[i];
            if (slot.use_count() > 1) continue;
            if (!slot) slot = std::make_shared<BgrFrame>(width, height);
            if (!slot->data) {
                slot.reset();
                return {};
            }
            if (pending) {
                if (!convert(pending, *slot)) return {}; // retry this image on the next read
            } else {
                std::memset(slot->data.get(), 0, slot->bytes);
            }
            cached = i;
            return slot;
        }
        return {}; // all three generations pinned; never pass an old screenshot off as new
    }
};

// Standalone C++17 test. Run with assertions enabled, optimized, outside the APK.
#include "../../main/native/latest_frame.h"
#include "../../main/native/preview_cadence.h"
#include "../../main/native/rgba_to_bgr.h"
#include <cassert>
#include <chrono>
#include <cstdio>
#include <random>
#include <thread>
#include <vector>

using Store = LatestFrame<std::shared_ptr<int>>;
static void properties() {
    std::mt19937 rng(0x1425);
    Store s;
    int calls = 0;
    bool fail = false;
    auto unpack = [&](auto image, BgrFrame &f) {
        ++calls;
        if (fail) return false;
        std::memset(f.data.get(), *image, f.bytes);
        return true;
    };
    std::vector<std::pair<Store::Lease, int>> held;
    int width = 0, value = 0;
    int64_t count = 0;
    bool fresh = false;
    for (int i = 0; i < 100000; ++i) {
        switch (rng() % 12) {
        case 0: case 1:
            width = (rng() % 3 == 0) ? 0 : int(rng() % 64 + 1);
            s.reset(width, width);
            value = 0; count = 0; fresh = false;
            break;
        case 2: case 3: case 4: case 5: {
            int next = int(rng() % 255 + 1);
            assert(s.offer(std::make_shared<int>(next)) == (width > 0));
            if (width) { value = next; ++count; fresh = true; }
            break;
        }
        case 6: {
            bool current = rng() % 2;
            bool ok = current && value != 0;
            assert(s.blank(current ? count : count - 1) == ok);
            if (ok) { value = 0; fresh = false; }
            break;
        }
        case 7:
            if (!held.empty()) held.erase(held.begin());
            break;
        default: {
            fail = rng() % 6 == 0;
            int before = calls;
            auto p = s.read(unpack);
            assert(calls - before <= 1);
            if (!fresh) assert(calls == before);
            if (!width || (fresh && fail)) assert(!p);
            else if (!p) assert(held.size() >= 3);
            else {
                assert(p->width == width && p->height == width && p->bytes == size_t(width * width * 3));
                assert(p->data[0] == value && p->data[p->bytes - 1] == value);
                assert(calls - before == int(fresh));
                fresh = false;
                if (held.size() < 6 && rng() % 2) held.emplace_back(p, value);
            }
        }}
        assert(s.count() == count);
        const auto last = s.latest();
        assert((last ? *last : 0) == value);
        for (const auto &item : held) assert(item.first->data[0] == item.second);
    }
    for (int w = 1; w <= 257; ++w) {
        int stride = 4 * w + int(rng() % 20) * 4;
        std::vector<uint8_t> rgba(5 * stride), bgr(w * 15 + 1, 77);
        for (auto &v : rgba) v = uint8_t(rng());
        ProcessFrameDataV2(rgba.data(), bgr.data(), w, 5, stride);
        for (int i = 0; i < w * 5; ++i)
            for (int j = 0; j < 3; ++j)
                assert(bgr[i * 3 + j] == rgba[(i / w) * stride + i % w * 4 + 2 - j]);
        assert(bgr.back() == 77);
    }
    s.reset(30,30);
    auto reader = [&] {
        for (int i = 0; i < 20000; ++i) {
            auto f = s.read([](auto src, BgrFrame &out) {
                std::memset(out.data.get(), *src, out.bytes);
                return true;
            });
            if (f) {
                const auto v = f->data[0];
                for (size_t j = 1; j < f->bytes; j += 41) assert(f->data[j] == v);
            }
        }
    };
    std::thread a(reader), b(reader), d(reader);
    for (int i = 0; i < 50000; ++i) {
        if (i % 97 == 0) s.reset(30,30);
        s.offer(std::make_shared<int>(i));
        if (i % 19 == 0) s.blank(s.count());
    }
    a.join(); b.join(); d.join();
    std::puts("PASS: 100000 state transitions, 257 row widths, 3 concurrent readers");
}

// Every trace of length <= 7 over these six operations is a prefix of a tested trace.
// The oracle knows only a generation number, blank/nonblank and immutable reader leases.
static void exhaustive() {
    constexpr int length = 7;
    int traces = 1;
    for (int i = 0; i < length; ++i) traces *= 6;
    for (int code = 0; code < traces; ++code) {
        Store frames;
        frames.reset(1,1);
        std::vector<std::pair<Store::Lease, int>> readers;
        int steps = code, value = 0, count = 0;
        bool needsConversion = false;
        for (int i = 0; i < length; ++i, steps /= 6) {
            switch (steps % 6) {
            case 0:
                value = i + 1;
                ++count;
                needsConversion = true;
                assert(frames.offer(std::make_shared<int>(value)));
                break;
            case 1: {
                int calls = 0;
                auto result = frames.read([&](auto src, BgrFrame &dst) {
                    ++calls;
                    dst.data[0] = uint8_t(*src);
                    return true;
                });
                if (result) {
                    assert(result->data[0] == value && calls == int(needsConversion));
                    needsConversion = false;
                    readers.emplace_back(result, value);
                } else {
                    assert(readers.size() >= 3 && calls == 0);
                }
                break;
            }
            case 2:
                if (!readers.empty()) readers.erase(readers.begin());
                break;
            case 3:
                assert(frames.blank(count) == (value != 0));
                value = 0;
                needsConversion = false;
                break;
            case 4:
                assert(!frames.blank(count - 1));
                break;
            case 5:
                frames.reset(1,1);
                value = count = 0;
                needsConversion = false;
                break;
            }
            assert(frames.count() == count);
            for (const auto &reader : readers) assert(reader.first->data[0] == reader.second);
        }
    }
    std::printf("PASS: %d exhaustive traces, depth %d\n",traces,length);
}

int main() {
    using namespace man_preview;
    for (int fps : {30, 60, 90, 120}) {
        assert(cadence(interval(fps), true) == interval(12));
        assert(cadence(interval(fps), false) == interval(fps));
    }
    assert(cadence(interval(20), true) == interval(8));
    assert(cadence(interval(20), false) == interval(15));
    assert(cadence(interval(8), true) == interval(4));
    assert(cadence(interval(8), false) == interval(8));
    std::puts("PASS: 12 preview cadence checks");
    exhaustive();
    properties();
    constexpr int w = 1280, h = 720, iterations = 1200;
    std::vector<uint8_t> pixels(w*h*4, 42);
    volatile int checksum = 0;
    for (int interval : {1, 10, 30, 120}) {
        int conversions = 0;
        Store frames;
        frames.reset(w,h);
        auto start = std::chrono::steady_clock::now();
        for (int i = 1; i <= iterations; ++i) {
            frames.offer(std::make_shared<int>(i));
            if (i % interval) continue;
            auto p = frames.read([&](auto, BgrFrame &out) {
                ++conversions;
                ProcessFrameDataV2(pixels.data(), out.data.get(), w,h,w*4);
                return true;
            });
            checksum += p->data[i];
        }
        auto elapsed = std::chrono::duration<double,std::milli>(std::chrono::steady_clock::now() - start).count();
        assert(conversions == iterations / interval && frames.count() == iterations);
        std::printf("1200 incoming frames, 1 read per %d, conversions %d, CPU path %.3f ms\n",interval,conversions,elapsed);
    }
    return checksum ? 0 : 1;
}

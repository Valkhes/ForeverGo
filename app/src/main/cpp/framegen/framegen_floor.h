#pragma once
// Whether the game runs fast enough for an engine with a floor. No Vulkan or Android, so app/src/test/cpp can drive it.
#include <algorithm>
#include <cstddef>
#include <cstdint>

// Pauses below the floor and comes back at the floor, not above it: a game capped at 20 or 25 FPS may never go higher.
// What keeps it from flapping is the average over two seconds, which then has to hold for another while.
class FramegenFloor {
public:
    explicit FramegenFloor(double fps) : floor_(fps) {}

    // Call for every real frame. False while the engine should make nothing.
    bool allows(uint64_t nowNs) {
        if (count_ && nowNs - at(0) > kBreakNs) count_ = 0;
        times_[next_++ % kFrames] = nowNs;
        count_ = std::min(count_ + 1, kFrames);
        if (count_ <= kSettle) return false;

        const double fps = (double)(count_ - 1) * 1e9 / (double)(nowNs - at(count_ - 1));
        if (fps < floor_ - kPauseBelow) {
            paused_ = true;
            goodSinceNs_ = 0;
        } else if (paused_ && fps >= floor_ - kReturnBelow) {
            if (!goodSinceNs_) goodSinceNs_ = nowNs;
            if (nowNs - goodSinceNs_ >= kWaitNs) paused_ = false;
        }
        return !paused_;
    }

    bool paused() const { return paused_; }
    void reset() { *this = FramegenFloor(floor_); }

private:
    // A 20 FPS cap measures as 19.8 to 20.1, so both stay under that.
    static constexpr double kPauseBelow = 0.8;
    static constexpr double kReturnBelow = 0.4;
    // The average runs over this many frames, two seconds at 20 FPS, so one hitch doesn't pause.
    static constexpr size_t kFrames = 41;
    static constexpr size_t kSettle = 12;
    static constexpr uint64_t kBreakNs = 500'000'000;
    static constexpr uint64_t kWaitNs = 1'000'000'000;

    uint64_t at(size_t back) const { return times_[(next_ - 1 - back) % kFrames]; }

    double floor_;
    uint64_t times_[kFrames]{};
    size_t next_ = 0, count_ = 0;
    uint64_t goodSinceNs_ = 0;
    bool paused_ = false;
};

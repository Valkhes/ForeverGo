#pragma once

#include <cstdint>
#include <deque>
#include <mutex>
#include <string>

// Everything frame generation has to say about itself, as lines of `kind key=value ...`. The renderer is the only
// writer; whatever log the app keeps takes the lines from here (VulkanRenderer.takeFrameGenerationReport).
class FramegenReport {
public:
    // Goes to logcat at once (tag FrameGen) and waits here for take(), which drops the oldest past a limit.
    void line(const char* format, ...) __attribute__((format(printf, 2, 3)));

    // The lines since the last call, oldest first, one per row.
    std::string take();

private:
    std::mutex mutex_;
    std::deque<std::string> lines_;
};

// What one stats line is made from, gathered over a few seconds.
struct FramegenWindow {
    uint64_t startNs = 0;
    uint64_t real = 0;
    uint64_t made = 0;
    uint64_t onScreenStart = 0;
    uint64_t dropped = 0;
    uint64_t presentErrors = 0;
    // GPU time, only over the sampled frames: taking the real frame in, and making the new ones.
    double prepareMs = 0.0;
    double makeMs = 0.0;
    uint32_t samples = 0;
    uint32_t sampledFrames = 0;
    // Only when the driver reports when images were shown: refreshes between two of them, and from a real frame's arrival
    // until it was on screen.
    static constexpr int kGaps = 12;
    uint32_t gaps[kGaps]{};
    double realDelayMs = 0.0;
    uint32_t realDelays = 0;
};

#pragma once
// Timing math of the Dev even-spacing trial, kept free of Vulkan and JNI so a host test can drive it (app/src/test/cpp).
// It only looks at when images arrive and are shown, so it is the same for every engine. All times are CLOCK_MONOTONIC
// nanoseconds.
#include <algorithm>
#include <cmath>
#include <cstdint>

namespace fgs {

constexpr int64_t STALE_NS = 500'000'000;
constexpr double MAX_PERIOD_NS = 100e6;
constexpr double MAX_AHEAD_NS = 150e6;
constexpr double PERIOD_SMOOTHING = 0.15;
constexpr double PERIOD_JUMP = 0.35;
constexpr double DELAY_SMOOTHING = 0.1;
constexpr int WARM_INTERVALS = 8;

// Smoothed time between the fresh images of one window. Cursor redraws never get here; two windows that take turns keep it cold.
struct SourcePeriod {
    uint64_t count = 0;
    int64_t window = 0;
    int64_t lastNs = 0;
    double periodNs = 0;
    int intervals = 0;
    int jumps = 0;

    void fresh(int64_t id, int64_t nowNs) {
        const int64_t gap = nowNs - lastNs;
        const bool broken = lastNs == 0 || id != window || gap <= 0 || gap > STALE_NS;
        count++;
        window = id;
        lastNs = nowNs;
        if (broken) { intervals = 0; jumps = 0; return; }

        // One odd gap is a hitch. Two in a row are a new frame rate, such as another cap: start over.
        if (intervals > 0 && std::fabs(gap - periodNs) > periodNs * PERIOD_JUMP) {
            if (++jumps < 2) return;
            intervals = 0;
        }
        jumps = 0;
        if (intervals == 0) periodNs = (double)gap;
        else periodNs += (gap - periodNs) * std::max(PERIOD_SMOOTHING, 1.0 / (intervals + 1));
        intervals++;
    }

    bool warm() const { return intervals >= WARM_INTERVALS; }
};

constexpr uint32_t MAX_MADE = 3;

// What one pass asks for. An image without a time goes out as it does without the trial; the first always does.
struct Plan {
    int64_t arrivalNs = 0;             // when the pass's fresh image arrived; 0 = no fresh image
    int64_t shownNs[MAX_MADE + 1]{};   // refresh each image should reach, the original after the generated ones
    int64_t earliestNs[MAX_MADE + 1]{};// the time to hand to the display for it, 0 = none
    bool planned = false;
};

// Where the refreshes are and how long a fresh image needs to reach the display, learned from the first generated image of
// each pass.
struct DisplayPhase {
    double refreshNs = 0;
    double delayNs = 0;
    int64_t vsyncNs = 0;  // a refresh that happened; 0 = nothing learned yet

    void reset(double refresh) { *this = {}; refreshNs = refresh; }

    // `queued`: the image before it was shown one refresh earlier, so this one may only have waited for that. Counting the
    // wait as delay would move the next images later, which makes the next wait longer.
    void firstShown(int64_t arrivalNs, int64_t shownNs, bool queued) {
        const double seen = (double)(shownNs - arrivalNs);
        if (seen <= 0 || refreshNs <= 0) return;
        // The image was ready somewhere in the refresh before it was shown, on average in the middle.
        const double middle = seen - refreshNs / 2;
        if (!vsyncNs) delayNs = middle;
        else if (!queued || middle < delayNs) delayNs += (middle - delayNs) * DELAY_SMOOTHING;
        if (!queued) delayNs = std::max(delayNs, seen - refreshNs);
        delayNs = std::min(delayNs, seen);
        vsyncNs = shownNs;
    }

    int64_t refreshAt(double ns) const {
        return vsyncNs + (int64_t)std::llround(std::ceil((ns - vsyncNs) / refreshNs) * refreshNs);
    }

    // `made` generated images and then the original, spread over one source period.
    Plan plan(const SourcePeriod& source, int64_t nowNs, uint32_t made) const {
        Plan p;
        p.arrivalNs = source.lastNs;
        if (made == 0 || made > MAX_MADE || !vsyncNs || nowNs - vsyncNs > STALE_NS || !source.warm()) return p;
        const double apart = source.periodNs / (made + 1);
        // Up to one refresh apart is what the queue does already.
        if (apart < refreshNs * 1.05 || source.periodNs > MAX_PERIOD_NS) return p;

        // All are rounded from the unrounded time, so a distance that is no whole number of refreshes spreads out evenly.
        const double ready = source.lastNs + delayNs;
        const int64_t original = refreshAt(ready + made * apart);
        if (original <= nowNs || original - nowNs > MAX_AHEAD_NS) return p;

        p.planned = true;
        for (uint32_t i = 0; i <= made; i++) {
            p.shownNs[i] = refreshAt(ready + i * apart);
            // Half a refresh early: the display compares with its own prediction, which is never exactly the same.
            if (i) p.earliestNs[i] = p.shownNs[i] - (int64_t)(refreshNs / 2);
        }
        return p;
    }
};

}  // namespace fgs

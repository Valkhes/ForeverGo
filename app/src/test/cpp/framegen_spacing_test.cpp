// Host test of the even-spacing math (framegen_spacing.h). Run: tools/test_framegen.sh
#undef NDEBUG
#include "framegen_spacing.h"
#include <cassert>
#include <cstdio>
#include <vector>

using namespace fgs;

static constexpr double MS = 1e6;
static constexpr double REFRESH = 1e9 / 120;

struct Shown { int64_t arrival, at; bool first; };

// A FIFO display at 120 Hz: one image per refresh, in order, not before it is ready or before its requested time.
// Feedback comes back five images late, as from Android's loader.
struct Display {
    double readyNs = 14 * MS;  // fresh image to all images of its pass ready
    uint32_t made = 1;
    SourcePeriod source;
    DisplayPhase phase;
    std::vector<Shown> images;
    size_t read = 0;
    double last = 0, t = 1e9;
    int planned = 0, passes = 0;

    Display(uint32_t generated, double start) : made(generated) {
        phase.reset(REFRESH);
        t += start * REFRESH;
    }

    void pass(double arrivalNs) {
        const int64_t arrival = (int64_t)arrivalNs, now = arrival + (int64_t)(2 * MS);
        source.fresh(1, arrival);
        for (; read + 4 < images.size() && images[read].at <= now; read++) {
            const bool queued = read && images[read].at - images[read - 1].at < REFRESH * 1.5;
            if (images[read].first) phase.firstShown(images[read].arrival, images[read].at, queued);
        }
        const Plan plan = phase.plan(source, now, made);
        assert(!plan.earliestNs[0]);
        for (uint32_t i = 0; i <= made; i++) {
            double at = std::max(arrival + readyNs, last + REFRESH / 2);
            if (plan.earliestNs[i]) at = std::max(at, (double)plan.earliestNs[i]);
            last = std::ceil(at / REFRESH) * REFRESH;
            images.push_back({arrival, (int64_t)std::llround(last), i == 0});
        }
        passes++;
        planned += plan.planned;
    }

    void run(double fps, int frames) {
        for (int i = 0; i < frames; i++) pass(t += 1e9 / fps);
    }

    // How often each number of refreshes lay between two images, over the last `n` gaps.
    std::vector<int> gaps(size_t n) const {
        std::vector<int> out(16);
        for (size_t i = images.size() - n; i < images.size(); i++) {
            out[std::min<long>(15, std::lround((images[i].at - images[i - 1].at) / REFRESH))]++;
        }
        return out;
    }
    double delayMs() const { return (images.back().at - images.back().arrival) / MS; }
};

// Every gap must be one of the two whole numbers of refreshes around the ideal one, from any start against the refresh.
static void even(uint32_t made, double fps) {
    const double ideal = 120 / fps / (made + 1);
    const int low = (int)std::floor(ideal + 1e-6), high = (int)std::ceil(ideal - 1e-6);
    for (int step = 0; step < 20; step++) {
        Display d(made, step / 20.0 + 0.013);
        d.run(fps, 400);
        const int n = 200 * (int)(made + 1);
        const auto gaps = d.gaps(n);
        assert(gaps[low] + (low != high ? gaps[high] : 0) == n);
        assert(d.planned > d.passes * 9 / 10);
        // The wait for its turn never becomes a longer delay: ready, the spread, and at most two refreshes of rounding.
        assert(d.delayMs() < 14 + 1000 / fps * made / (made + 1) + 2 * REFRESH / MS);
    }
}

// Without a plan the images go out back to back, which is what the trial is for.
static void uneven() {
    Display d(1, 0.3);
    d.phase.reset(0);
    d.run(25, 100);
    assert(!d.planned && d.gaps(100)[1] == 50);
}

// Arrivals a few ms early or late, as from a real game: nearly all gaps stay within one refresh of even, and the delay
// doesn't creep up.
static void jitter(uint32_t made) {
    Display d(made, 0.4);
    unsigned seed = 1;
    for (int i = 0; i < 2000; i++) {
        seed = seed * 1103515245 + 12345;
        d.readyNs = (12 + (seed >> 16) % 5) * MS;
        d.pass((d.t += 40 * MS) + ((int)((seed >> 8) % 7) - 3) * MS);
    }
    const int n = 1000 * (int)(made + 1), ideal = 5 / (int)(made + 1);
    const auto gaps = d.gaps(n);
    int near = 0;
    for (int g = std::max(1, ideal - 1); g <= ideal + 2; g++) near += gaps[g];
    printf("%ux at 25 with jitter: %d %% near even, delay %.1f ms\n", made + 1, 100 * near / n, d.delayMs());
    assert(near > n * 95 / 100 && d.delayMs() < 14 + 40.0 * made / (made + 1) + 3 * REFRESH / MS);
}

// Another cap: back to back while the new rate is measured, then even again.
static void capChange() {
    Display d(1, 0.313);
    d.run(20, 60);
    assert(d.gaps(60)[3] == 60);
    const int before = d.planned;
    d.run(35, 8);
    assert(d.planned <= before + 2);
    d.run(35, 60);
    assert(d.gaps(60)[1] + d.gaps(60)[2] == 60 && d.gaps(60)[2] > 40);
}

static void sourceResets() {
    SourcePeriod s;
    int64_t t = 1'000'000'000;
    auto feed = [&](int64_t window, double ms, int n) { for (int i = 0; i < n; i++) s.fresh(window, t += (int64_t)(ms * MS)); };
    feed(1, 50, WARM_INTERVALS);
    assert(!s.warm());
    feed(1, 50, 1);
    assert(s.warm() && std::fabs(s.periodNs - 50 * MS) < 1);
    feed(1, 90, 1);  // one hitch changes nothing
    feed(1, 50, 1);
    assert(s.warm() && std::fabs(s.periodNs - 50 * MS) < 1);
    feed(2, 50, 1);  // another window
    assert(!s.warm());
    feed(2, 50, 20);
    assert(s.warm());
    feed(2, 600, 1);  // back from the background
    assert(!s.warm());
    for (int i = 0; i < 40; i++) { feed(1, 25, 1); feed(2, 25, 1); }  // two windows in turn
    assert(!s.warm());
    assert(s.count == 9 + 2 + 21 + 1 + 80);
}

static void noPlanWithoutFeedback() {
    Display d(1, 0);
    d.run(20, 60);
    const int64_t now = d.source.lastNs + (int64_t)(2 * MS);
    assert(d.phase.plan(d.source, now, 1).planned);
    assert(!d.phase.plan(d.source, now, 0).planned);
    assert(!d.phase.plan(d.source, d.phase.vsyncNs + STALE_NS + 1, 1).planned);  // feedback stopped
    DisplayPhase changed = d.phase;
    changed.reset(1e9 / 60);  // another refresh rate, or a new swapchain
    assert(!changed.plan(d.source, now, 1).planned);
    changed.firstShown(now, now, false);  // no display time
    assert(!changed.plan(d.source, now, 1).planned);

    for (uint32_t made : {1u, 3u}) {  // 60 at 2x and 30 at 4x fill every refresh by themselves
        Display full(made, 0);
        full.run(120.0 / (made + 1), 60);
        assert(!full.planned);
    }
}

int main() {
    uneven();
    for (uint32_t made : {1u, 2u, 3u}) {
        for (double fps : {20.0, 25.0}) even(made, fps);
        jitter(made);
    }
    even(1, 30);
    even(1, 35);
    even(2, 30);
    capChange();
    sourceResets();
    noPlanWithoutFeedback();
    puts("framegen_spacing_test: ok");
}

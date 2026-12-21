// Host test of when present semaphores and retired swapchains may be reused or destroyed (framegen_retire.h).
// Run: tools/test_framegen.sh
#undef NDEBUG
#include "framegen_retire.h"
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <map>
#include <vector>

using Retirement = PresentRetirement<int, 2>;

static void basics() {
    Retirement r;
    r.swapchain(3);
    r.presented(0);
    r.presented(1);
    r.retire(7);
    r.swapchain(3);
    r.submitted(0, 2);
    assert(r.passed(0).empty());

    // Image 0 of the new swapchain is presented, but only its next acquire proves that present done.
    r.presented(0);
    r.submitted(1, 1);
    assert(r.passed(1).empty() && r.waiting() == 1);
    r.submitted(0, 0);
    assert(r.waiting() == 1);
    const auto free = r.passed(0);
    assert(free.size() == 1 && free[0] == 7 && r.waiting() == 0);

    // A submit that failed never reports, so its slot proves nothing.
    r.retire(8);
    r.presented(1);
    assert(r.passed(1).empty() && r.passed(0).empty());
    assert(r.all().size() == 1 && r.waiting() == 0);
}

// A queue whose presents finish waiting for their semaphores late and in order, as a driver may. The renderer rules
// are replayed on it, and every reuse or destruction is checked against what the presentation engine still holds.
struct Model {
    explicit Model(bool old) : oldRules(old) {}
    bool oldRules;
    uint32_t seed = 12345;
    uint32_t rnd(uint32_t n) { seed = seed * 1103515245u + 12345u; return (seed >> 16) % n; }

    static constexpr uint32_t SLOTS = 2, IMAGES = 5;
    int now = 0, lastPresentDone = 0, swapchainId = 0;
    int fenceAt[SLOTS]{};
    std::map<int, int> semaphoreDone;        // semaphore -> when the present waiting for it is done
    std::map<int, int> swapchainDone;        // swapchain -> when its last present is done
    std::vector<int> imageSemaphore, frameSemaphore{1000, 1001};
    int imageReleased[IMAGES]{};
    int nextSemaphore = 1;
    struct Old { int swapchain; std::vector<int> semaphores; };
    PresentRetirement<Old, SLOTS> retired;
    int violations = 0;
    size_t waitingAtEnd = 0;

    void destroy(const Old& old) {
        if (swapchainDone[old.swapchain] > now) violations++;
        for (int s : old.semaphores) if (semaphoreDone[s] > now) violations++;
    }

    void newSwapchain() {
        swapchainId++;
        imageSemaphore.clear();
        for (uint32_t i = 0; i < IMAGES; i++) imageSemaphore.push_back(nextSemaphore++);
        std::fill(imageReleased, imageReleased + IMAGES, now);
        retired.swapchain(IMAGES);
    }

    void rebuild() {
        for (int f : fenceAt) now = std::max(now, f);
        const Old old{swapchainId, imageSemaphore};
        if (oldRules) destroy(old);
        else retired.retire(old);
        newSwapchain();
    }

    int acquire(std::vector<uint32_t>& taken) {
        uint32_t best = IMAGES;
        for (uint32_t i = 0; i < IMAGES; i++) {
            if (std::find(taken.begin(), taken.end(), i) != taken.end()) continue;
            if (best == IMAGES || imageReleased[i] < imageReleased[best]) best = i;
        }
        taken.push_back(best);
        // The acquire returns at once; its semaphore signals when the image's last present is done.
        return imageReleased[best];
    }

    void frame(uint32_t t) {
        const uint32_t slot = t % SLOTS;
        now = std::max(now + 1, fenceAt[slot]);
        for (const Old& old : retired.passed(slot)) destroy(old);
        if (t % 23 == 22) rebuild();

        // Stretches of no generated frame, as with an engine warming up or frame generation off.
        const uint32_t generated = t % 100 < 30 ? 0 : rnd(3);
        std::vector<uint32_t> images;
        int ready = now;
        for (uint32_t i = 0; i <= generated; i++) ready = std::max(ready, acquire(images));
        const int signalled = ready + 1;
        fenceAt[slot] = signalled;
        for (uint32_t image : images) retired.submitted(slot, image);

        for (uint32_t i = 0; i <= generated; i++) {
            const uint32_t image = images[i];
            // The real frame is images[0]; the old rules gave it a semaphore of its frame slot when nothing was made.
            const int semaphore = oldRules && i == 0 && generated == 0 ? frameSemaphore[slot] : imageSemaphore[image];
            if (semaphoreDone[semaphore] > signalled) violations++;
            lastPresentDone = std::max(lastPresentDone, signalled + 1 + (int)rnd(6));
            semaphoreDone[semaphore] = lastPresentDone;
            swapchainDone[swapchainId] = lastPresentDone;
            imageReleased[image] = lastPresentDone;
            retired.presented(image);
        }
    }

    int run() {
        newSwapchain();
        for (uint32_t t = 0; t < 2000; t++) frame(t);
        waitingAtEnd = retired.waiting();
        now = lastPresentDone;
        for (const Old& old : retired.all()) destroy(old);
        return violations;
    }
};

int main() {
    basics();

    const int before = Model(true).run();
    const int after = Model(false).run();
    std::printf("framegen_retire_test: old rules %d violations, new rules %d\n", before, after);
    assert(before > 0);
    assert(after == 0);

    // Nothing piles up while presents keep coming: at most the last rebuild still waits.
    Model model(false);
    model.run();
    assert(model.waitingAtEnd <= 1);
    return 0;
}

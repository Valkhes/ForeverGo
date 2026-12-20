// What VK_GOOGLE_display_timing says about the images on screen, and the Dev even-spacing trial: it asks the display to
// spread the images of one pass over the source period. Dev builds only. Nothing here waits. Everything except the source
// samples runs on the render thread.
#include "VulkanRendererContext.h"

#include <ctime>

// Android's Vulkan loader passes the time on as it is, and this value is the window's "no timestamp" default. The loader
// skips 0, which would leave the image before's time on the window.
static constexpr uint64_t NO_TIME = (uint64_t)INT64_MIN;
static constexpr int64_t REFRESH_CHECK_NS = 1'000'000'000;

std::atomic<int> VulkanRendererContext::spacingMode{SPACING_NONE};

int64_t VulkanRendererContext::spacingClock() {
    timespec t{};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (int64_t)t.tv_sec * 1'000'000'000 + t.tv_nsec;
}

void VulkanRendererContext::spacingSwapchain(VkPresentModeKHR mode) {
    spacingFifo = mode == VK_PRESENT_MODE_FIFO_KHR;
    spacingPhase.reset(0);
    spacingRefreshCheckNs = 0;
    for (auto& s : spacingSent) s = {};
    spacingShown = {};
}

void VulkanRendererContext::spacingCheckRefresh(int64_t now) {
    if (spacingRefreshCheckNs && now - spacingRefreshCheckNs < REFRESH_CHECK_NS) return;
    spacingRefreshCheckNs = now;
    VkRefreshCycleDurationGOOGLE cycle{};
    if (vk_.GetRefreshCycleDurationGOOGLE(device, swapchain, &cycle) != VK_SUCCESS) return;
    const double refresh = (double)cycle.refreshDuration, known = spacingPhase.refreshNs;
    if (refresh <= 0 || std::fabs(refresh - known) <= known * 0.02) return;
    spacingPhase.reset(refresh);
}

void VulkanRendererContext::spacingFeedback() {
    VkPastPresentationTimingGOOGLE past[16];
    uint32_t n = 16;
    const VkResult res = vk_.GetPastPresentationTimingGOOGLE(device, swapchain, &n, past);
    if (res != VK_SUCCESS && res != VK_INCOMPLETE) return;

    for (uint32_t i = 0; i < n; i++) {
        SpacingImage shown = spacingSent[past[i].presentID % SPACING_IMAGES];
        shown.shownNs = (int64_t)past[i].actualPresentTime;
        if (shown.id != past[i].presentID || shown.shownNs <= 0) continue;

        const double refresh = spacingPhase.refreshNs;
        const bool follows = spacingShown.id + 1 == shown.id && shown.shownNs > spacingShown.shownNs;
        const double gap = follows ? (double)(shown.shownNs - spacingShown.shownNs) : 0;
        spacingShown = shown;
        if (follows && refresh > 0) {
            const int refreshes = (int)std::lround(gap / refresh);
            framegenWindow.gaps[std::min(std::max(refreshes, 1), FramegenWindow::kGaps) - 1]++;
        }
        if (!shown.arrivalNs) continue;
        if (shown.first) spacingPhase.firstShown(shown.arrivalNs, shown.shownNs, follows && gap < refresh * 1.5);
        if (shown.original) {
            framegenWindow.realDelayMs += (double)(shown.shownNs - shown.arrivalNs) / 1e6;
            framegenWindow.realDelays++;
        }
    }
}

fgs::Plan VulkanRendererContext::spacingPlan(const fgs::SourcePeriod& source, uint32_t generated) {
    const int64_t now = spacingClock();
    spacingCheckRefresh(now);
    spacingFeedback();
    const bool fresh = source.count != spacingSeen;
    spacingSeen = source.count;
    if (!fresh) return {};
    if (spacingFifo && spacingMode.load() == SPACING_EVEN) return spacingPhase.plan(source, now, generated);

    fgs::Plan none;
    none.arrivalNs = source.lastNs;
    return none;
}

void VulkanRendererContext::spacingStamp(VkPresentInfoKHR& info, SpacingTimes& times, uint32_t index, uint32_t generated,
                                         const fgs::Plan& plan) {
    const uint32_t id = ++spacingLastId;
    spacingSent[id % SPACING_IMAGES] = {id, index == 0 && generated > 0, index == generated, plan.arrivalNs, 0};
    const int64_t earliest = index < std::size(plan.earliestNs) ? plan.earliestNs[index] : 0;
    times.time = {id, earliest ? (uint64_t)earliest : NO_TIME};
    times.info = {VK_STRUCTURE_TYPE_PRESENT_TIMES_INFO_GOOGLE, nullptr, 1, &times.time};
    info.pNext = &times.info;
}

// How many refreshes passed between two images on screen, as `1:120 4:119`; the last one counts everything longer.
std::string VulkanRendererContext::spacingStats() const {
    if (!spacingTiming) return "";
    const FramegenWindow& w = framegenWindow;
    std::string gaps;
    for (int i = 0; i < FramegenWindow::kGaps; i++) {
        if (w.gaps[i]) gaps += (gaps.empty() ? "" : " ") + std::to_string(i + 1) + ":" + std::to_string(w.gaps[i]);
    }
    char text[256];
    snprintf(text, sizeof(text), " spacing=\"%s\" refresh_ms=%.2f refreshes_between=\"%s\" real_delay_ms=%.1f",
             !spacingFifo ? "not fifo" : spacingMode.load() == SPACING_EVEN ? "even" : "off", spacingPhase.refreshNs / 1e6,
             gaps.c_str(), w.realDelays ? w.realDelayMs / w.realDelays : 0.0);
    return text;
}

#pragma once

#include <algorithm>
#include <cstdint>
#include <utility>
#include <vector>

// Tells when a retired swapchain and its present semaphores are free. A frame fence only says that the GPU work is done,
// not that a present has finished waiting for its semaphore. Without VK_EXT_swapchain_maintenance1 the one proof is an
// image acquired again: once the frame that waited for that acquire has passed its fence, the image's previous present
// is done, and so is every present queued before it, since presents on one queue finish in order. That is the scheme of
// the Khronos swapchain_recreation sample. It costs a few integer compares a frame and no extra fence or wait.
template <typename T, uint32_t SLOTS>
class PresentRetirement {
public:
    // A new swapchain: image indices start over.
    void swapchain(size_t images) { lastPresent_.assign(images, 0); }

    // Whatever the presents queued so far may still use.
    void retire(T item) { retired_.push_back({sent_, std::move(item)}); }

    // Every vkQueuePresentKHR, whatever it returned: a rejected present still waits for its semaphore.
    void presented(uint32_t image) {
        sent_++;
        if (image < lastPresent_.size()) lastPresent_[image] = sent_;
    }

    // The frame in this slot waits for the acquire of this image. Before this frame's own presents.
    void submitted(uint32_t slot, uint32_t image) {
        if (slot < SLOTS && image < lastPresent_.size()) proof_[slot] = std::max(proof_[slot], lastPresent_[image]);
    }

    // The fence of this slot has signalled. Returns what is free now.
    std::vector<T> passed(uint32_t slot) {
        if (slot >= SLOTS) return {};

        done_ = std::max(done_, proof_[slot]);
        proof_[slot] = 0;
        if (retired_.empty() || retired_.front().after >= done_) return {};

        std::vector<T> free;
        while (!retired_.empty() && retired_.front().after < done_) {
            free.push_back(std::move(retired_.front().item));
            retired_.erase(retired_.begin());
        }
        return free;
    }

    // Everything, for the end after vkDeviceWaitIdle.
    std::vector<T> all() {
        std::vector<T> free;
        for (auto& r : retired_) free.push_back(std::move(r.item));
        retired_.clear();
        return free;
    }

    size_t waiting() const { return retired_.size(); }

private:
    struct Retired { uint64_t after; T item; };
    uint64_t sent_ = 0, done_ = 0;
    uint64_t proof_[SLOTS]{};
    std::vector<uint64_t> lastPresent_;
    std::vector<Retired> retired_;
};

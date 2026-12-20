#include "framegen_engine.h"

#include "../lsfg/vkr_lsfg.h"

namespace {

class LsfgEngine final : public FramegenEngine {
public:
    explicit LsfgEngine(VkrLsfg* lsfg) : lsfg_(lsfg) {}
    ~LsfgEngine() override { vkr_lsfg_destroy(lsfg_); }

    const char* name() const override { return "LSFG 3.1"; }
    void configure(const FramegenConfig& c) override {
        vkr_lsfg_configure(lsfg_, c.multiplier, c.targetRate, c.flowScale, c.refreshRate);
    }
    void setRefreshRate(float hz) override { vkr_lsfg_set_refresh_rate(lsfg_, hz); }
    void setGuestExtent(uint32_t w, uint32_t h) override { vkr_lsfg_set_guest_extent(lsfg_, w, h); }
    bool needsRebuild(uint32_t w, uint32_t h, VkFormat format) const override {
        return vkr_lsfg_needs_rebuild(lsfg_, w, h, format);
    }
    bool prepare(uint32_t w, uint32_t h, VkFormat format) override { return vkr_lsfg_prepare(lsfg_, w, h, format); }
    uint32_t plan(uint32_t capacity, uint64_t sourceFrames) override {
        return vkr_lsfg_plan(lsfg_, capacity, sourceFrames);
    }
    void process(VkCommandBuffer cmd, const FramegenImage& real, uint32_t w, uint32_t h, uint32_t generations) override {
        vkr_lsfg_process(lsfg_, cmd, real.image, w, h, generations);
    }
    bool generateInto(VkCommandBuffer cmd, uint32_t generation, uint32_t targetIndex, const FramegenImage& target,
                      uint32_t w, uint32_t h) override {
        vkr_lsfg_generate_into(lsfg_, cmd, generation, targetIndex, target.image, target.view, w, h);
        return true;
    }
    void forgetTargets() override { vkr_lsfg_forget_targets(lsfg_); }

private:
    VkrLsfg* lsfg_;
};

}

std::unique_ptr<FramegenEngine> createFramegenLsfg(const FramegenDevice& device, const std::string& cachePath) {
    VkrLsfg* lsfg = vkr_lsfg_create(device.device, device.physicalDevice, cachePath.c_str());
    if (!lsfg) return nullptr;
    return std::make_unique<LsfgEngine>(lsfg);
}

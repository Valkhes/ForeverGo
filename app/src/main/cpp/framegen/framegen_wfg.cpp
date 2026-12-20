#include "framegen_engine.h"
#include "framegen_floor.h"
#include "framegen_pace.h"

#include "../lsfg/vk_dispatch.h"
#include "../wfg/include/vkr_dis.h"

#include <chrono>

namespace {

// WFG's own choice (DIS_DEFAULT_FLOW_MIN_SIDE) and its own floor (DIS_MIN_SOURCE_FPS_OFF): vkr_dis_plan applies the
// floor, and that function isn't used because it is a pacer of its own. It comes back only at 24 real frames a second,
// which a game capped at 25 rarely holds; FramegenFloor replaces that part.
constexpr uint32_t kFlowMinSide = 180;
constexpr float kMinFpsOff = 20.0f;

class WfgEngine final : public FramegenEngine {
public:
    explicit WfgEngine(VkrDis* dis) : dis_(dis) {}
    ~WfgEngine() override { vkr_dis_destroy(dis_); }

    const char* name() const override { return "WFG 72d145b"; }
    FramegenLimits limits() const override { return {3, kMinFpsOff}; }
    const char* holdReason() const override { return floor_.paused() ? "below 20 fps" : nullptr; }

    void configure(const FramegenConfig& c) override {
        pace_.configure(c);
        vkr_dis_configure(dis_, kFlowMinSide, 0, c.refreshRate);
    }
    void setRefreshRate(float hz) override { pace_.setRefreshRate(hz); }

    bool needsRebuild(uint32_t w, uint32_t h, VkFormat format) const override {
        return vkr_dis_needs_rebuild(dis_, w, h, format, {0, 0, w, h});
    }
    bool prepare(uint32_t w, uint32_t h, VkFormat format) override {
        if (needsRebuild(w, h, format)) restart();
        return vkr_dis_prepare(dis_, w, h, format, {0, 0, w, h});
    }

    uint32_t plan(uint32_t capacity, uint64_t sourceFrames) override {
        const uint32_t generations = pace_.plan(limits(), capacity, sourceFrames);
        const auto now = std::chrono::steady_clock::now().time_since_epoch();
        const bool fastEnough = floor_.allows((uint64_t)std::chrono::nanoseconds(now).count());
        return fastEnough && frames_ >= 2 ? generations : 0;
    }

    void process(VkCommandBuffer cmd, const FramegenImage& real, uint32_t w, uint32_t h, uint32_t generations) override {
        vkr_dis_process(dis_, cmd, real.image, w, h, generations);
        frames_++;
    }

    bool generateInto(VkCommandBuffer cmd, uint32_t generation, uint32_t targetIndex, const FramegenImage& target,
                      uint32_t w, uint32_t h) override {
        // It guards the target against nothing: the renderer may still be reading it for the last frame, and reads it
        // again right after.
        vkd.CmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, 0, nullptr, 0,
                               nullptr, 0, nullptr);
        vkr_dis_generate_into(dis_, cmd, generation, targetIndex, target.image, target.view, w, h, VK_NULL_HANDLE);
        VkMemoryBarrier written{VK_STRUCTURE_TYPE_MEMORY_BARRIER, nullptr, VK_ACCESS_TRANSFER_WRITE_BIT,
                                VK_ACCESS_TRANSFER_READ_BIT};
        vkd.CmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 1, &written, 0,
                               nullptr, 0, nullptr);
        return true;
    }
    void forgetTargets() override { vkr_dis_forget_targets(dis_); }

private:
    void restart() {
        vkr_dis_reset(dis_);
        pace_.reset();
        frames_ = 0;
        floor_.reset();
    }

    VkrDis* dis_;
    FramegenPace pace_;
    uint64_t frames_ = 0;
    FramegenFloor floor_{kMinFpsOff};
};

}

std::unique_ptr<FramegenEngine> createFramegenWfg(const FramegenDevice& device) {
    if (!device.extendedFormats || !vkd.CmdPushConstants || !vkd.CmdBlitImage) return nullptr;
    if (!framegen_driver_supports(FRAMEGEN_WFG, device.gipa, device.instance, device.physicalDevice)) return nullptr;

    VkrDis* dis = vkr_dis_create(device.device, device.physicalDevice);
    if (!dis) return nullptr;
    return std::make_unique<WfgEngine>(dis);
}

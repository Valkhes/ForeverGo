#include "framegen_engine.h"
#include "framegen_pace.h"

#include "../lsfg/vk_dispatch.h"
#include "zerofg/zerofg.h"
#include "../zerofg/src/algorithm.h"

#include <algorithm>

namespace zerofg {

// The "Zero" engine (RC7) isn't vendored; ForeverGo only asks for ReallyZero.
std::unique_ptr<AlgorithmContext> CreateRc7Context(const CreateInfo&, Status* status) {
    if (status) *status = Status::kUnsupported;
    return nullptr;
}

}

namespace {

constexpr uint32_t kMaxGenerations = 3;
// Two frames of the renderer are in flight, each with up to three generated ones.
constexpr uint32_t kContexts = 2 * kMaxGenerations;

zerofg::Capabilities capabilities(const FramegenDevice& device) {
    zerofg::Capabilities caps;
    caps.effective_api_version = std::min(device.apiVersion, (uint32_t)VK_API_VERSION_1_3);
    caps.synchronization2_enabled = device.sync2;
    caps.shader_storage_image_extended_formats_enabled = device.extendedFormats;
    caps.shader_float16_enabled = device.float16;

    VkPhysicalDeviceSubgroupSizeControlProperties sizes{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SUBGROUP_SIZE_CONTROL_PROPERTIES};
    VkPhysicalDeviceSubgroupProperties subgroup{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SUBGROUP_PROPERTIES, &sizes};
    VkPhysicalDeviceProperties2 properties{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, &subgroup};
    auto getProperties = (PFN_vkGetPhysicalDeviceProperties2)device.gipa(device.instance, "vkGetPhysicalDeviceProperties2");
    if (!getProperties) return caps;

    getProperties(device.physicalDevice, &properties);
    caps.subgroup_size = subgroup.subgroupSize;
    caps.subgroup_supported_stages = subgroup.supportedStages;
    caps.subgroup_supported_operations = subgroup.supportedOperations;
    caps.subgroup_min_size = sizes.minSubgroupSize;
    caps.subgroup_max_size = sizes.maxSubgroupSize;
    return caps;
}

class ZeroFgEngine final : public FramegenEngine {
public:
    ZeroFgEngine(const FramegenDevice& device, std::unique_ptr<zerofg::Interpolator> interpolator)
        : device_(device), interpolator_(std::move(interpolator)) {}

    static std::unique_ptr<zerofg::Interpolator> create(const FramegenDevice& device, zerofg::Backend backend) {
        zerofg::CreateInfo info;
        info.vulkan = {device.instance, device.physicalDevice, device.device, device.gipa, nullptr};
        info.mode = zerofg::Mode::kReallyZero;
        info.backend = backend;
        info.capabilities = capabilities(device);
        info.frame_context_count = kContexts;
        return zerofg::Interpolator::Create(info);
    }

    const char* name() const override { return "ZeroFG 1.3.0"; }
    FramegenLimits limits() const override { return {kMaxGenerations, 0.0f}; }

    void configure(const FramegenConfig& c) override { pace_.configure(c); }
    void setRefreshRate(float hz) override { pace_.setRefreshRate(hz); }

    bool needsRebuild(uint32_t w, uint32_t h, VkFormat format) const override {
        return !failed_ && (w != width_ || h != height_ || format != format_);
    }

    bool prepare(uint32_t w, uint32_t h, VkFormat format) override {
        if (failed_) return false;
        if (!needsRebuild(w, h, format)) return true;

        pace_.reset();
        last_ = {};
        auto status = interpolator_->Resize(w, h, format, format);
        if (status != zerofg::Status::kSuccess) {
            // Its fast path needs subgroups the driver may report and then fail to compile; upstream's advice is Compat.
            interpolator_ = create(device_, zerofg::Backend::kCompat);
            status = interpolator_ ? interpolator_->Resize(w, h, format, format) : zerofg::Status::kUnsupported;
        }
        if (status != zerofg::Status::kSuccess) {
            failed_ = true;
            return false;
        }
        width_ = w;
        height_ = h;
        format_ = format;
        return true;
    }

    uint32_t plan(uint32_t capacity, uint64_t sourceFrames) override {
        const uint32_t generations = pace_.plan(limits(), capacity, sourceFrames);
        return last_.image != VK_NULL_HANDLE ? generations : 0;
    }

    // It reads the last two real frames where they are: the renderer draws them into two composite targets in turn, so
    // the one before this is still whole. The same target twice means a frame was dropped in between.
    void process(VkCommandBuffer, const FramegenImage& real, uint32_t, uint32_t, uint32_t generations) override {
        previous_ = real.image == last_.image ? zerofg::Image{} : last_;
        last_ = describe(real, ++sequence_);
        generations_ = generations;
    }

    bool generateInto(VkCommandBuffer cmd, uint32_t generation, uint32_t, const FramegenImage& target, uint32_t,
                      uint32_t) override {
        if (previous_.image == VK_NULL_HANDLE) return false;

        // A target that was never drawn into has no layout yet, and ZeroFG takes the one it is told.
        VkImageMemoryBarrier fresh{};
        fresh.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
        fresh.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        fresh.newLayout = VK_IMAGE_LAYOUT_GENERAL;
        fresh.srcQueueFamilyIndex = fresh.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        fresh.image = target.image;
        fresh.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        vkd.CmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, 0, nullptr, 0,
                               nullptr, 1, &fresh);

        context_ = (context_ + 1) % kContexts;
        const float phase = (float)(generation + 1) / (float)(generations_ + 1);
        failed_ = interpolator_->Interpolate(cmd, context_, previous_, last_, phase, describe(target, 0)) !=
                  zerofg::Status::kSuccess;
        return !failed_;
    }

    void forgetTargets() override { last_ = previous_ = {}; }
    bool failed() const override { return failed_; }

private:
    zerofg::Image describe(const FramegenImage& source, uint64_t sequence) const {
        zerofg::Image image;
        image.image = source.image;
        image.view = source.view;
        image.layout = VK_IMAGE_LAYOUT_GENERAL;
        image.format = format_;
        image.width = width_;
        image.height = height_;
        image.usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_STORAGE_BIT |
                      VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
        image.creation_facts_known = true;
        image.sequence = sequence;
        return image;
    }

    FramegenDevice device_;
    std::unique_ptr<zerofg::Interpolator> interpolator_;
    FramegenPace pace_;
    zerofg::Image previous_, last_;
    VkFormat format_ = VK_FORMAT_UNDEFINED;
    uint32_t width_ = 0, height_ = 0;
    uint32_t generations_ = 0, context_ = 0;
    uint64_t sequence_ = 0;
    bool failed_ = false;
};

}

std::unique_ptr<FramegenEngine> createFramegenZeroFg(const FramegenDevice& device) {
    if (!device.sync2 || !device.extendedFormats || !vkd.CmdPipelineBarrier) return nullptr;
    if (!framegen_driver_supports(FRAMEGEN_ZEROFG, device.gipa, device.instance, device.physicalDevice)) return nullptr;

    auto interpolator = ZeroFgEngine::create(device, zerofg::Backend::kAuto);
    if (!interpolator) return nullptr;
    return std::make_unique<ZeroFgEngine>(device, std::move(interpolator));
}

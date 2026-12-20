#pragma once

#include <cstdint>
#include <memory>
#include <string>

#include <vulkan/vulkan.h>

#include "framegen_support.h"

struct FramegenDevice {
    VkInstance instance = VK_NULL_HANDLE;
    VkPhysicalDevice physicalDevice = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    PFN_vkGetInstanceProcAddr gipa = nullptr;
    uint32_t apiVersion = VK_API_VERSION_1_0;
    // Features the device was created with, not only what the driver offers.
    bool sync2 = false;
    bool float16 = false;
    bool extendedFormats = false;
};

struct FramegenConfig {
    uint32_t multiplier = 2;
    uint32_t targetRate = 0;
    float flowScale = 0.7f;
    float refreshRate = 0.0f;
};

// What the app asks of the renderer.
struct FramegenSettings {
    bool enabled = false;
    int kind = FRAMEGEN_LSFG;
    std::string lsfgCache;
    uint32_t multiplier = 2;
    uint32_t targetRate = 0;
    float flowScale = 0.7f;
};

struct FramegenLimits {
    uint32_t maxGenerations = 3;
    // Below this many real frames a second the engine makes none. 0 = no limit of its own.
    float minSourceFps = 0.0f;
};

struct FramegenImage {
    VkImage image = VK_NULL_HANDLE;
    VkImageView view = VK_NULL_HANDLE;
};

// One frame generation engine. The renderer creates and prepares it on a thread of its own while no frame uses it, so
// neither may touch a queue; the rest happens on the render thread. Images are the renderer's composite targets, always
// in VK_IMAGE_LAYOUT_GENERAL.
class FramegenEngine {
public:
    virtual ~FramegenEngine() = default;

    virtual const char* name() const = 0;
    virtual FramegenLimits limits() const { return {}; }
    // Why plan() makes nothing right now although it could otherwise, or null.
    virtual const char* holdReason() const { return nullptr; }

    virtual void configure(const FramegenConfig& config) = 0;
    virtual void setRefreshRate(float hz) = 0;
    virtual void setGuestExtent(uint32_t, uint32_t) {}

    // False leaves the engine unusable at this size.
    virtual bool needsRebuild(uint32_t w, uint32_t h, VkFormat format) const = 0;
    virtual bool prepare(uint32_t w, uint32_t h, VkFormat format) = 0;

    // How many frames to make between the last real frame and the one about to be drawn.
    virtual uint32_t plan(uint32_t capacity, uint64_t sourceFrames) = 0;
    // Takes in a real frame, once per frame and before any generateInto.
    virtual void process(VkCommandBuffer cmd, const FramegenImage& real, uint32_t w, uint32_t h, uint32_t generations) = 0;
    // False when nothing usable was recorded into the target; failed() then says whether the engine is done for.
    virtual bool generateInto(VkCommandBuffer cmd, uint32_t generation, uint32_t targetIndex, const FramegenImage& target,
                              uint32_t w, uint32_t h) = 0;
    // The composite targets are about to go away.
    virtual void forgetTargets() = 0;
    virtual bool failed() const { return false; }
};

// An engine ready for use, or why there is none.
struct FramegenBuilt {
    std::unique_ptr<FramegenEngine> engine;
    const char* failure = nullptr;
    bool fresh = false;
    double ms = 0.0;
};

std::unique_ptr<FramegenEngine> createFramegenLsfg(const FramegenDevice& device, const std::string& cachePath);
std::unique_ptr<FramegenEngine> createFramegenZeroFg(const FramegenDevice& device);
std::unique_ptr<FramegenEngine> createFramegenWfg(const FramegenDevice& device);

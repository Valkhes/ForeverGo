#include "framegen_support.h"

#include <android/log.h>
#include <string.h>

#define SUPPORT_LOGW(...) __android_log_print(ANDROID_LOG_WARN, "FrameGen", __VA_ARGS__)

#define STORE VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT
#define READ VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT
#define FILTER VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT
#define BLIT_SRC VK_FORMAT_FEATURE_BLIT_SRC_BIT
#define BLIT_DST VK_FORMAT_FEATURE_BLIT_DST_BIT

typedef struct FormatNeed {
    VkFormat format;
    VkFormatFeatureFlags features;
} FormatNeed;

// What DfContext::Resize (zerofg/src/df/df_context.cc) refuses without.
static const FormatNeed kZeroFgFormats[] = {
    {VK_FORMAT_R8G8B8A8_UNORM, READ | FILTER | BLIT_DST},
    {VK_FORMAT_R16_SFLOAT, STORE | READ | FILTER},
    {VK_FORMAT_R16G16B16A16_SFLOAT, STORE | READ | FILTER},
    {VK_FORMAT_A2B10G10R10_UNORM_PACK32, STORE | BLIT_SRC},
};

// What dis_audit_formats and vkr_dis_prepare (wfg/src/vkr_dis.c) refuse without, and the formats it uses unasked.
static const FormatNeed kWfgFormats[] = {
    {VK_FORMAT_R8G8B8A8_UNORM, STORE | READ | FILTER | BLIT_SRC | BLIT_DST},
    {VK_FORMAT_R32G32_SFLOAT, STORE | READ},
    {VK_FORMAT_R16G16_SFLOAT, STORE | READ},
    {VK_FORMAT_R32G32B32A32_SFLOAT, STORE | READ},
    {VK_FORMAT_R32_SFLOAT, STORE | READ},
    {VK_FORMAT_R32_UINT, STORE | VK_FORMAT_FEATURE_STORAGE_IMAGE_ATOMIC_BIT},
    {VK_FORMAT_R16G16B16A16_SFLOAT, STORE | READ},
};

bool framegen_driver_supports(int engine, PFN_vkGetInstanceProcAddr gipa, VkInstance instance,
                              VkPhysicalDevice device) {
    PFN_vkGetPhysicalDeviceProperties get_properties =
        (PFN_vkGetPhysicalDeviceProperties)gipa(instance, "vkGetPhysicalDeviceProperties");
    PFN_vkGetPhysicalDeviceFeatures2 get_features =
        (PFN_vkGetPhysicalDeviceFeatures2)gipa(instance, "vkGetPhysicalDeviceFeatures2");
    PFN_vkGetPhysicalDeviceFormatProperties get_format =
        (PFN_vkGetPhysicalDeviceFormatProperties)gipa(instance, "vkGetPhysicalDeviceFormatProperties");
    if (!get_properties || !get_features || !get_format) return false;

    const bool zerofg = engine == FRAMEGEN_ZEROFG;
    if (!zerofg && engine != FRAMEGEN_WFG) return false;

    VkPhysicalDeviceProperties properties;
    memset(&properties, 0, sizeof(properties));
    get_properties(device, &properties);
    const uint32_t needed_version = zerofg ? VK_API_VERSION_1_3 : VK_API_VERSION_1_1;
    if (properties.apiVersion < needed_version) {
        SUPPORT_LOGW("engine %d needs Vulkan 1.%u, %s has 1.%u", engine, VK_API_VERSION_MINOR(needed_version),
                     properties.deviceName, VK_API_VERSION_MINOR(properties.apiVersion));
        return false;
    }

    VkPhysicalDeviceSynchronization2Features sync2;
    memset(&sync2, 0, sizeof(sync2));
    sync2.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SYNCHRONIZATION_2_FEATURES;
    VkPhysicalDeviceFeatures2 features;
    memset(&features, 0, sizeof(features));
    features.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2;
    features.pNext = zerofg ? &sync2 : NULL;
    get_features(device, &features);
    if (!features.features.shaderStorageImageExtendedFormats || (zerofg && !sync2.synchronization2)) {
        SUPPORT_LOGW("engine %d: extended storage formats=%u synchronization2=%u", engine,
                     features.features.shaderStorageImageExtendedFormats, zerofg ? sync2.synchronization2 : 1u);
        return false;
    }

    const FormatNeed* needs = zerofg ? kZeroFgFormats : kWfgFormats;
    const size_t count = zerofg ? sizeof(kZeroFgFormats) / sizeof(kZeroFgFormats[0])
                                : sizeof(kWfgFormats) / sizeof(kWfgFormats[0]);
    for (size_t i = 0; i < count; i++) {
        VkFormatProperties format;
        memset(&format, 0, sizeof(format));
        get_format(device, needs[i].format, &format);
        const VkFormatFeatureFlags missing = needs[i].features & ~format.optimalTilingFeatures;
        if (missing) {
            SUPPORT_LOGW("engine %d: format %d lacks features 0x%x", engine, (int)needs[i].format, missing);
            return false;
        }
    }
    if (zerofg) return true;

    // WFG's luminance plane: R16F, or R32F where the driver filters that instead.
    VkFormatProperties r16, r32;
    memset(&r16, 0, sizeof(r16));
    memset(&r32, 0, sizeof(r32));
    get_format(device, VK_FORMAT_R16_SFLOAT, &r16);
    get_format(device, VK_FORMAT_R32_SFLOAT, &r32);
    const VkFormatFeatureFlags luma = STORE | READ | FILTER;
    return (r16.optimalTilingFeatures & luma) == luma || (r32.optimalTilingFeatures & luma) == luma;
}

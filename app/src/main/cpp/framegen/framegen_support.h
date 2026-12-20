#pragma once

#include <stdbool.h>
#include <vulkan/vulkan.h>

#ifdef __cplusplus
extern "C" {
#endif

// The numbers cross JNI and are stored: keep them in step with FrameGenEngine.kt.
enum {
    FRAMEGEN_LSFG = 0,
    FRAMEGEN_ZEROFG = 1,
    FRAMEGEN_WFG = 2,
};

// Whether this driver has everything ZeroFG or WFG asks for. LSFG's own check is lsfg_probe.c's.
bool framegen_driver_supports(int engine, PFN_vkGetInstanceProcAddr gipa, VkInstance instance,
                              VkPhysicalDevice device);

#ifdef __cplusplus
}
#endif

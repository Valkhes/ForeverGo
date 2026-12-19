/*
 * Prints everything a Vulkan driver says about itself as JSON, for the debug report. A program of its own, because a driver that
 * crashes while answering must not take the app or the game with it. Run once for the phone's own driver and once with the
 * game's environment, where the loader finds the driver the game gets.
 */

#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <vulkan/vulkan.h>

#define MAX_DEVICES 4

static PFN_vkGetInstanceProcAddr get;
static VkInstance instance;

static void text(const char *s)
{
    putchar('"');
    for (; *s; s++)
    {
        if (*s == '"' || *s == '\\') printf("\\%c", *s);
        else if ((unsigned char)*s >= ' ') putchar(*s);
    }
    putchar('"');
}

static void version(const char *name, uint32_t v)
{
    printf("\"%s\":\"%u.%u.%u\"", name, VK_API_VERSION_MAJOR(v), VK_API_VERSION_MINOR(v), VK_API_VERSION_PATCH(v));
}

static void extensions(VkPhysicalDevice device)
{
    PFN_vkEnumerateDeviceExtensionProperties all = (PFN_vkEnumerateDeviceExtensionProperties)get(instance, "vkEnumerateDeviceExtensionProperties");
    VkExtensionProperties *list;
    uint32_t count = 0, i;

    all(device, NULL, &count, NULL);
    list = calloc(count + 1, sizeof(*list));
    all(device, NULL, &count, list);
    printf(",\"extensions\":{");
    for (i = 0; i < count; i++)
    {
        if (i) putchar(',');
        text(list[i].extensionName);
        printf(":%u", list[i].specVersion);
    }
    putchar('}');
    free(list);
}

/* Names in the order of the struct, which is nothing but VkBool32. */
static void flags(const char *name, const void *data, size_t size, const char *const *names)
{
    const VkBool32 *values = data;
    size_t i;

    printf(",\"%s\":{", name);
    for (i = 0; i < size / sizeof(VkBool32) && names[i]; i++) printf("%s\"%s\":%s", i ? "," : "", names[i], values[i] ? "true" : "false");
    putchar('}');
}

static const char *const core_features[] = {
    "robustBufferAccess", "fullDrawIndexUint32", "imageCubeArray", "independentBlend", "geometryShader", "tessellationShader", "sampleRateShading",
    "dualSrcBlend", "logicOp", "multiDrawIndirect", "drawIndirectFirstInstance", "depthClamp", "depthBiasClamp", "fillModeNonSolid", "depthBounds",
    "wideLines", "largePoints", "alphaToOne", "multiViewport", "samplerAnisotropy", "textureCompressionETC2", "textureCompressionASTC_LDR",
    "textureCompressionBC", "occlusionQueryPrecise", "pipelineStatisticsQuery", "vertexPipelineStoresAndAtomics", "fragmentStoresAndAtomics",
    "shaderTessellationAndGeometryPointSize", "shaderImageGatherExtended", "shaderStorageImageExtendedFormats", "shaderStorageImageMultisample",
    "shaderStorageImageReadWithoutFormat", "shaderStorageImageWriteWithoutFormat", "shaderUniformBufferArrayDynamicIndexing",
    "shaderSampledImageArrayDynamicIndexing", "shaderStorageBufferArrayDynamicIndexing", "shaderStorageImageArrayDynamicIndexing",
    "shaderClipDistance", "shaderCullDistance", "shaderFloat64", "shaderInt64", "shaderInt16", "shaderResourceResidency", "shaderResourceMinLod",
    "sparseBinding", "sparseResidencyBuffer", "sparseResidencyImage2D", "sparseResidencyImage3D", "sparseResidency2Samples",
    "sparseResidency4Samples", "sparseResidency8Samples", "sparseResidency16Samples", "sparseResidencyAliased", "variableMultisampleRate",
    "inheritedQueries", NULL };

static const char *const features_12[] = {
    "samplerMirrorClampToEdge", "drawIndirectCount", "storageBuffer8BitAccess", "uniformAndStorageBuffer8BitAccess", "storagePushConstant8",
    "shaderBufferInt64Atomics", "shaderSharedInt64Atomics", "shaderFloat16", "shaderInt8", "descriptorIndexing",
    "shaderInputAttachmentArrayDynamicIndexing", "shaderUniformTexelBufferArrayDynamicIndexing", "shaderStorageTexelBufferArrayDynamicIndexing",
    "shaderUniformBufferArrayNonUniformIndexing", "shaderSampledImageArrayNonUniformIndexing", "shaderStorageBufferArrayNonUniformIndexing",
    "shaderStorageImageArrayNonUniformIndexing", "shaderInputAttachmentArrayNonUniformIndexing", "shaderUniformTexelBufferArrayNonUniformIndexing",
    "shaderStorageTexelBufferArrayNonUniformIndexing", "descriptorBindingUniformBufferUpdateAfterBind", "descriptorBindingSampledImageUpdateAfterBind",
    "descriptorBindingStorageImageUpdateAfterBind", "descriptorBindingStorageBufferUpdateAfterBind", "descriptorBindingUniformTexelBufferUpdateAfterBind",
    "descriptorBindingStorageTexelBufferUpdateAfterBind", "descriptorBindingUpdateUnusedWhilePending", "descriptorBindingPartiallyBound",
    "descriptorBindingVariableDescriptorCount", "runtimeDescriptorArray", "samplerFilterMinmax", "scalarBlockLayout", "imagelessFramebuffer",
    "uniformBufferStandardLayout", "shaderSubgroupExtendedTypes", "separateDepthStencilLayouts", "hostQueryReset", "timelineSemaphore",
    "bufferDeviceAddress", "bufferDeviceAddressCaptureReplay", "bufferDeviceAddressMultiDevice", "vulkanMemoryModel",
    "vulkanMemoryModelDeviceScope", "vulkanMemoryModelAvailabilityVisibilityChains", "shaderOutputViewportIndex", "shaderOutputLayer",
    "subgroupBroadcastDynamicId", NULL };

static const char *const features_13[] = {
    "robustImageAccess", "inlineUniformBlock", "descriptorBindingInlineUniformBlockUpdateAfterBind", "pipelineCreationCacheControl", "privateData",
    "shaderDemoteToHelperInvocation", "shaderTerminateInvocation", "subgroupSizeControl", "computeFullSubgroups", "synchronization2",
    "textureCompressionASTC_HDR", "shaderZeroInitializeWorkgroupMemory", "dynamicRendering", "shaderIntegerDotProduct", "maintenance4", NULL };

#define LIMIT(field) printf("%s\"" #field "\":%llu", first++ ? "," : "", (unsigned long long)limits->field)

static void limits(const VkPhysicalDeviceLimits *limits)
{
    int first = 0;

    printf(",\"limits\":{");
    LIMIT(maxImageDimension1D); LIMIT(maxImageDimension2D); LIMIT(maxImageDimension3D); LIMIT(maxImageDimensionCube); LIMIT(maxImageArrayLayers);
    LIMIT(maxTexelBufferElements); LIMIT(maxUniformBufferRange); LIMIT(maxStorageBufferRange); LIMIT(maxPushConstantsSize);
    LIMIT(maxMemoryAllocationCount); LIMIT(maxSamplerAllocationCount); LIMIT(bufferImageGranularity); LIMIT(maxBoundDescriptorSets);
    LIMIT(maxPerStageDescriptorSamplers); LIMIT(maxPerStageDescriptorUniformBuffers); LIMIT(maxPerStageDescriptorStorageBuffers);
    LIMIT(maxPerStageDescriptorSampledImages); LIMIT(maxPerStageDescriptorStorageImages); LIMIT(maxPerStageResources);
    LIMIT(maxDescriptorSetSamplers); LIMIT(maxDescriptorSetUniformBuffers); LIMIT(maxDescriptorSetStorageBuffers);
    LIMIT(maxDescriptorSetSampledImages); LIMIT(maxDescriptorSetStorageImages); LIMIT(maxVertexInputAttributes); LIMIT(maxVertexInputBindings);
    LIMIT(maxVertexOutputComponents); LIMIT(maxGeometryOutputVertices); LIMIT(maxFragmentInputComponents); LIMIT(maxFragmentOutputAttachments);
    LIMIT(maxFragmentDualSrcAttachments); LIMIT(maxFragmentCombinedOutputResources); LIMIT(maxComputeSharedMemorySize);
    LIMIT(maxComputeWorkGroupInvocations); LIMIT(subPixelPrecisionBits); LIMIT(maxDrawIndirectCount); LIMIT(maxViewports);
    LIMIT(minMemoryMapAlignment); LIMIT(minTexelBufferOffsetAlignment); LIMIT(minUniformBufferOffsetAlignment);
    LIMIT(minStorageBufferOffsetAlignment); LIMIT(maxFramebufferWidth); LIMIT(maxFramebufferHeight); LIMIT(maxFramebufferLayers);
    LIMIT(framebufferColorSampleCounts); LIMIT(framebufferDepthSampleCounts); LIMIT(maxColorAttachments); LIMIT(sampledImageColorSampleCounts);
    LIMIT(storageImageSampleCounts); LIMIT(timestampComputeAndGraphics); LIMIT(maxClipDistances); LIMIT(maxCullDistances);
    LIMIT(optimalBufferCopyOffsetAlignment); LIMIT(optimalBufferCopyRowPitchAlignment); LIMIT(nonCoherentAtomSize);
    printf(",\"maxSamplerAnisotropy\":%.1f,\"maxSamplerLodBias\":%.1f,\"timestampPeriod\":%.4f}", limits->maxSamplerAnisotropy, limits->maxSamplerLodBias, limits->timestampPeriod);
}

static void memory(VkPhysicalDevice device, int budget)
{
    VkPhysicalDeviceMemoryBudgetPropertiesEXT room = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MEMORY_BUDGET_PROPERTIES_EXT };
    VkPhysicalDeviceMemoryProperties2 all = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MEMORY_PROPERTIES_2, budget ? &room : NULL };
    PFN_vkGetPhysicalDeviceMemoryProperties2 query = (PFN_vkGetPhysicalDeviceMemoryProperties2)get(instance, "vkGetPhysicalDeviceMemoryProperties2");
    uint32_t i;

    if (!query) return;
    query(device, &all);
    printf(",\"heaps\":[");
    for (i = 0; i < all.memoryProperties.memoryHeapCount; i++)
        printf("%s{\"mb\":%llu,\"flags\":%u,\"budgetMb\":%llu}", i ? "," : "", (unsigned long long)all.memoryProperties.memoryHeaps[i].size >> 20,
            all.memoryProperties.memoryHeaps[i].flags, (unsigned long long)room.heapBudget[i] >> 20);
    printf("],\"memoryTypes\":[");
    for (i = 0; i < all.memoryProperties.memoryTypeCount; i++)
        printf("%s[%u,%u]", i ? "," : "", all.memoryProperties.memoryTypes[i].heapIndex, all.memoryProperties.memoryTypes[i].propertyFlags);
    putchar(']');
}

/* VkFormat number -> [linear, optimal, buffer] feature bits; a format that isn't there can do nothing. */
static void formats(VkPhysicalDevice device)
{
    PFN_vkGetPhysicalDeviceFormatProperties query = (PFN_vkGetPhysicalDeviceFormatProperties)get(instance, "vkGetPhysicalDeviceFormatProperties");
    int i, first = 0;

    printf(",\"formats\":{");
    for (i = 1; i <= VK_FORMAT_ASTC_12x12_SRGB_BLOCK; i++)
    {
        VkFormatProperties p = { 0 };
        query(device, i, &p);
        if (p.linearTilingFeatures | p.optimalTilingFeatures | p.bufferFeatures)
            printf("%s\"%d\":[%u,%u,%u]", first++ ? "," : "", i, p.linearTilingFeatures, p.optimalTilingFeatures, p.bufferFeatures);
    }
    putchar('}');
}

static void queues(VkPhysicalDevice device)
{
    PFN_vkGetPhysicalDeviceQueueFamilyProperties query = (PFN_vkGetPhysicalDeviceQueueFamilyProperties)get(instance, "vkGetPhysicalDeviceQueueFamilyProperties");
    VkQueueFamilyProperties list[16];
    uint32_t count = 16, i;

    query(device, &count, list);
    printf(",\"queues\":[");
    for (i = 0; i < count; i++) printf("%s{\"flags\":%u,\"count\":%u,\"timestampBits\":%u}", i ? "," : "", list[i].queueFlags, list[i].queueCount, list[i].timestampValidBits);
    putchar(']');
}

static int has(VkPhysicalDevice device, const char *name)
{
    PFN_vkEnumerateDeviceExtensionProperties all = (PFN_vkEnumerateDeviceExtensionProperties)get(instance, "vkEnumerateDeviceExtensionProperties");
    VkExtensionProperties *list;
    uint32_t count = 0, i;
    int found = 0;

    all(device, NULL, &count, NULL);
    list = calloc(count + 1, sizeof(*list));
    all(device, NULL, &count, list);
    for (i = 0; i < count; i++) found |= !strcmp(list[i].extensionName, name);
    free(list);
    return found;
}

static void describe(VkPhysicalDevice device)
{
    PFN_vkGetPhysicalDeviceProperties properties = (PFN_vkGetPhysicalDeviceProperties)get(instance, "vkGetPhysicalDeviceProperties");
    PFN_vkGetPhysicalDeviceProperties2 properties2 = (PFN_vkGetPhysicalDeviceProperties2)get(instance, "vkGetPhysicalDeviceProperties2");
    PFN_vkGetPhysicalDeviceFeatures2 features2 = (PFN_vkGetPhysicalDeviceFeatures2)get(instance, "vkGetPhysicalDeviceFeatures2");
    VkPhysicalDeviceProperties p;
    int newer;

    properties(device, &p);
    newer = p.apiVersion >= VK_API_VERSION_1_2 && properties2 && features2;
    printf("{\"name\":");
    text(p.deviceName);
    putchar(',');
    version("api", p.apiVersion);
    printf(",\"vendor\":\"0x%04x\",\"device\":\"0x%08x\",\"type\":%d,\"driverVersion\":\"0x%08x\"", p.vendorID, p.deviceID, p.deviceType, p.driverVersion);
    fflush(stdout);
    if (newer)
    {
        VkPhysicalDeviceDriverProperties driver = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES };
        VkPhysicalDeviceProperties2 more = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, &driver };
        properties2(device, &more);
        printf(",\"driver\":");
        text(driver.driverName);
        printf(",\"driverInfo\":");
        text(driver.driverInfo);
    }
    limits(&p.limits);
    if (features2)
    {
        VkPhysicalDeviceVulkan13Features f13 = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES };
        VkPhysicalDeviceVulkan12Features f12 = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES, p.apiVersion >= VK_API_VERSION_1_3 ? &f13 : NULL };
        VkPhysicalDeviceFeatures2 all = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, newer ? &f12 : NULL };
        features2(device, &all);
        flags("features", &all.features, sizeof(all.features), core_features);
        if (newer) flags("features12", &f12.samplerMirrorClampToEdge, sizeof(f12) - offsetof(VkPhysicalDeviceVulkan12Features, samplerMirrorClampToEdge), features_12);
        if (p.apiVersion >= VK_API_VERSION_1_3) flags("features13", &f13.robustImageAccess, sizeof(f13) - offsetof(VkPhysicalDeviceVulkan13Features, robustImageAccess), features_13);
    }
    fflush(stdout);
    extensions(device);
    queues(device);
    memory(device, has(device, VK_EXT_MEMORY_BUDGET_EXTENSION_NAME));
    fflush(stdout);
    formats(device);
    putchar('}');
}

int main(int argc, char **argv)
{
    VkApplicationInfo app = { VK_STRUCTURE_TYPE_APPLICATION_INFO, NULL, "ForeverGo debug", 1, NULL, 0, VK_API_VERSION_1_1 };
    VkInstanceCreateInfo info = { VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO, NULL, 0, &app, 0, NULL, 0, NULL };
    PFN_vkCreateInstance create;
    PFN_vkEnumeratePhysicalDevices devices;
    VkPhysicalDevice list[MAX_DEVICES];
    uint32_t count = MAX_DEVICES, i;
    VkResult result;
    void *loader = NULL;
    int n;

    for (n = 1; n < argc && !loader; n++) loader = dlopen(argv[n], RTLD_NOW);
    if (!loader) { fprintf(stderr, "no Vulkan loader: %s\n", dlerror()); return 2; }
    get = (PFN_vkGetInstanceProcAddr)dlsym(loader, "vkGetInstanceProcAddr");
    create = get ? (PFN_vkCreateInstance)get(NULL, "vkCreateInstance") : NULL;
    if (!create) { fprintf(stderr, "the loader has no vkCreateInstance\n"); return 3; }
    result = create(&info, NULL, &instance);
    if (result) { fprintf(stderr, "vkCreateInstance: %d\n", result); return 4; }
    devices = (PFN_vkEnumeratePhysicalDevices)get(instance, "vkEnumeratePhysicalDevices");
    result = devices(instance, &count, list);
    if (result < 0) { fprintf(stderr, "vkEnumeratePhysicalDevices: %d\n", result); return 5; }
    printf("{\"loader\":");
    text(argv[n - 1]);
    printf(",\"devices\":[");
    for (i = 0; i < count; i++)
    {
        if (i) putchar(',');
        describe(list[i]);
    }
    printf("]}\n");
    fflush(stdout);
    /* Some drivers crash when they are taken down, and there is nothing left to say. */
    _Exit(0);
}

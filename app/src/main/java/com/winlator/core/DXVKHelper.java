package com.winlator.core;

import android.content.Context;

import com.winlator.core.envvars.EnvVars;
import com.winlator.xenvironment.ImageFs;

import java.io.File;

public class DXVKHelper {
    public static final String DEFAULT_CONFIG = "version="+DefaultVersion.DXVK+",framerate=0,maxDeviceMemory=0";

    public static KeyValueSet parseConfig(Object config) {
        String data = config != null && !config.toString().isEmpty() ? config.toString() : DEFAULT_CONFIG;
        return new KeyValueSet(data);
    }

    static String buildConfig(KeyValueSet config) {
        StringBuilder content = new StringBuilder();
        // DXVK's default of 3 lets frames pile up when the GPU is the limit, so every third one arrives late (measured on Adreno 840).
        content.append("dxgi.maxFrameLatency = 1; ");
        String maxDeviceMemory = config.get("maxDeviceMemory");
        if (!maxDeviceMemory.isEmpty() && !maxDeviceMemory.equals("0")) {
            content.append("dxgi.maxDeviceMemory = ").append(maxDeviceMemory).append("; ");
            content.append("dxgi.maxSharedMemory = ").append(maxDeviceMemory).append("; ");
        }

        String maxFeatureLevel = config.get("maxFeatureLevel");
        if (!maxFeatureLevel.isEmpty() && !maxFeatureLevel.equals("0")) {
            content.append("d3d11.maxFeatureLevel = ").append(maxFeatureLevel).append("; ");
        }

        String customDevice = config.get("customDevice");
        if (customDevice.contains(":")) {
            String[] parts = customDevice.split(":");
            content.append("dxgi.customDeviceId = ").append(parts[0]).append("; ")
                   .append("dxgi.customVendorId = ").append(parts[1]).append("; ")
                   .append("d3d9.customDeviceId = ").append(parts[0]).append("; ")
                   .append("d3d9.customVendorId = ").append(parts[1]).append("; ")
                   .append("dxgi.customDeviceDesc = \"").append(parts[2]).append("\"; ")
                   .append("d3d9.customDeviceDesc = \"").append(parts[2]).append("\"; ");
        }
        if (config.getBoolean("constantBufferRangeCheck")) {
            content.append("d3d11.constantBufferRangeCheck = True; ");
        }

        return content.toString().trim();
    }

    public static void setEnvVars(Context context, KeyValueSet config, EnvVars envVars) {
        ImageFs imageFs = ImageFs.find(context);
        envVars.put("DXVK_STATE_CACHE_PATH", imageFs.getRootDir().getAbsolutePath() + ImageFs.CACHE_PATH);
        envVars.put("DXVK_LOG_LEVEL", "none");

        File rootDir = ImageFs.find(context).getRootDir();
        File dxvkConfigFile = new File(imageFs.config_path+"/dxvk.conf");

        String maxFeatureLevel = config.get("maxFeatureLevel");
        if (!maxFeatureLevel.isEmpty() && !maxFeatureLevel.equals("0")) {
            envVars.put("DXVK_FEATURE_LEVEL", maxFeatureLevel);
        }

        String framerate = config.get("framerate");
        if (!framerate.isEmpty() && !framerate.equals("0")) {
            envVars.put("DXVK_FRAME_RATE", framerate);
        }

        String async = config.get("async");
        if (!async.isEmpty() && !async.equals("0"))
            envVars.put("DXVK_ASYNC", "1");

        String asyncCache = config.get("asyncCache");
        if (!asyncCache.isEmpty() && !asyncCache.equals("0"))
            envVars.put("DXVK_GPLASYNCCACHE", "1");

        envVars.put("DXVK_CONFIG_FILE", rootDir + ImageFs.CONFIG_PATH+"/dxvk.conf");
        String dxvkConfig = buildConfig(config);
        if (!dxvkConfig.isEmpty()) {
            envVars.put("DXVK_CONFIG", dxvkConfig);
        } else {
            envVars.remove("DXVK_CONFIG");
        }
    }

    public static void setVKD3DEnvVars(Context context, KeyValueSet config, EnvVars envVars) {
        String featureLevel = config.get("vkd3dFeatureLevel", "12_1");
        envVars.put("VKD3D_FEATURE_LEVEL", featureLevel);
    }
}

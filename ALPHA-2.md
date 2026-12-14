# ForeverGo Alpha 2 graphics plan

Build a single ForeverGo Dev APK for comparison with Alpha 1. Preserve the normal app and its data. Keep the WoW ARM64 build of DXVK 2.4.1, Proton 11 and game settings constant. No package migration, fork-specific app, release workflow, tag or automatic publication.

## 1. Separate the two choices

Settings → Graphics stores the wrapper independently from the GPU driver. Automatic is a preference and is resolved again at launch. Standard uses the existing Vulkan wrapper. GameNative uses the 20261212 build suggested by goldenpipes in [PR #2](https://github.com/racha/ForeverGo/pull/2). A manual wrapper choice is available on all GPUs. Driver eligibility still applies.

| GPU | Automatic wrapper | Automatic driver | What to verify |
| --- | --- | --- | --- |
| Adreno | Standard | Existing device profile | Same driver, resolution and launch as before |
| Mali and Immortalis | GameNative | System | No automatic PanVK probe, including upgrade from Alpha 1 |
| Xclipse | GameNative | System | No Turnip or BCn compute layer |
| PowerVR | GameNative | System | Correct textures, no Turnip |
| Unknown | Standard | System | Preserve unsupported-device warning |

On eligible Mali devices expose PanVK as an explicit experimental choice. Warn about crashes or device restart before activation. Preserve the private probe, use System on a failed probe and retain the selected wrapper. A successful probe only establishes Vulkan enumeration. Keep recovery available through the launcher and provide a reset to Automatic.

## 2. Install and diagnose

- Pin both wrapper archives by SHA-256 before packaging. Install into the shared Wine image when changing wrapper or revision. Invalidate the previous installation marker before extraction and write it only after success. Check the actual wrapper library and ICD. A failed switch must be retryable.
- Keep the existing Standard graphics settings. On GameNative request automatic BCn emulation and enable the texture cache. Respect vendor compute exclusions. The wrapper can convert textures internally. A requested flag alone cannot establish where conversion ran.
- Record wrapper selection, resolved archive, requested and resolved driver and texture options in Dev diagnostics. Compare with the DXVK adapter reported by Wine. Do not log credentials.
- Keep advanced texture tuning and DXVK replacement out of this first comparison. The build tests wrapper presets as a whole. Additional controlled builds would be needed to isolate the effect of compute or caching.

## 3. Acceptance and rollout

1. Run GPU selection, override, fallback and archive checks, the Modern Dev unit suite and Lua specs. Compare any failures with Alpha 1. Verify the signed APK package ends in .dev, compare signer to Alpha 1, inspect components and generate a checksum.
2. On Adreno compare Automatic against Alpha 1. Switch Standard → GameNative → Standard, restart between runs and check diagnostics. Verify touch input, rendering, launcher recovery and reset. Check any in-game change after a clean exit. Preserve user saves.
3. On the Pixel 9 Pro XL ask goldenpipes to confirm the original failed build and driver. Start with Automatic at 720p. Compare System + Standard and System + GameNative on the same route and graphics settings. Record cold and repeat loads, rough FPS, stutters and visual defects. Do not infer sustained FPS from a texture load time.
4. Only on eligible hardware with informed testers, evaluate Standard + PanVK and GameNative + PanVK separately. Stop on a device restart or severe graphics failure. Check failed probe fallback without deliberately crashing a phone.
5. For the S26 report obtain the actual GPU, Android version, app build and redacted diagnostics first. Test only the matching profile. Use physical Xclipse and PowerVR results before claiming support.
6. Report device evidence separately from automated checks. Review attribution, distribution terms and tester notes before any user-authorized publication.

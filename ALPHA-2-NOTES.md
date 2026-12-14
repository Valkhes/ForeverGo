ForeverGo Alpha 2 lets you choose a graphics wrapper and GPU driver independently in Settings → Graphics.

- Start with both choices on Automatic. Mali, Immortalis, Xclipse and PowerVR use GameNative with the system driver. Adreno keeps its previous automatic driver and Standard wrapper.
- To compare wrappers, change only the wrapper, then revisit the same area at the same resolution. Include the GPU, Android version and both selections in reports. A second launch helps test the texture cache.
- PanVK is experimental on eligible Mali devices. It may crash or restart the phone. A failed probe falls back to System. See [testing instructions](MALI.md).
- Thanks to goldenpipes for [PR #2](https://github.com/racha/ForeverGo/pull/2) and the Pixel 9 Pro XL test.

This Dev build updates ForeverGo Dev and installs alongside the normal app. No device compatibility is guaranteed.

Manual driver or wrapper choices keep the launcher open on startup so you can recover if the game crashes. Reset both to Automatic to restore normal Adreno startup. Frame generation is available only on Adreno for this test. New settings use English when a translation is unavailable.

The debug summary shows the selected configuration. To confirm which GPU driver the game actually used, compare the adapter name in the DXVK log manually. Do not share credentials or account details.

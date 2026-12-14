# ForeverGo Beta 3 · Graphics Alpha 2

[Download ForeverGo-Alpha-2-dev.apk](https://github.com/racha/ForeverGo/releases/download/alpha-2/ForeverGo-Alpha-2-dev.apk)

You can now choose the **graphics wrapper** and **GPU driver** separately in Settings → Graphics. Both Standard and GameNative are bundled. Thanks to @goldenpipes for [PR #2](https://github.com/racha/ForeverGo/pull/2) and for testing on a Pixel 9 Pro XL.

## Install

Close the game first. Install the APK over ForeverGo Dev (including Mali Alpha 1). It installs alongside the [regular app](https://github.com/racha/ForeverGo/releases/latest). If both apps use the same game folder, they share game settings and addons. This test build includes diagnostic logging and uses GitHub only for addons.

## What to test

1. Start with both choices on **Automatic**. Mali, Immortalis, Xclipse and PowerVR use GameNative with the phone’s System driver. Adreno keeps Standard and its previous automatic driver. Frame generation is available only on Adreno in this build.
2. Visit the same area twice at the same resolution to check texture loading and stutter. Then change only the wrapper and repeat. GameNative enables texture caching.
3. If the game crashes or looks wrong, reopen Settings → Graphics and reset both choices to Automatic. Manual choices keep the launcher open on startup.

**PanVK is experimental and may freeze or restart your phone.** It now requires confirmation on [eligible Mali and Immortalis devices](https://github.com/racha/ForeverGo/blob/alpha-2/MALI.md). Either wrapper can be paired with it. If the startup check fails, the game tries System for that launch.

Please share results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU, Android version, wrapper, driver, approximate FPS and how far you got. Keep account details, login codes and raw logs private.

## Build verification

- ForeverGo Dev, `app.wowforeverytouch.dev`, version `0.0.1-beta.3-alpha.2-dev` (124). Same signing certificate as Alpha 1.
- SHA-256 `82885ddb2e998b79169de060f72c37dcba69657bf16c573e934d15c51b4b1529`
- Built locally. All 43 focused tests and the Lua suite passed. The full Android suite had 997 passes, two skips and one known failure in the test for a local WoW installation. Gameplay on Alpha 2 still needs device testing.

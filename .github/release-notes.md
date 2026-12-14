# ForeverGo Beta 3 · Mali Alpha 1

This test build adds experimental support for selected Arm Mali and Immortalis GPUs on **64-bit Android 12 or later**. Gameplay on Mali still needs verification. [Check your GPU and see the test guide](https://github.com/racha/ForeverGo/blob/alpha-mali-1/MALI.md).

## Install

Download **ForeverGo-Mali-Alpha-1-dev.apk** below. It installs as **ForeverGo Dev** (`app.wowforeverytouch.dev`, version `0.0.1-beta.3-dev`, build 123). The regular app stays installed. If both apps use the same game folder, they share its game settings and addons. Close the game before switching apps.

This Dev build includes diagnostic logging. The addon browser uses GitHub only. Use the [regular release](https://github.com/racha/ForeverGo/releases/latest) for everyday play.

## What to test

1. Leave **Settings → Graphics → Graphics driver** on **Automatic** and press **Play**. ForeverGo checks the bundled [PanVK r10 driver](https://github.com/JimVulkan/mali-panvk/releases/tag/v1.6.0). If the check fails, it tries the system driver.
2. Check character selection, terrain, textures, touch input and background resume. On Mali, frame generation is off and the game waits for you to press Play each time you open the launcher.
3. If the game crashes or graphics look wrong, reopen ForeverGo Dev and select **This device’s own driver** to compare.

Please report your Mali test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU, Android version, driver and furthest successful step. Leave out login codes, account details and raw logs.

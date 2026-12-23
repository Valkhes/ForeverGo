In Beta 4.6 you can pick the Legacy backend for LSFG on every phone, in **Quick Menu → Frame gen**. Native stays the default. ForeverGo plays World of Warcraft: Forever with touch controls on Android.

## Legacy frame generation

Until now, only Snapdragon phones showed this choice. To use it:

1. Turn on **Frame generation** in **Settings → Graphics**, with LSFG as the engine, and start the game.
2. In **Quick Menu → Frame gen**, set the frame multiplier to 2x or more.
3. Under **Backend**, pick **Legacy (layer)**. If the menu says "Applies the next time you start the game.", restart the game. ForeverGo remembers your choice.

Legacy has only been run on Snapdragon, so on Mali, Xclipse and PowerVR it may not work. If the game closes at the start or looks wrong, **Settings → Graphics → Reset all graphics options** brings Native back. The reset also sets the wrapper, driver and advanced options back to Automatic.

## Pixel 8 Pro

On a Pixel 8 Pro with an Android 17 beta, ForeverGo could crash as soon as you opened it. [Valkhes](https://github.com/Valkhes) fixed the cause in [#40](https://github.com/racha/ForeverGo/pull/40). The app now starts on the Pixel 8 Pro that had the crash, tested with a build that has the fix.

## Also new

- **Zoom in** and **Zoom out** are two new actions in the ForeverGo spellbook. Each tap moves the camera one step. Put them on the Spellwheel or a quick button.
- You can now save a debug report to a folder on your phone: **Settings → Troubleshooting → Save**.
- Switching **Debug Log** on during a game no longer shows a row of coloured pixels at the bottom of the screen.

Everything in the last update is in the [Beta 4.5 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4.5%2B405).

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back. You can still add an addon from a GitHub link with the **+** button.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with an earlier test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- When we tried **Legacy** for Beta 4.2, it added no frames on a Galaxy S26 Ultra. If you see no extra frames with it, use **Native (renderer)**.
- With frame generation at 2x or more on the **Legacy** backend, the FPS limiter, battery saver and Thermal protection have no effect.
- With frame generation at 2x and a low FPS limit, movement can look uneven. We saw this at 20 FPS.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

## Files

- `ForeverGo-v0.0.1-beta.4.6+406.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.6+406.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.6+406.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

You can check these files with GitHub's attestation: [how to check a download](https://github.com/racha/ForeverGo#check-where-a-download-came-from).

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/CZVhmYg8qa). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

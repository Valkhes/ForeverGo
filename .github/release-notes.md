The third beta of ForeverGo: World of Warcraft: Forever with touch controls on Android.

## New

- **Pick your graphics driver:** Settings → Graphics lists the drivers for your phone, with a short description of each. Automatic still picks one for you. Recent Snapdragon phones also get **Turnip V32 (patched)**, with extra stability fixes.
- **More drivers to download:** get newer Turnip versions, such as Turnip Gen8 V41, inside the app. Your own driver ZIPs work too. Adding a driver doesn't switch to it until you select it.
- **Graphics wrapper:** choose between Standard and GameNative, separately from the driver.
- **Advanced graphics:** options for video memory, texture conversion, shader caches and more. Only the ones that work on your phone are shown.
- **Help after crashes:** if the game crashes twice in a row soon after starting, ForeverGo offers your last working graphics settings, Automatic or your phone's own driver.
- **Experimental support for more phones:** Mali, Immortalis, Xclipse and PowerVR GPUs can now try the game. See the [Mali guide](https://github.com/racha/ForeverGo/blob/main/MALI.md).

## Changed

- The spell wheel always opens on page 1.
- The voice button looks the same with touch and controller: a black button with a white microphone.
- Debug reports show which graphics driver the game used and why the app last closed.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**. PanVK, the optional driver for Mali, can freeze or restart some phones.

Thanks to [goldenpipes](https://github.com/racha/ForeverGo/pull/2) for the GameNative wrapper proposal and the Pixel 9 Pro XL testing.

## Files

- `ForeverGo-v0.0.1-beta.3.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.3.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.3.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). If you have WoW Foreverywhere or an older ForeverGo test build, uninstall it once first. Your game files and addons stay on your storage. ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

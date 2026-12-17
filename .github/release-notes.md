A small update to Beta 4 of ForeverGo: World of Warcraft: Forever with touch controls on Android.

When you tap **Exit** in the game notification, it now says "Safely exiting…" and "Saving your game, about 15 seconds", and it goes away once the game has closed. In Beta 4 the game saved too, but the notification kept saying "Game is still running", so it looked as if nothing was happening. You'll see the same message when you exit from the Quick Menu or swipe the app away.

Everything else that's new is in the [Beta 4 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4).

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with our last test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- With frame generation at 2x or more, the app's frame rate limit, battery saver and Thermal protection have no effect.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

## Files

- `ForeverGo-v0.0.1-beta.4.1+401.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.1+401.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.1+401.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

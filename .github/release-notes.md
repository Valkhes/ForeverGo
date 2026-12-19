A small update to Beta 4 of ForeverGo: World of Warcraft: Forever with touch controls on Android.

## WoW no longer starts by itself

After this update, opening ForeverGo takes you to the home screen, and WoW starts when you tap **Play**. If you want it to start by itself again, tick **Auto-start** next to the Play button. The same setting is in **Settings → App** and in the Quick Menu, where it's called "Start WoW when ForeverGo opens".

It also decides what happens after a game update: without the tick, WoW waits for you to tap Play. Leaving the game doesn't start it again, ticked or not.

## Bank and hearthstone

In touch mode, opening the bank could bring up a message that ForeverGo "has been blocked from an action only available to the Blizzard UI". The bank then looked empty, and your hearthstone and other items in your bags could stop working until you reloaded.

No items were lost. Our addon handled the bags in a way that made WoW block its own bank window, so the bank couldn't show its slots. We changed how the addon checks which bags are open and how the Bags button opens them. If you still see the message, please tell us.

## Also changed

- **Pet ring:** hold your pet's portrait to hide the buttons around it, and hold it again to bring them back. Each character remembers its own choice. Turning the camera now also works from that part of the screen.
- **Frame generation:** the FPS limiter, the idle battery saver and Thermal protection now also work at 2x or more with the **Native** backend, which is the default.

## Exit notification

When you tap **Exit** in the game notification, it now says "Safely exiting…" and "Saving your game, about 15 seconds", and it goes away once the game has closed. In Beta 4 the game saved too, but the notification kept saying "Game is still running", so it looked as if nothing was happening. You'll see the same message when you exit from the Quick Menu or swipe the app away.

Everything else that's new is in the [Beta 4 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4).

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with our last test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- With frame generation at 2x or more on the **Legacy** backend, the FPS limiter, battery saver and Thermal protection still have no effect.
- With frame generation at 2x and a low FPS limit, movement can look uneven. We saw this at 20 FPS.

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

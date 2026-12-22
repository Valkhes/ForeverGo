Beta 4.5 fixes the camera when you look around by touch, and stops the phone from changing your game options on the PC. ForeverGo plays World of Warcraft: Forever with touch controls on Android.

## Fixes

- **Looking around by touch:** in Beta 4.4 the camera could stop and then jump while you dragged. Proton 11.0-3 makes a cursor call that ForeverGo's display server ignores, and Wine then dropped the finger movements that followed. ForeverGo now corrects this in Proton when the game starts.
- **Game options on your PC:** playing on the phone could change options on your PC, such as the camera following style. Options are now kept on the phone. If one is wrong on your PC, set it there once more after this update. Options you change in the game's menu on the phone no longer reach the PC.
- The window shown while the game closes now says that saving usually takes about 15 seconds. It said up to 30.

## Render scale

**Settings → Graphics** has a render scale of 100, 85 or 75%. A lower value draws the game world at a lower resolution; the game's interface stays sharp. It takes effect the next time you start the game. Nothing changes until you pick one, and choosing a graphics preset sets it again.

Everything in the last update is in the [Beta 4.4 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4.4%2B404).

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back. You can still add an addon from a GitHub link with the **+** button.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with an earlier test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- The **Legacy** frame generation backend added no frames when we tried it on a Galaxy S26 Ultra. Use **Native**, which is the default.
- With frame generation at 2x or more on the **Legacy** backend, the FPS limiter, battery saver and Thermal protection have no effect.
- With frame generation at 2x and a low FPS limit, movement can look uneven. We saw this at 20 FPS.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

## Files

- `ForeverGo-v0.0.1-beta.4.5+405.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.5+405.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.5+405.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/CZVhmYg8qa). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

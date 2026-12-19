This update to ForeverGo, World of Warcraft: Forever with touch controls on Android, adds graphics presets, a warning on phones with little memory, and frame generation on every GPU.

## Graphics presets

**Settings → Graphics → Graphics preset** sets WoW's own graphics options to Minimum, Low or Medium. Low is what ForeverGo has always used for a new install. Minimum also draws the game at 75% of your chosen resolution, with the lowest textures and view distance.

If WoW has never started on your phone, Play asks you once which preset you want. You can skip it. If you already play, ForeverGo doesn't ask, and your settings only change if you pick a preset yourself. Presets don't change your resolution, driver, frame generation or battery settings. If you use the Forever Smart Graphics addon, it overrides the preset, and the preset window tells you so.

[Valkhes](https://github.com/Valkhes) made the presets ([#27](https://github.com/racha/ForeverGo/pull/27)).

## Memory

ForeverGo now asks for at least 8 GB of RAM, and we recommend 12 GB.

On a phone below the minimum, usually one with 4 or 6 GB, Play now warns you that Android may close the game while the world loads. You can play anyway and turn the warning off. Valkhes made this too ([#26](https://github.com/racha/ForeverGo/pull/26)).

## Frame generation on every GPU

Frame generation was only offered on Snapdragon. It's now in **Settings → Graphics** on every phone. You still need your own Lossless.dll from Lossless Scaling.

We have only tested it on Snapdragon. We don't have a Mali, Xclipse or PowerVR phone to try it on, so it might not work there. On those phones ForeverGo checks the graphics driver before the game starts. If the driver can't do it, the game starts without frame generation and a message says so. If the game closes at the start with frame generation on, turn it off in Settings.

## Also changed

- **Mail:** on a nearly square screen, such as an unfolded foldable, an open letter could run off the right side of the screen. The mailbox now gets smaller while a letter is open, so both fit. We haven't tried this on a foldable yet, so please tell us if it's still cut off.
- **Addons → Browse:** when CurseForge turns our search down, the list now says that CurseForge search isn't available. Before, it said "Nothing found". Without a connection, it tells you to check it.
- **Download all game data:** for English (UK) and Italian it fetched every language and stopped at 99%. It now fetches only the files your language needs.
- **What's new in the game:** the ForeverGo window now lists the addon changes since Beta 4, including how to hide the buttons around your pet.

Everything in the last update is in the [Beta 4.1 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4.1%2B401).

## Thanks

Thanks to Valkhes for both pull requests in this release, and to the players on Discord who reported the stuck download and the mail window.

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back. You can still add an addon from a GitHub link with the **+** button.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with our last test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- The **Legacy** frame generation backend added no frames when we tried it on a Galaxy S26 Ultra. Use **Native**, which is the default.
- With frame generation at 2x or more on the **Legacy** backend, the FPS limiter, battery saver and Thermal protection still have no effect.
- With frame generation at 2x and a low FPS limit, movement can look uneven. We saw this at 20 FPS.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

## Files

- `ForeverGo-v0.0.1-beta.4.2+402.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.2+402.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.2+402.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

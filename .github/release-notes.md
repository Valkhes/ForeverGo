The fourth beta of ForeverGo: World of Warcraft: Forever with touch controls on Android.

## Saving your game

Earlier versions could lose addon settings and your Spellwheel setup when you closed the app. The game only writes them when it closes normally, and the app often stopped it before that.

- **Exit** in the Quick Menu and in the notification now lets the game save first. You'll see "Saving and closing" for about 15 seconds.
- **Swiping the app away** saves too.
- **Close now** appears if you don't want to wait.

Force stop, a crash or an empty battery can still lose your latest changes.

## New

- **Keyboard and Paste in the Quick Menu:** tap with four fingers to open it. Both buttons are at the top of every tab.
- **Storage:** choose shared or app storage when you first set up, or copy the game between them later in Settings → Storage.
- **Spellwheel:** hold a spell to move it, or tap a slot with the ForeverGo spellbook open to assign one. You can undo a change and fill the wheel from your action bars.
- **Mounts:** put mounts on the Spellwheel and on quick buttons. There's also a random favorite mount button, under Go actions in the ForeverGo spellbook.
- **App language:** choose it in Settings → App. There are 14 translations. Some of the newest texts are still in English.
- **More ways to sign in:** the browser sign-in accepts the other providers Battle.net offers, such as Google. If you have more than one WoW account, the game uses the one you pick.
- **Voice chat:** let the game use your microphone. It's off until you turn it on.
- **Thermal protection:** lowers the frame rate while your phone is hot. It's off by default, in Settings → Graphics.
- **Device test report:** Settings → Troubleshooting creates a report you can check before sharing.

## Changed

- The frame rate limit gives steadier frames.
- The Addons screen scrolls more smoothly, and lists you've already opened show at once. Installed addons with an update come first.
- Bags, World Map and Professions no longer bring up Blizzard's custom script warning.
- Hold Jump to swim up, and stand the stance bar upright in Edit Mode.
- The game always starts fullscreen.
- Phones with 8 GB of memory or less now have a default limit on graphics memory, meant to stop the game from closing in crowded places. You can change it under Settings → Graphics → Advanced graphics.
- On graphics drivers other than Turnip and PanVK, the game keeps compiled shaders between launches.
- Debug Log optimisation.

## Fixed

- Macros that share a name can each have their own button ([#5](https://github.com/racha/ForeverGo/issues/5)).
- Reload works while the ForeverGo settings are open in the game.
- Background threads no longer pile up when you start the game several times in a row.

## Known problems

- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with our last test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- With frame generation at 2x or more, the app's frame rate limit, battery saver and Thermal protection have no effect.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

Thanks to [Valkhes](https://github.com/Valkhes), who wrote 16 of the pull requests in this release, and to Cameron Morrow for putting addons with an update first.

## Files

- `ForeverGo-v0.0.1-beta.4.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

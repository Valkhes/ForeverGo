Beta 4.4 updates Proton, fixes controllers, makes closing the game safer, and adds a few touch controls. ForeverGo plays World of Warcraft: Forever with touch controls on Android.

## Proton, sound and graphics

- **Proton 11.0-3:** ForeverGo now runs the game on GameNative's Proton 11.0-3 build. It keeps the fixes for WoW on ARM64 from the old build and adds a faster way for Wine to wait on threads on Android. The first start after the update takes longer: ForeverGo unpacks the new Proton, deletes the old one and sets up Wine again. Your game files, settings and addons stay. The app download is about 13 MB larger. On a Pixel 7 Pro, Valkhes measured 10 to 22% more FPS. [Valkhes](https://github.com/Valkhes) made this in [#37](https://github.com/racha/ForeverGo/pull/37).
- **Graphics presets:** WoW's own hardware check no longer replaces the preset you picked on the first start of the game. **Minimum** now also lowers the raid settings. [Valkhes](https://github.com/Valkhes) made this in [#34](https://github.com/racha/ForeverGo/pull/34).
- **Sound:** the audio runs at your phone's own sample rate and no longer asks Android for low-latency audio. On a Pixel 7 Pro, Valkhes measured about a fifth of the CPU time for audio. [Valkhes](https://github.com/Valkhes) made this in [#35](https://github.com/racha/ForeverGo/pull/35).
- **Mali with the System driver:** frames no longer jump back by one or two, for example on the loading bar. [Valkhes](https://github.com/Valkhes) made this in [#36](https://github.com/racha/ForeverGo/pull/36).

## Touch controls

- Hold the menu button to open the game menu. A tap still opens the list, and **Game Menu** is now first in it.
- The **Game menu** action on a button works. Before, it did nothing. Buttons you already set up are fixed when you start the game.
- When a spell or item needs a piece of gear (an enchant, Disenchant, sharpening stones, oils, poisons, armor kits, lures), your bags and the character screen open side by side. Pick Lock and Feed Pet open the bags only. They close again afterwards, unless you had them open already. Nothing changes in combat.
- Enchanting from the spell wheel opens your bags on the left and moves the Enchanting window to the right.
- Quick buttons move only after a hold. A quick tap or a short slide no longer moves them.
- **Back** closes the ForeverGo spellbook instead of opening the game menu behind it.
- A game window you open while the ForeverGo settings or spellbook is open now comes up in front of it.
- The pet frame sits under the player frame again when your Edit Mode layout had moved it.
- The **Buttons** page lists each quick button once. It listed every one twice since Beta 1.

## Controllers

- L2 and R2 on a Nintendo Pro Controller, or any pad that sends them only as buttons, stay held while you move a stick. They also work after you used a pad with analog triggers.
- Pads that send L2 and R2 both as a trigger and as a button no longer let go of a key bound to them in the middle of a pull.
- Opening the Quick Menu, or switching away from the game, lets go of every stick, trigger and button you were holding. Before, the game could keep a stick or a key held.

## Closing and starting the game

- The game is only stopped once it has finished saving. If it is still writing after 5 minutes, it is stopped and you are told that recent changes may be lost.
- Wine processes left from an earlier game are ended. One of them could keep a processor core busy during the next game.
- ForeverGo only stops its own processes when the game starts, pauses or ends.
- A game start you cancelled can no longer interfere with the next one.
- The password sign-in file is written right before the game starts and removed if the start fails.

## Downloads, addons and drivers

- The full game download no longer says it is complete while files are missing. If some keep failing, it stops and **Try again** in Settings fetches only what is missing.
- Updating several addons at once no longer skips one. A cut-off or damaged addon zip never replaces a working addon, and half-downloaded zips are cleaned up.
- **Add a driver** accepts newer PanVK builds such as r11, on the same Mali phones as the built-in one, and checks them the same way before the game starts.
- Choosing a driver you added or downloaded now asks first. A driver runs as code with ForeverGo's access, so only add one from a source you trust.
- Storage only deletes copy folders that ForeverGo made itself. Before, a folder of yours with a similar name could be deleted.
- Frame generation is no longer described as off on Mali phones.

## Frame generation

- The frame generation renderer now waits for each frame to be shown before it reuses or frees it. This affects switching engines, turning frame generation off, resizing and coming back from the background.

## Debug reports

- Fewer false findings: leaving the world, logging out, going back to the login screen, quitting from the login screen and a black first picture on the character screen are no longer reported as problems.
- The report no longer includes pictures from **Mark problem**, since they can show chat and names. They stay on the phone. The report also leaves out the text of addon errors.

Everything in the last update is in the [Beta 4.3 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4.3%2B403).

## Thanks

Thanks to Valkhes for the Proton update, the preset, sound and Mali fixes, and to [supermush-dif](https://github.com/supermush-dif) for reporting the controller problem in [#30](https://github.com/racha/ForeverGo/issues/30).

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back. You can still add an addon from a GitHub link with the **+** button.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with an earlier test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- The **Legacy** frame generation backend added no frames when we tried it on a Galaxy S26 Ultra. Use **Native**, which is the default.
- With frame generation at 2x or more on the **Legacy** backend, the FPS limiter, battery saver and Thermal protection have no effect.
- With frame generation at 2x and a low FPS limit, movement can look uneven. We saw this at 20 FPS.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

## Files

- `ForeverGo-v0.0.1-beta.4.4+404.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.4+404.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.4+404.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/CZVhmYg8qa). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

The FrameGen update adds two free frame generation engines to ForeverGo, World of Warcraft: Forever with touch controls on Android. It also fixes windows that ran off the screen and makes it easier to send us what we need when something goes wrong.

## Frame generation without Lossless Scaling

You can now choose between three engines in **Settings → Graphics → Frame generation**:

- **LSFG** is the one ForeverGo has always used. It needs your own Lossless.dll from Lossless Scaling, and it stays selected if you already use it.
- **ZeroFG** is free and needs no extra file.
- **WFG** is free and needs no extra file. It pauses when the game drops below 20 FPS.

All three go up to 4x. If you start the game with frame generation on, you can switch between them while you play, in the Quick Menu's **Frame gen** tab (it was called LSFG before). Switching to LSFG on the **Legacy** backend waits for the next start. We tried 2x and 3x with each of them on a Galaxy S26 Ultra.

**Pixel, MediaTek and Exynos phones:** you can try it, but we have only tested frame generation on Snapdragon. ForeverGo asks your graphics driver before the game starts. If it can't run the engine, the game starts without frame generation and a message says so. If you try it, tell us your phone, the engine and how it looks.

Generated frames add a little input delay, and text that moves fast can smear.

## Windows that ran off the screen

- The tabs at the bottom of the mailbox, merchant, friends and auction house windows should now fit on the screen.
- The character window gets smaller while you pick an icon for an equipment set, so **Okay** and **Cancel** stay on the screen. The bank windows do the same for a tab icon. The enlarged spellbook should fit too.
- Windows open to the right of the Shift, Ctrl and Alt keys instead of under them.
- **Window scale** now works. It goes from 70% to 100%, and 100% is the largest size that fits. If you changed it before, it starts at 100%.

We checked the character, friends, map and bag windows in the game. The mailbox, merchant, auction house, bank and spellbook are only checked by calculation, so please tell us if a tab or button is still cut off.

## When something goes wrong

- **Debugging:** turn it on in **Settings → Troubleshooting**, play until it goes wrong, then tap **Share debug report**. It now records the game side as well: addon errors, windows, graphics, frame times, memory, heat and network. Logins, chat and names are taken out of the text.
- **Mark problem:** while Debugging is on, the Quick Menu has this button. Tap it when you see the problem, and the report gets a picture of that moment. Pictures can show chat and names. You can leave them out before you share.
- **Crash report:** if ForeverGo crashes, a small screen now shows the report, so you can copy or share it. [Valkhes](https://github.com/Valkhes) made this in [#24](https://github.com/racha/ForeverGo/pull/24).

## Also changed

- Names that were cut off in Settings and the Quick Menu now fit in seven languages.

Everything in the last update is in the [Beta 4.2 release notes](https://github.com/racha/ForeverGo/releases/tag/v0.0.1-beta.4.2%2B402).

## Thanks

Thanks to Valkhes for the crash screen, to [ZeroFG](https://github.com/ZeroFGLabs/ZeroFG) and [WinNative](https://github.com/WinNative-Emu/WinNative) for the two new engines, and to the players on Discord who reported the windows.

## Known problems

- **CurseForge addons:** searching and installing them doesn't work right now. We're waiting for a new API key, and you won't need to update the app when it's back. You can still add an addon from a GitHub link with the **+** button.
- **Pixel 10 and 11:** support is still experimental. A Pixel 10 Pro didn't get into the game with an earlier test build.
- The memory limit for phones with 8 GB or less hasn't been tried on such a phone. If textures look worse or the game won't start, set **Video memory limit** to 4 GB and tell us.
- The **Legacy** frame generation backend added no frames when we tried it on a Galaxy S26 Ultra. Use **Native**, which is the default.
- With frame generation at 2x or more on the **Legacy** backend, the FPS limiter, battery saver and Thermal protection have no effect.
- With frame generation at 2x and a low FPS limit, movement can look uneven. We saw this at 20 FPS.
- If you open another window while the ForeverGo settings window is open in the game, it opens behind it.

If the game crashes or looks wrong after you change a graphics setting, use **Settings → Graphics → Reset all graphics options**.

## Files

- `ForeverGo-v0.0.1-beta.4.3+403.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.4.3+403.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.4.3+403.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

Close the game, then use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). ForeverGo Dev test builds install separately, so you can keep or remove them.

Please report your test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

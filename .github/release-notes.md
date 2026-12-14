The second beta of ForeverGo: World of Warcraft: Forever on Snapdragon Android phones, with a touch UI.

## New

- **Touch tour:** before your first Play, seven short steps show the gestures and end at Help. Skip any time, or replay it from **Settings → Controls → Show the touch tour again**.
- **Help:** the side rail opens the new step-by-step [guides](https://racha.github.io/ForeverGo/guides.html), with screenshots.
- **Keyboard:** a three-finger tap now opens and closes the keyboard.
- **Lock:** lock the spell wheel and quick buttons so they don't move by accident.
- **Sign-in:** browser sign-in is the default, and the first Play asks which sign-in you want in a smaller two-card picker. If Battle.net loops after the Authenticator, the page restarts once by itself.
- **Back paddles:** under **Settings → Controls → Back paddles**, each paddle can copy a gamepad button you pick.
- **Keyboard and mouse:** type Korean, Japanese and Chinese on a physical keyboard; mouse side buttons reach the game; the cursor hides while you play with a gamepad.
- **Graphics drivers:** newer Turnip drivers. Mesa 26.3.2 for Adreno 7xx, and an updated Adreno 8xx driver, both with sync fixes.

## Fixes

- The updater's download has the right file name.
- Fixed a first-launch bug that could pick the wrong game.
- Settings export says whether the export is complete.

Several of these come from the upstream WoW Foreverywhere project (#99, #101, #102, #107). Thanks to its maintainers.

## Files

- `ForeverGo-v0.0.1-beta.2.apk`: the app. Check it against `ForeverGo-v0.0.1-beta.2.apk.sha256`.
- `ForeverGo-addon-v0.0.1-beta.2.zip`: the touch UI addon on its own. The app installs it for you; you only need this to install it by hand.
- `WoW-Foreverywhere.apk`: the same APK under the name beta 1's updater looks for. You don't need to download it.

## Update

From beta 1, use **Settings → Update app**. It installs over the top; your sign-in, settings and addons stay.

New install: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo). If you have WoW Foreverywhere or an older ForeverGo test build, uninstall it once first. Your game files and addons stay on your storage.

Please report your test results in the [ForeverGo Discord](https://discord.gg/dxD5qAEGK). Include your phone model, GPU and Android version. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues).

ForeverGo is not affiliated with or endorsed by Blizzard Entertainment.

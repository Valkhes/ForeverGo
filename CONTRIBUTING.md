# Help test ForeverGo on your phone

Help us get ForeverGo running on more Android phones and tablets. If the game won’t start, tell us the last screen you saw. If it runs, help us find the driver and settings that keep it smooth on your hardware. You can do both on your device without writing code.

[Phone checklist](#stage-1--get-it-working) · [Use an AI assistant](#give-an-agent-the-guide) · [Build from source](DEVICE-AGENT.md#build-forevergo-dev) · [Compare FPS](#stage-2--find-a-sustainable-setting) · [Compare drivers](#compare-graphics-drivers) · [Copy a report](#send-your-findings) · [Submit a fix](#contribute-a-fix)

**Contributions are limited to the ForeverGo app.** Test a device, share your findings or submit an app fix with tests. The ForeverGo team maintains the website and knowledge base.

**Only have a few minutes?** Tell us your exact phone model, chip or GPU if known, Android version, ForeverGo version, what you tried and how far you got in the [ForeverGo Discord](https://discord.gg/CZVhmYg8qa). Say whether you used Automatic. If you already hit a freeze or reboot, report it now and skip further attempts.

A real example is [the Pixel 9 Pro XL investigation](https://github.com/racha/ForeverGo/pull/2). A contributor got in, moved around and reported lag. The wrapper and texture conversion work helped us support Mali. That first working configuration was worth sharing before anyone had solved performance.

## Give an agent the guide

An AI agent that can run commands on your computer, such as Claude Code, Codex CLI or Antigravity CLI, can do the test with you over ADB: read the phone's facts, try drivers and settings one at a time, measure and draft the report. The [AI agent guide](https://racha.github.io/ForeverGo/agent.html) has the full prompt, the model choice and the rules. The short form:

```text
Help me test and tune ForeverGo on my Android phone. First read this whole
guide and follow it:
https://raw.githubusercontent.com/racha/ForeverGo/main/DEVICE-AGENT.md
Set up ADB with me, check that the game gets into the world, then try
drivers and settings one change at a time and measure each against a
baseline. I sign in and do every input from Play until the game has
closed. Ask before the first ADB command, before changing a setting and
before installing anything. Put my settings back and finish with a draft
report. Publish nothing without my yes.
```

If your agent can't open the link, [open the file on GitHub](DEVICE-AGENT.md) and paste or attach the **whole file**. A chat assistant without tools can guide you one step at a time on the phone. Read commands before approving them. Never upload a login screen, a raw report or a session transcript.

## Stage 1 — Get it working

### Prepare the phone

1. Use a real 64-bit ARM Android 10+ device. Allow roughly 80 GB for game data and 4 GB for the app. Start with a comfortable, cool phone and a reliable connection. See [device requirements](https://racha.github.io/ForeverGo/devices.html) and [account considerations](https://racha.github.io/ForeverGo/account-safety.html) before deciding to play.
2. If you're already playing, first write down your current settings and result. **Keep your working installation.** Close the game cleanly and back up your game folder's `WTF` and `Interface` folders privately before sharing a game folder with a test build. Layouts can sync across devices. Avoid changing Edit Mode layouts or keybinds during tests.
3. For a first install use the [official release](https://github.com/racha/ForeverGo/releases/latest). Match the versioned APK's SHA-256 to the file beside it. On a computer, run `shasum -a 256 filename.apk` or PowerShell `Get-FileHash .\filename.apk -Algorithm SHA256` and compare every digit. Stop on a mismatch or a signing conflict. [Install instructions](https://racha.github.io/ForeverGo/guides/install.html) cover file access, **Install fresh** and **Choose folder**. Never uninstall your play app to make a test build fit.
4. Record the app version from **Settings → Fix a problem → Device report → Copy diagnostics** and the game build if shown. Note fresh install or update, internal or removable storage, input method and optional addons. If you don't know your GPU, leave it unknown. Phones with the same marketing name can use different chips.

### Make one baseline run

1. In **Settings → Graphics**, note the current choices. Use **Automatic** for driver, wrapper and **Fine tuning** (all on the **Driver** page), **720p** for resolution and frame generation off for this comparison. These are test conditions. Keep a note of anything unavailable. If you want to clear overrides, **Driver → Reset all** resets the driver, wrapper and Fine tuning together. Check resolution and frame generation separately.
2. Press **Play**. [Sign in yourself](https://racha.github.io/ForeverGo/guides/sign-in.html). Record the last checkpoint you actually saw. Track progress through the launcher, Play, sign-in, character selection and entry into the world. The order may vary by sign-in method. Initial downloads and shader compilation can make the first visit unusually slow.
3. Enter a quiet area and spend **five minutes** in the world. Walk, turn the camera, open and close bags, tap a button and check text, terrain, textures and sound. With a controller, check both sticks and a button separately. Note missing controls, flashes, black surfaces, stops or disconnects and when they occurred.
4. Exit cleanly through the game menu. Check diagnostics before another launch. Start again with the same settings and confirm you can enter the world and move again. Report both attempts. Two entries with usable controls and correct rendering, including the five-minute run, are our threshold for starting Stage 2. A successful sign-in or a single good launch is a **partial** result.

| Last thing you saw | Useful next check |
| --- | --- |
| APK won't install or launcher closes | Record the exact Android error, version, available space and whether an older install exists. Avoid uninstalling or downgrading. |
| Can't write files, find the game or finish an update | Check file access, chosen root, space and client build. Report the step, percentage and error without the path. Leave graphics alone. |
| Login repeats or disconnects | Pause logs and screen sharing. Follow [sign-in help](https://racha.github.io/ForeverGo/guides/addons-help.html). Share only the error number and stage. |
| Play returns to launcher, black screen or corrupt world | Note whether audio or input continues, elapsed time and the driver evidence below. Try one relevant change from the table below. |
| World looks right but controls fail | Try **Settings → Fix a problem → Test controller** for a pad. Say which physical control registered there and what the game did. For touch, describe the gesture, open windows and screen orientation. |
| Works at first, then slows down or exits | Note the minute, heat warning, battery, charging, downloads, scene and last exit reason. Stop at overheating, a device freeze or a reboot. |

### Try a targeted fix

The **wrapper** connects the game to a Vulkan **driver**, the software for your GPU. They are separate settings. Save the evidence from the failing run first. Exit the game, change **one** item, press Play again and repeat the same check. Restore the previous choice before trying a different cause.

| GPU shown in Graphics | First comparison after Automatic fails |
| --- | --- |
| Adreno | Automatic normally uses Standard. If it picked Turnip, keep the wrapper and try **Phone's own driver**. If it already picked that, keep it and compare **GameNative**. Only try a bundled alternative like V32 (patched) if the app offers it for your GPU. |
| Mali or Immortalis | Start with GameNative and System via Automatic. Keep System and try **Standard**. [PanVK is optional and can freeze or restart a phone](MALI.md). Skip it for routine testing. |
| Xclipse or PowerVR | Experimental. Compare GameNative with Standard on System. Keep texture conversion automatic. |
| Unknown or misidentified | Copy the GPU renderer and profile from the report summary. Stay on System and report the discrepancy. Never force a driver intended for another chip. |

For missing textures, try **Settings → Graphics → Driver → Fine tuning → Texture conversion (BCn) → Always** if available, in a separate run. It can cost memory and speed. A newly downloaded driver only runs after selection and relaunch. Avoid random driver ZIPs. If the recovery prompt appears, record the failed choices and use **Restore last working** or **Use Automatic**. Don't deliberately trigger more crashes to make that prompt appear.

### Save the right evidence

- Immediately after a run, open **Settings → Fix a problem → Device report → Copy diagnostics** and paste into a private note. Look for **Last graphics launch**, **Vulkan driver in the last launch**, **App exits** and **Wine exit status**. Compare the menu choice, the launch plan and what DXVK actually reported. Preserve “unverified” or a fallback. A prior run may be the last one recorded if the new attempt failed early.
- For a repeatable problem, after sign-in and only if safe, turn **Record a problem** on in **Settings → Fix a problem**, reproduce once, then **Share the report** to a private local destination. Reopen the launcher after a crash without pressing Play. Recording prevents automatic game startup. Turn **Record a problem** off afterwards. Skip this if it would capture sign-in. In game, **Quick Menu → More → Report a problem** can open a prefilled form and a share sheet. Review both before sending anything. Replace the prefilled ZIP reminder with redacted excerpts.
- Open `summary.txt` locally for the GPU renderer, profile, settings and build. The ZIP can also contain old app, Wine, crash and game logs. Automatic masking can miss details. **Share only relevant, checked lines.** Remove emails, credentials, codes, tickets, cookies, URL parameters, file paths, IPs, device IDs, serials, names, realms, guilds and chat. Crop or obscure screenshots. Never share game files, saved settings, `Lossless.dll` or keys. If unsure, send a text summary without files.

## Stage 2 — Find a sustainable setting

First post the working recipe if you might run out of time. Choose a goal such as steady 30 FPS with readable text, fewer pauses or lower heat. A higher peak alone doesn't mean it plays better.

1. **A is the working setup.** In the world, four-finger tap for **Quick Menu → Stats** to show the performance display. Keep frame generation off from launch. Record the FPS limit, in-game cap, VSync, screen refresh rate, idle saver and Smart Graphics state. Pause automatic quality changes for a controlled comparison if you can. If capped at 30, compare drops below 30, heat and clarity.
2. **Repeat a scene.** Pick a quiet route with the same view and zoom. Let downloads finish, walk it once to warm caches, then allow 30 seconds to settle. Move for 90 seconds, writing down FPS every 10 seconds or asking a helper to do it. Mark pauses and late drops. Keep brightness, charging, power mode, cooling and starting temperature comparable. Don't mix a busy city with a quiet field.
3. **B changes one thing.** Try Fair to Low for speed, or 720p to 900p for sharper text if there's room. Relaunch for launcher settings. Repeat the identical route and sampling, then restore A and repeat. Cool down between runs. If A also changed substantially, repeat in reverse order. Label a single pass preliminary.
4. Compare the middle reading of each sorted set of nine, the lowest reading, stutters, heat, image quality and input lag. A tie or regression matters. Repeat the better setup for ten minutes if comfortable. Stop for thermal warnings or instability. Check the second launch again. A separate frame-generation trial must label generated output separately. Frame generation has only been tested on Snapdragon and may not work on other chips. Never multiply base FPS to invent a reading.
5. Restore the player's preferred settings. Keep your exact before and after values and any problems. For automated sampling, controlled cross-checks and developer tests see the [agent and developer procedure](DEVICE-AGENT.md#stage-2-measure-one-change-at-a-time).

### Compare graphics drivers

If your phone offers another compatible driver, use it as B in the test above. A good result might be a fix for black textures or fewer crashes even if FPS stays the same.

1. **Save A.** Record the wrapper, exact driver name and version, resolution, cap and graphics preset. If A is Automatic, note which driver it chose. Pick a different build for B.
2. **Choose B.** In **Settings → Graphics → Driver**, start with a compatible driver already listed. On eligible Adreno devices, the page can also show optional Turnip builds matched to the GPU, each with a download icon. These are third-party downloads. Review the source and warning before deciding. If you download one, tap its card afterwards to pick it. Leave the wrapper and other settings unchanged.
3. **Verify B.** Press Play and repeat the route. Before the next launch, check the driver evidence in **Copy diagnostics**. DXVK may establish only the family, so report the selected build separately. If the game fell back or the driver is unverified, say so. Avoid attributing a gain to a build you couldn't confirm.
4. **Return to A.** Compare both A runs with B. Post the exact builds, results and any regressions, even if Automatic won. If only the phone's own driver is available, compare the wrappers separately or test a preset instead. Skip extra trials after a freeze, reboot or heat warning.

## Send your findings

Use the [Discord help forum](https://discord.gg/CZVhmYg8qa) for setup, working devices, failed attempts and tuning. Search for your model first. Reply in the same thread as you learn more. For a reproducible bug, [check existing issues](https://github.com/racha/ForeverGo/issues) and add evidence there or [open a bug report](https://github.com/racha/ForeverGo/issues/new?template=bug_report.yml). Link the two reports where appropriate. Only post information you are comfortable making public.

```text
[Working / partial / blocked / regression] Model · GPU · ForeverGo version
Chip, RAM, Android/API, game build, release or Dev + commit, fresh/update:
Storage type, touch/pad model, addons:
Stage 1 — steps, expected, actual, last checkpoint, time, attempts:
Wrapper + driver name/version for each run → launch plan → DXVK evidence:
Resolution, preset, advanced changes, frame generation, recovery:
Stage 2 — skipped because … / goal, route, Stats or Dev stats, duration:
Caps, refresh, VSync, adaptive settings, power/cooling:
A / B / A settings and readings, stutters, heat, visuals, input:
What failed, what helped, clean relaunch, rollback:
Short redacted error + matching exit reason, or unknown:
What another tester should verify, issue/PR if any:
```

**Example, invented numbers for format only**

> Partial · Example phone · Mali-G78 · beta 3 · Android 14. Touch. Automatic at 720p, no frame generation. Play reached character select twice, then black terrain with working audio on entry both times. GameNative + System in launch plan, DXVK unverified. Changed only wrapper to Standard. Terrain correct for five minutes, second launch untested. Skipped FPS. Next check is a clean relaunch on Standard.

## Contribute a fix

1. [Follow the Dev build and test steps](DEVICE-AGENT.md#build-forevergo-dev). Use a fork and a small topic branch from current `beta4`, the branch that takes pull requests from outside. If you cloned the official repository, add your fork as a separate Git remote for your branch. Record `git rev-parse HEAD` before changing anything. Reproduce on that revision and keep the original evidence.
2. Describe the smallest cause you can test. Add a failing regression test first where practical. Change one thing, keeping a fallback for other GPUs. Repeat the same device checks on the patch and rerun the relevant automated suites.
3. Inspect `git status --short`, `git diff --check` and `git diff --cached`. Stage only the app changes and their tests. Leave out generated assets, logs, captures, private settings, account data, binaries and signing material. Submit your branch from your fork as a pull request to `beta4`. The [compare page](https://github.com/racha/ForeverGo/compare) starts on `main`, so pick `beta4` as the base by hand. Include the issue, exact before/after results, failed attempts, test commands, limitations and how to undo it.

### From a fork to a pull request

If you cloned the official repo using the Dev instructions, create a personal fork on GitHub. Work on the topic branch you created during setup. The following example assumes your fork is named ForeverGo. Replace the sample login and paths with your own. Run one command at a time and check the output before continuing.

```bash
git branch --show-current
git remote add fork https://github.com/YOUR-LOGIN/ForeverGo.git
git diff --check
git add -- app/src/main/path/to/change app/src/test/path/to/test
git diff --cached --check
git diff --cached
git commit -m "Describe the device problem and the fix"
git push -u fork HEAD
```

Skip the remote setup if your fork is already configured. Check the destination before pushing. On GitHub choose your branch as the head and `racha/ForeverGo` → `beta4` as the base.

### Help another tester

Helping in Discord counts too. Ask for the last checkpoint and one missing fact at a time. Compare matching builds and GPUs, suggest one reversible test and add the outcome to the original thread. Never ask another player for remote access, credentials or an unreviewed log archive.

<div align="center">

<img src=".github/readme/crest.svg" alt="ForeverGo crest" width="160">

# ForeverGo

**World of Warcraft: Forever with touch controls on Android.**

[![release](https://img.shields.io/github/v/release/racha/ForeverGo?label=release&color=b08850)](https://github.com/racha/ForeverGo/releases/latest) [![downloads](https://img.shields.io/github/downloads/racha/ForeverGo/total?label=downloads&color=1689b0)](https://github.com/racha/ForeverGo/releases) [![license](https://img.shields.io/github/license/racha/ForeverGo?label=license&color=555)](LICENSE) [![Discord](https://img.shields.io/discord/1581989614388772996?label=Discord&logo=discord&logoColor=white&color=5865F2)](https://discord.gg/CZVhmYg8qa)

<img src=".github/readme/home.jpg" alt="ForeverGo in Silverpine Forest: unit frames, quests, minimap, move stick and spell wheel" width="900">

[Website](https://racha.github.io/ForeverGo) · [Test your device](https://racha.github.io/ForeverGo/testing.html) · [Download](https://github.com/racha/ForeverGo/releases/latest) · [License: GPL-3.0](LICENSE)

</div>

## What it is

ForeverGo installs WoW Forever from Blizzard's servers, signs you in and runs the game on your phone. A bundled addon adds touch controls: a move stick, a spellwheel and an Edit Mode for the HUD. Plug in a controller and the touch UI steps aside.

The game runs as Blizzard's own Windows ARM64 client under Wine with DXVK. Adreno GPUs use a Turnip driver or the phone's own. [Arm Mali and Immortalis](MALI.md), Xclipse and PowerVR support is experimental.

## Install

1. Download `ForeverGo-<version>.apk` from the [latest release](https://github.com/racha/ForeverGo/releases/latest).
2. Check it against the `.sha256` file next to it, if you like.
3. Open the APK on your phone and allow installs from your browser or file manager.

> [!IMPORTANT]
> ForeverGo is signed with a new key. An older build such as WoW Foreverywhere may have a different signature. If Android refuses an update, back up your settings and game data and ask in Discord before removing anything. Device testers can build ForeverGo Dev alongside the play app.

Setup guide: [racha.github.io/ForeverGo](https://racha.github.io/ForeverGo).

### Check where a download came from

This works for releases after Beta 4.5. On a computer, install the [GitHub CLI](https://cli.github.com), sign in with `gh auth login`, and run this in the folder with the APK, using your file's name:

```bash
gh attestation verify "ForeverGo-<version>.apk" --repo racha/ForeverGo --signer-workflow racha/ForeverGo/.github/workflows/release.yml
```

It also works for `WoW-Foreverywhere.apk` and the addon zip. If the check passes, our release workflow on GitHub built that exact file from the commit behind the tag shown in the result. If it finds no attestation or can't verify the file, and the release is newer than Beta 4.5, don't install it.

The check does not prove that the code is safe. Some parts, such as Proton and the graphics drivers, are downloaded ready-made during the build.

## Help test a device

[Phone checklist and report template](CONTRIBUTING.md) · [Website guide](https://racha.github.io/ForeverGo/testing.html) · [AI agent guide](https://racha.github.io/ForeverGo/agent.html) · [Brief for ChatGPT, Codex or Claude Code](https://raw.githubusercontent.com/racha/ForeverGo/main/DEVICE-AGENT.md)

Help us get ForeverGo running on more Android phones and tablets. Tell us where the game stops or which settings got you into the world. Already playing? [Compare two graphics drivers](CONTRIBUTING.md#compare-graphics-drivers) on the same route and share your FPS, heat and any glitches in [Discord](https://discord.gg/CZVhmYg8qa). You can do it all on your phone.

## Community

Join the ForeverGo Discord for help, bug reports, testing and chat: [discord.gg](https://discord.gg/CZVhmYg8qa)

Share feature suggestions and device compatibility reports there, too. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues) with steps to reproduce the problem.

## Requirements

ForeverGo runs the full desktop version of World of Warcraft: Forever, so it asks far more of a phone than a mobile game does. The table is based on our own tests and on reports from players, so treat it as a guide. Results differ between phones, even with the same chip.

<table>
<tr><td></td><th align="left">Minimum</th><th align="left">Recommended</th></tr>
<tr><th align="left">Chip</th><td>Snapdragon 8 Gen 2, 8 Gen 3 or 8s Gen 4</td><td>Snapdragon 8 Elite or newer</td></tr>
<tr><th align="left">Memory</th><td>8 GB RAM</td><td>12 GB RAM</td></tr>
<tr><th align="left">Android</th><td colspan="2">Android 10 or newer, 64-bit</td></tr>
<tr><th align="left">Storage</th><td colspan="2">Up to about 60 GB for the game, which downloads as you play, plus about 4 GB for the app</td></tr>
<tr><th align="left">Account</th><td colspan="2">Your own Battle.net account with World of Warcraft: Forever</td></tr>
</table>

**Speed:** Near the minimum, we have two reports of about 30 FPS on lower settings. One of them is from an app ForeverGo is based on, and it dropped to 17 to 25 FPS in Stormwind. Phones get hot while playing.

**8 GB phones:** One player's 8 GB device ran out of memory in a city and froze. That was on an app ForeverGo is based on. We don't have enough reports from 8 GB phones on ForeverGo to say more.

**Too slow in reports so far:** Snapdragon 7 Gen 4 and 8+ Gen 1. On the apps ForeverGo is based on, also Snapdragon 7 Gen 3 and 865.

**Experimental:** Some players got the game running on the Pixel 11 Pro, 11 Pro XL and 11 Pro Fold, on MediaTek phones with Mali-G615 or Immortalis-G925, and on the Exynos 2600. It may crash, run slowly or show graphics errors there.

## Phones

**Tested by us:** Samsung Galaxy S26 Ultra (Snapdragon 8 Elite Gen 5, Adreno 840). It runs. It is the only phone we have tested ourselves.

### Reported by players

Players and contributors told us about the phones below, up to December 18, 2026. Most rows are one person's report, and we haven't tested these phones ourselves. "Runs" means the game worked for the person who reported it. It doesn't tell you how well it will run on yours.

#### Snapdragon

| Phone | Chip or GPU | Report |
| :--- | :--- | :--- |
| Samsung Galaxy Z Fold 8 | 8 Elite Gen 5 | Runs. One player called it smooth but very hot. Another can't get past login. |
| Samsung Galaxy Z Fold 8 Ultra | Adreno 840 | Runs, with some lag. |
| Samsung Galaxy S24 Ultra | Adreno 750 | Runs. |
| RedMagic 12 Pro | Adreno 850 | Runs smoothly on default settings. |
| RedMagic 10 Pro | Adreno 830 | Runs. The player reported 60 FPS in Stormwind. |
| OnePlus 15 | Adreno 840 | Runs. |
| OnePlus 15R | Adreno 829 | Runs. |
| OnePlus 12R | 8 Gen 2, Adreno 740 | Runs with a 30 FPS limit. It froze and crashed at first, then ran for 45 minutes on the Turnip v27.0.0-R1 driver. |
| Oppo Find X9 Ultra | Adreno 840 | Runs. |
| Poco F9 Pro | 8 Elite Gen 5, Adreno 840 | Starts after switching the driver to Turnip Gen8 V41. Not played yet. |

#### Google Pixel, experimental

| Phone | GPU | Report |
| :--- | :--- | :--- |
| Pixel 11 Pro XL | PowerVR | Runs at about 30 FPS at 720p on a contributor's test build. |
| Pixel 11 Pro Fold | PowerVR | Runs at about 30 to 45 FPS at 720p on the lowest settings, on a Beta 4 test build. |
| Pixel 11 Pro | PowerVR | Runs on a Beta 4 test build, not smoothly in Stormwind. |
| Pixel 9 Pro XL | Mali-G715 | Runs with lag, on a modified version of the app. |

We don't have a Pixel 11 report from the released Beta 4 yet. If you have one, tell us how it runs.

#### MediaTek, experimental

Read the [Mali guide](MALI.md) first.

| Phone | GPU | Report |
| :--- | :--- | :--- |
| Motorola Edge 60 Pro | Mali-G615 | Runs. No FPS given. |
| Xiaomi 15T Pro | Immortalis-G925 | Runs. No FPS given. |

#### Samsung Exynos, experimental

| Phone | GPU | Report |
| :--- | :--- | :--- |
| Samsung Galaxy S26+ (Exynos 2600) | Xclipse | Ran at 25 FPS on very low settings, with the GameNative wrapper and the phone's own driver. The graphics broke after a phone and app update. |

### Too slow or not working yet

| Phone | Chip or GPU | Report |
| :--- | :--- | :--- |
| Asus ROG Phone 6 | Snapdragon 8+ Gen 1 | Mostly under 20 FPS, and close to 0 in Stormwind. |
| Honor 600 | Snapdragon 7 Gen 4 | 9 to 15 FPS. |
| Google Pixel 10 Pro | PowerVR | Doesn't load. |
| Google Pixel 8 Pro | Mali-G715 | Closes as soon as it opens, on Beta 4. |
| Poco X8 Pro Max | Dimensity 9500s | Starts, but the colours are broken. |

### Reported on similar apps

These reports come from the two apps ForeverGo is based on, not from ForeverGo itself. [See them on the devices page](https://racha.github.io/ForeverGo/devices.html#similar-apps).

### Phone not listed?

A phone with the same chip as one that runs may work too, but we can't promise it. The Poco F9 Pro needed a different driver from the other Adreno 840 phones.

To report a phone, post in [Discord](https://discord.gg/CZVhmYg8qa) with your phone model, chip or GPU, RAM, Android version, ForeverGo version, graphics wrapper and driver, and how far you got. Leave out account details, login codes and raw logs.

## Building from source

Follow the [Dev build and test instructions](DEVICE-AGENT.md#build-forevergo-dev) for the SDK, verified runtime downloads, ARM64 session helper, automated tests and safe installation. Then run the Dev build.

```bash
./gradlew --no-daemon --no-watch-fs -Pdev :app:assembleModernDebug
```

Check the exact Dev package before every install. Debug alone can target the play app. [How to contribute a fix](CONTRIBUTING.md#contribute-a-fix).

## Credits

ForeverGo is made by **HouseLegend** ([GitHub](https://github.com/racha) · [CurseForge](https://www.curseforge.com/members/houselegend/projects)).

ForeverGo is a fork of [**WoW Foreverywhere**](https://github.com/YoruDev-Ryland/WoWForeverywhere), which is a fork of [**wow-forever-android**](https://github.com/jaredgei/wow-forever-android) by jaredgei. They build on:

- [**GameNative**](https://github.com/utkarshdalal/GameNative), [**Pluvia**](https://github.com/oxters168/Pluvia), [**Winlator**](https://github.com/brunodev85/winlator) and the [**Bionic Vulkan wrapper**](https://github.com/leegao/bionic-vulkan-wrapper).
- The **WoW Forever RP6 community bundle** and [**arusiasotto**](https://github.com/arusiasotto/wow-forever-a840) for the Proton, DXVK and Turnip builds.
- [**lsfg-vk**](https://github.com/PancakeTAS/lsfg-vk) for frame generation, with the player's own copy of [Lossless Scaling](https://store.steampowered.com/app/993090/Lossless_Scaling/).
- [**ZeroFG**](https://github.com/ZeroFGLabs/ZeroFG) and WFG from [**WinNative**](https://github.com/WinNative-Emu/WinNative) for frame generation without it.
- [**Wine**](https://www.winehq.org/), [**Proton**](https://github.com/ValveSoftware/Proton), [**DXVK**](https://github.com/doitsujin/dxvk), [**Mesa**](https://mesa3d.org/), [**FEX-Emu**](https://github.com/FEX-Emu/FEX), [**box64**](https://github.com/ptitSeb/box64) and [**PulseAudio**](https://www.freedesktop.org/wiki/Software/PulseAudio/).

WoW Foreverywhere, GameNative and Winlator are GPL-3.0, and so is ForeverGo. Full details: [`THIRD_PARTY_NOTICES`](THIRD_PARTY_NOTICES).

## Not affiliated with Blizzard

ForeverGo is an unofficial community project. It is not affiliated with or endorsed by Blizzard Entertainment. World of Warcraft, Battle.net and the game art are trademarks or copyrights of Blizzard Entertainment, Inc. The app and this repository contain no game files; the game is downloaded from Blizzard's servers on your device.

## License

[GPL-3.0](LICENSE). Bundled runtime components carry their own licenses; see [`THIRD_PARTY_NOTICES`](THIRD_PARTY_NOTICES).

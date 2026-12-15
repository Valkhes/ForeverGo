<div align="center">

<img src=".github/readme/crest.svg" alt="ForeverGo crest" width="160">

# ForeverGo

**World of Warcraft: Forever with touch controls on Android.**

[![release](https://img.shields.io/github/v/release/racha/ForeverGo?label=release&color=b08850)](https://github.com/racha/ForeverGo/releases/latest) [![downloads](https://img.shields.io/github/downloads/racha/ForeverGo/total?label=downloads&color=1689b0)](https://github.com/racha/ForeverGo/releases) [![license](https://img.shields.io/github/license/racha/ForeverGo?label=license&color=555)](LICENSE) [![Discord](https://img.shields.io/discord/1581989614388772996?label=Discord&logo=discord&logoColor=white&color=5865F2)](https://discord.gg/dxD5qAEGK)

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

## Help test a device

[Phone checklist and report template](CONTRIBUTING.md) · [Website guide](https://racha.github.io/ForeverGo/testing.html) · [Brief for ChatGPT, Codex or Claude Code](https://raw.githubusercontent.com/racha/ForeverGo/main/DEVICE-AGENT.md)

Help us get ForeverGo running on more Android phones and tablets. Tell us where the game stops or which settings got you into the world. Already playing? [Compare two graphics drivers](CONTRIBUTING.md#compare-graphics-drivers) on the same route and share your FPS, heat and any glitches in [Discord](https://discord.gg/dxD5qAEGK). You can do it all on your phone.

## Community

Join the ForeverGo Discord for help, bug reports, testing and chat: [discord.gg](https://discord.gg/dxD5qAEGK)

Share feature suggestions and device compatibility reports there, too. For confirmed bugs, open a [GitHub issue](https://github.com/racha/ForeverGo/issues) with steps to reproduce the problem.

## Requirements

| | |
| :--- | :--- |
| **Chip** | Snapdragon with an Adreno 7xx or 8xx GPU. Other GPUs, such as [Arm Mali](MALI.md), Samsung Xclipse and PowerVR, are experimental and may not run the game |
| **Android** | Android 10 or newer, 64-bit |
| **Storage** | About 80 GB free for the game, plus about 4 GB for the app |
| **Account** | A Battle.net account with WoW Forever |

Tested on a Galaxy S26 Ultra. If you try another device, share your phone model and results in [Discord](https://discord.gg/dxD5qAEGK).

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
- [**Wine**](https://www.winehq.org/), [**Proton**](https://github.com/ValveSoftware/Proton), [**DXVK**](https://github.com/doitsujin/dxvk), [**Mesa**](https://mesa3d.org/), [**FEX-Emu**](https://github.com/FEX-Emu/FEX), [**box64**](https://github.com/ptitSeb/box64) and [**PulseAudio**](https://www.freedesktop.org/wiki/Software/PulseAudio/).

WoW Foreverywhere, GameNative and Winlator are GPL-3.0, and so is ForeverGo. Full details: [`THIRD_PARTY_NOTICES`](THIRD_PARTY_NOTICES).

## Not affiliated with Blizzard

ForeverGo is an unofficial community project. It is not affiliated with or endorsed by Blizzard Entertainment. World of Warcraft, Battle.net and the game art are trademarks or copyrights of Blizzard Entertainment, Inc. The app and this repository contain no game files; the game is downloaded from Blizzard's servers on your device.

## License

[GPL-3.0](LICENSE). Bundled runtime components carry their own licenses; see [`THIRD_PARTY_NOTICES`](THIRD_PARTY_NOTICES).

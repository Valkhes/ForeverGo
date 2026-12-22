# ForeverGo on Arm Mali and Immortalis

Support for these GPUs is experimental. The game may crash or show graphics errors.

## First run

1. In **Settings → Graphics → Driver**, leave the wrapper and driver on **Automatic**. Leave the resolution in **Settings → Graphics** on 720p. Automatic uses the GameNative wrapper with your phone's own driver.
2. Press **Play**.
3. If the game looks wrong or won't start, try the Standard wrapper. **Reset all** on the Driver page takes you back to Automatic.

Frame generation is in **Settings → Graphics** on these GPUs too, but it has only been tested on Snapdragon, so it might not work here. LSFG starts on the Native backend. **Legacy** can be picked in **Quick Menu → Frame gen**: tap the tune button, then **Advanced**, which shows while LSFG is making frames. It starts with the next launch; it runs inside the game and nobody has tried it on these GPUs yet. If the game then closes at the start, **Reset all** in **Settings → Graphics → Driver** puts LSFG back on Native, or turn off **Frame gen** in **Settings → Graphics**.

## PanVK

PanVK is an open-source driver for Mali that you can pick instead of your phone's own. **It can freeze or restart some phones**, so the app asks before turning it on. ForeverGo checks it when you press Play. If the check fails, that launch uses your phone's own driver.

It needs 64-bit Android 12 or newer and one of these GPUs:

| GPU family | Models |
| --- | --- |
| Mali Bifrost | G31, G51, G52, G71, G72, G76 |
| Mali Valhall | G57, G68, G77, G78 |
| Later Mali and Immortalis | G610, G710, G615, G715, G720, G925, G1-Ultra |

The app includes JimVulkan's unmodified [PanVK r10](https://github.com/JimVulkan/mali-panvk/releases/tag/v1.6.0).

## Report your results

Follow the [device testing checklist](CONTRIBUTING.md) or [give the full procedure to an AI assistant](https://raw.githubusercontent.com/racha/ForeverGo/main/DEVICE-AGENT.md). Include the driver reported by DXVK, even if it says unverified. If a test froze or restarted your phone, stop there and report the last step.

Post in the [ForeverGo Discord](https://discord.gg/CZVhmYg8qa) with your phone model, GPU, Android version, wrapper, driver and how far you got. Leave out account details, login codes and character names.

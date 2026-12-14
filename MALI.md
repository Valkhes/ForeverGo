# ForeverGo Alpha 2 on Arm Mali

**Experimental.** A supported GPU name makes a device eligible for the driver check. Actual gameplay still needs verification on physical phones. No root or manual driver download is required.

## Devices eligible for optional PanVK

Use a 64-bit ARM device running Android 12 (API 31) or later. ForeverGo matches the GPU reported by Android against the [PanVK r10 model list](https://github.com/JimVulkan/mali-panvk/releases/tag/v1.6.0). A phone brand or chipset family alone does not determine compatibility.

| GPU family | Models eligible for the bundled driver |
| --- | --- |
| Mali Bifrost | G31, G51, G52, G71, G72, G76 |
| Mali Valhall | G57, G68, G77, G78 |
| Later Mali and Immortalis | G610, G710, G615, G715, G720, G925, G1-Ultra |

On older Android versions or unlisted Mali models, the launcher warns before trying the system driver. These configurations are unsupported.

## Test a device

1. Open **ForeverGo Dev**. Check the detected GPU during setup. In **Settings → Graphics**, keep **Automatic** and 720p for the first run. Frame generation is off for Mali in this beta.
2. Press **Play**. Automatic uses the GameNative wrapper with the phone’s System driver. It skips the PanVK probe. Record the phone model, GPU and Android version.
3. Check character selection, enter the world, turn the camera and inspect terrain, character textures, text and icons. Check touch input and resume from the background. Exit the game normally, then launch it again.
4. To compare, leave the driver on System and switch the wrapper to Standard. Repeat the same route at the same resolution, then try a second launch to compare stutter. Reset the graphics choices to return to Automatic.
5. Report the furthest successful step and any visual errors. Omit account details, login codes, tokens and character names.

PanVK is optional and experimental. A graphics failure can restart the device. Only try it on eligible devices after saving progress. Both wrappers can be selected with PanVK. If the probe fails, the selected wrapper stays in use with System. Stop testing after a device restart.

For a PanVK run, inspect the **FGDEV-launch** PanVK probe result and the **FGDEV-wine** DXVK adapter name. A probe result beginning with `PanVK-` confirms that the separate process enumerated a Vulkan physical device with r10. Verify the adapter again in DXVK output to confirm what the game actually loaded. A passing probe cannot guarantee D3D11 compatibility, correct textures or stable gameplay.

## Integration

The app uses the [upstream v1.6.0 binary](https://github.com/JimVulkan/mali-panvk/releases/tag/v1.6.0) from revision `58f2c55`. The component fetcher checks the original ZIP against `tools/components.sha256`. The app checks the extracted library digest before use. The original package can also be selected through the driver importer.

The private `:panvk` service uses the existing native AdrenoTools loader. A failed install, failure to bind, process death, ten-second timeout or unexpected renderer selects System for that launch. The game uses the existing D3D11 and DXVK path. The Android display renderer keeps its system Vulkan driver. There are no new native renderer binaries or changes to the Turnip packages.

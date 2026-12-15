# PowerVR (Pixel 10/11) — Notes de tests et pistes d'optimisation

Suivi des benchmarks réalisés sur **Google Pixel 11 Pro XL** à partir de la branche [PR #4 (`powervr-pixel11-support`)](https://github.com/racha/ForeverGo/pull/4), afin de garder une trace propre de ce qui fonctionne, de ce qui régresse/plante, et des pistes encore à explorer **sans impacter les autres GPU** (Adreno, Mali, Xclipse).

---

## 1. Environnement de référence

- **Téléphone** : Google Pixel 11 Pro XL (`kodiak`, Tensor G6, 16 Go RAM, Android 17 / API 37)
- **GPU** : `PowerVR C-Series CXTP-48-1536 MC1` (`vendorID=0x1010`, `deviceID=0x70061042`, driver `0x00696bd0`, Vulkan `1.4.317`)
- **Fréquences GPU** (`/sys/class/devfreq/34f00000.gpu0/cur_freq`) : `150` à `1286 MHz` (throttle thermique typique vers `940 MHz` dès `thermal=1` / ~36–40 °C)
- **Client** : World of Warcraft Retail/Forever ARM64 (`1.60.1.71427`, D3D11), résolution fenêtre `1432x644` (720p adapté en 20:9)
- **Stack de base (PR #4)** :
  - `proton-11.0-90624-arm64ec` (`WINEESYNC=0`)
  - `dxvk-2.4.1-wow-aarch64-powervr1` (patch `tools/dxvk/powervr-bgra8-memcap.patch` : fallback UAV `BGRA8` → `RGBA8` + plafond VRAM `QueryVideoMemoryInfo`)
  - `wrapper-gamenative-20261212` + driver `System`, `resourceType=buffer`, `bcnEmulation=auto`, `maxDeviceMemory=2048`

### Capacités Vulkan notables relevées (`vkjson` + `[WRAPPER_DIAG]`)

- **BC1–BC5 natifs en hardware** (formats `131–142`, `optimalTilingFeatures = 0xd401`) ; seuls **BC6H/BC7** (`143–146`) sont émulés par `wrapper-gamenative` en **ASTC sur GPU** (`transcode=GPU`, `ASTC_LDR=1`, `BC1=6x6`, `ASTC=4x4`).
- **`VK_FORMAT_B8G8R8A8_UNORM` sans `STORAGE_IMAGE_BIT`** (`0xdd81`), alors que `VK_FORMAT_R8G8B8A8_UNORM` l'a (`0x8000dd83`) — d'où la nécessité du patch DXVK.
- Extensions modernes présentes : `VK_EXT_graphics_pipeline_library`, `VK_EXT_pipeline_creation_cache_control`, `VK_KHR_dynamic_rendering`, `VK_KHR_dynamic_rendering_local_read`, `VK_EXT_host_image_copy`, `VK_KHR_present_wait` / `present_wait2`, `VK_ANDROID_external_memory_android_hardware_buffer`.
- **Anomalie repérée dans `wrapper-gamenative-20261212`** : le chemin du cache de pipelines BCn est hardcodé à `/data/data/app.gamenative/files/imagefs/usr/cache/bcn_pipelines_*.bin`, donc `pipeline cache 0 bytes` sur ForeverGo (~2,5 s de recompilation des shaders BCn à chaque lancement).

---

## 2. Ce qui a déjà été testé

Scène de test : Auberge de la Croisée (*The Crossroads*), personnage immobile, mesures via `FGDEV-stats`, `DXVK_HUD=fps,frametimes,gpuload,compiler`, `top` et `/sys/class/devfreq/34f00000.gpu0/cur_freq`.

### A. Tweaks bas niveau (wrapper / DXVK / Wine)

| Test | Configuration testée | FPS | Frametime (min–max) | GPU / Temp | Verdict |
| --- | --- | --- | --- | --- | --- |
| **Baseline (PR #4)** | Defaults PR #4 (`resourceType=buffer`, `WINEESYNC=0`, `maxDeviceMemory=2048`), `Config.wtf` qualité 2 + `vsync=1` | **30,6 – 40,3** | **14,2 – 58,1 ms** | 81 % @ `1286 MHz`, 31,3 °C (`thermal=0`) | **Référence stable** |
| **Run 1** | `WRAPPER_DISABLE_PRESENT_WAIT=1`, `MESA_VK_ENABLE_SUBMIT_THREAD=1`, `WRAPPER_DMAHEAP_CACHED=1`, `DXVK_GPLASYNCCACHE=1`, `dxgi.syncInterval=0`, `dxvk.numCompilerThreads=2`, `d3d11.maxFrameLatency=2` | 28,1 – 41,3 | **5,8 – 93,3 ms** (pires pics) | 94 % @ `940 MHz`, 36,0 °C (`thermal=1`) | **Régression** (pacing dégradé + chauffe plus rapide) |
| **Run 2** | `WINEESYNC=1` (+ `relaxedBarriers`, `maxFrameLatency=1`, `DMAHEAP_CACHED=1`) | — | — | — | **Incompatible** (`ACCESS_VIOLATION` au démarrage avec Proton ARM64 sur Android 17) |
| **Run 2b** | `WRAPPER_DMAHEAP_CACHED=1`, `DXVK_GPLASYNCCACHE=1`, `d3d11.relaxedBarriers=True`, `d3d11.maxFrameLatency=1`, `dxvk.numCompilerThreads=2` | 25,7 – 30,9 | **6,6 – 118,0 ms** | 96 % @ `1190 MHz`, 38,9 °C (`thermal=1`) | **Régression** (confirme que le goulot est 100 % GPU et que `DMAHEAP_CACHED` / `maxFrameLatency=1` aggravent les pics) |
| **Run 3** | `-MESA_VK_WSI_PRESENT_MODE`, `WRAPPER_RESOURCE_TYPE=ahb`, `WRAPPER_ASTC_BLOCK=8x8`, `d3d11.relaxedBarriers=True` | — | — | — | **À PROSCRIRE** : `WRAPPER_RESOURCE_TYPE=ahb` provoque un blocage noyau du driver PowerVR / SurfaceFlinger (nécessite un hard-reboot 30 s Power). Toujours garder `resourceType=buffer`. |

### B. Réglages en jeu WoW (`Config.wtf`) sur Baseline PR #4

| Réglage WoW | FPS mesurés | Temp / État thermique | Observation |
| --- | --- | --- | --- |
| Qualité 2 (`shadowMode=2` 3 cascades, `reflectionMode=2`, `volumeFogLevel=1`, `farclip=3000`, `vsync=1`, Render Scale 100 %) | ~20 – 23 FPS à chaud (~31–40 à froid) | 39,3 °C (`thermal=1`, GPU `940 MHz`) | GPU saturé à ~95 % même en intérieur |
| Préréglage **Minimum** | **27 – 29 FPS** (+35 % à chaud) | 39,3 °C (`thermal=1`, GPU `940 MHz`) | RAM PSS réduite (`315 → 286 Mo`) |
| **Minimum + Render Scale 75 % + FSR 1.0 + VSync Off** | **36 – 39 FPS** en pic, **29–31 FPS** soutenus malgré charge USB | 40,5 °C (`thermal=1`, `headroom10s=0.91`, GPU `1190 MHz`) | Presque ×2 en FPS à chaud ; à retester téléphone froid et **débranché du câble USB** |

---

## 3. Ce qu'il reste à tester (par ordre de priorité)

Toutes les modifications retenues côté ForeverGo devront rester **strictement isolées à PowerVR** (ex. `gpu.isPowerVr`) afin de ne rien changer pour Adreno, Mali ou Xclipse.

### Priorité 1 — Tests rapides et sans risque (non isolés lors du Run 3)
1. **Supprimer `MESA_VK_WSI_PRESENT_MODE=mailbox` seul (sans `ahb`)**
   - ForeverGo retire déjà cette variable sur Mali car le driver propriétaire Android/SurfaceFlinger n'est pas Mesa/Turnip.
   - But : vérifier si le pacing natif FIFO supprime l'oscillation en dents de scie (`14 ms ↔ 58 ms`) observée sur la baseline.
2. **`WRAPPER_ASTC_BLOCK=8x8` seul (sans `ahb`)**
   - Divise par 4 l'empreinte mémoire / bande passante des textures BC7 émulées en ASTC, tout en gardant `resourceType=buffer`.
   - But : vérifier le gain FPS / chauffe et l'impact visuel sur les textures BC7.

### Priorité 2 — Plus gros potentiel de gain structurel
3. **Compiler et benchmarker DXVK 2.6.x ARM64 (au lieu de 2.4.1)**
   - Porter `tools/dxvk/powervr-bgra8-memcap.patch` sur DXVK `v2.6.x` et compiler `d3d11.dll` + `dxgi.dll` ARM64 via `llvm-mingw`.
   - But : profiter des améliorations DXVK post-2.4.1 sur les render passes TBDR, la gestion mémoire, `VK_EXT_graphics_pipeline_library` et l'overhead CPU.
   - Point à surveiller : vérifier le comportement avec `WRAPPER_DXVK_IMAGINATION_TILER` (`0` vs `1`), car `wrapper-gamenative` masque par défaut l'ID Imagination pour désactiver le mode tiler de DXVK 2.5+.

### Priorité 3 — Temps de chargement & cache disque (bénéfice multi-GPU)
4. **Fix en amont du chemin de cache BCn dans `GameNative/mesa`**
   - Faire respecter `WRAPPER_CACHE_PATH` (ou `XDG_CACHE_HOME`) pour `bcn_pipelines_*.bin` au lieu du chemin hardcodé `/data/data/app.gamenative/files/imagefs/usr/cache/`.
   - Gain attendu : ~2,5 s de moins au démarrage et persistance réelle du cache de pipelines BCn sur Mali, Xclipse et PowerVR.

### Priorité 4 — Stabilité en zones denses (capitales / raids)
5. **Tester `maxDeviceMemory = 3072` Mo (vs `2048` Mo) sur PowerVR 16 Go RAM**
   - Mesurer en zone peuplée (Orgrimmar / raid) si 3 Go réduit le streaming/rechargement de textures sans provoquer de kill LMK Android.

### Priorité 5 — Expérimental
6. **Évaluer `lsfg-vk` (Frame Generation) sur PowerVR**
   - Actuellement bloqué à Adreno (`allowsFrameGeneration = gpu.isAdreno`).
   - Idée : plafonner WoW à **30 FPS stables** (faible chauffe, ~33–35 °C) et interpoler vers **60 FPS** via `Lossless.dll` si `liblsfg-vk-layer.so` fonctionne sans artefact sur PowerVR.

---

## 4. Règles pour les prochains benchmarks

- **Ne jamais retester `WRAPPER_RESOURCE_TYPE=ahb`** (freeze noyau PowerVR) ni **`WINEESYNC=1`** (`ACCESS_VIOLATION`).
- **Mesurer à froid (< 34 °C) et idéalement débranché** (la charge USB ajoute ~3–5 °C et déclenche `thermal=1` rapidement).
- **Changer une seule variable à la fois** par rapport à la baseline PR #4.
- Relever systématiquement : FPS moyen (`FGDEV-stats`), frametime min/max (`DXVK_HUD`), `GPU%`, `cur_freq` (`/sys/class/devfreq/34f00000.gpu0/cur_freq`) et température batterie.

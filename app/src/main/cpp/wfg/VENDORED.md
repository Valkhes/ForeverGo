# WFG (WinNative/Winlator Frame Generator)

- Source: https://github.com/WinNative-Emu/WinNative, folder `app/src/main/cpp/wfg`
- Commit: `72d145bccff348f71b1c8baf90a180ccaa474464`
- Copyright 2026 qwertypower (DEVAR Entertainment LLC)
- License: MIT (`LICENSE`; every source and shader carries the SPDX line). The rest of WinNative is GPL-3.0 and none
  of it is here.
- Local changes: none to the files. Upstream's `CMakeLists.txt` is left out; `app/src/main/cpp/CMakeLists.txt` builds
  the source and compiles the shaders.

Its algorithms come from published work: Dense Inverse Search optical flow (Till Kroeger et al., OF_DIS) and
Farneback's optical flow, as in OpenCV (Apache-2.0). The `CREDITS.md` the sources name is WinNative's.

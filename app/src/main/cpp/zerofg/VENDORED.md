# ZeroFG

- Source: https://github.com/ZeroFGLabs/ZeroFG
- Version: 1.3.0, tag `v1.3.0`, commit `1e4b887c535d68d94051a9603026d04f60994e0b`
- Copyright 2026 hy300leosquizz and the ZeroFG contributors
- License: Apache-2.0 OR GPL-2.0-or-later. ForeverGo uses it under GPL-2.0-or-later.
- Local changes: one, in `src/df/df_context.cc`. A barrier in front of the fill of the cleanup buffer, marked
  `ForeverGo`: without it the fill can overtake the shaders that still read that buffer (found by Vulkan's
  synchronization validation). Everything else is as upstream has it.

Only the ReallyZero engine is here: its sources, the HUD layer `zerofg.cc` links against, their prebuilt SPIR-V and
the GLSL that SPIR-V comes from. The RC7 engine ("Zero"), the host integrations and the tools are left out.
`framegen/framegen_zerofg.cpp` has the one function RC7 would have provided, and it refuses.

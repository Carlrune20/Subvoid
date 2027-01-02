# Credits

This mod is GPL-3.0. It adapts open source code from the projects below.

## Rules for reusing code

1. Ask CJizzy before adapting code from any project that is not already in the table below.
2. Check the licence. MIT, BSD, Apache-2.0, LGPL-3.0 and GPL-3.0 code may be adapted. "All rights reserved" and PolyForm Shield code may not.
3. Copy code only. Textures, models and sounds need their own licence check.
4. Keep the original copyright notice at the top of each adapted file, with a link to the source file and commit.
5. Add the project to the table below in the same commit, and put its licence text in `licenses/`.

## Adapted code

| Project | Authors | Licence | Used for |
| --- | --- | --- | --- |
| [Create](https://github.com/Creators-of-Create/Create) | The Create Team / The Creators of Create | MIT (code only, assets are all rights reserved) | The welding tool is adapted from super glue, with the rules for which blocks move together. The idea of a rope pulley |

No code is taken from [OpenComputers](https://github.com/MightyPirates/OpenComputers) or [OpenComputers II](https://github.com/fnuecke/oc2). The idea of
computers built from parts, with joined screens and a keyboard, comes from them.

## Assets

CJizzy supplied the concept art, made with Gemini. The models and textures were made for this mod after it. The textures in `art/worn/` are cut from an
earlier set of those pictures.

The sounds in `assets/subvoid/sounds` come from these places:

| Sounds | Source |
| --- | --- |
| Plasma rifle, railgun, machine gun, rifle, SMG, marksman rifle, sniper, and part of the shotguns | Supplied by CJizzy, made with ElevenLabs, then edited. CJizzy has confirmed that for the plasma rifle and railgun, and not yet for the others |
| Pistol, revolver, part of the shotguns, reloading and clicks | Recordings that are free for any use (CC0), then edited |
| Near misses, ricochets, and the echo of shots in the open | Made from nothing with a script |
| Shots with a suppressor | Made from the sounds above |

## Libraries

| Project | Authors | Licence | Used for |
| --- | --- | --- | --- |
| [Veil](https://github.com/FoundryMC/Veil) | FoundryMC | LGPL-3.0 | Planned: lighting, shaders, post-processing |
| [LWJGL](https://www.lwjgl.org) | LWJGL contributors | BSD-3-Clause | Block editor window and rendering |
| [Dear ImGui](https://github.com/ocornut/imgui) | Omar Cornut | MIT | Block editor panels |
| [imgui-java](https://github.com/SpaiR/imgui-java) | Ilya "SpaiR" Prymshyts | MIT | Dear ImGui from Java |
| [JOML](https://github.com/JOML-CI/JOML) | JOML contributors | MIT | Block editor geometry |
| [Gson](https://github.com/google/gson) | Google | Apache-2.0 | Reading and writing site files |

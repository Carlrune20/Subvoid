# Subvoid

A sci-fi total conversion for Minecraft 1.21.1 on NeoForge.

| Module | Contents | May use Minecraft |
| --- | --- | --- |
| `api` | Shared Bus contracts, material profiles, wire grid, node ids | No |
| `sim` | Power and rotation solvers, shell interpreter, storage faults, mail routing | No |
| `blueprint` | Site project format, `.nbt` writer, validator | No |
| `editor` | 3D block editor, desktop and command line | No |
| `mod` | The NeoForge mod | Yes |
| `catalog` | The block list the editor reads, written by the in-game test run | |
| `sites` | Sites made in the block editor | |

Build with `./gradlew build`. Run the in-game tests with `./gradlew :mod:runGameTest`. See [CREDITS.md](CREDITS.md) for reused
code and [docs/assets.md](docs/assets.md) for the textures and models still to come.

[docs/terminals.md](docs/terminals.md) explains the shell that terminals and microcontrollers run.
[docs/moving-blocks.md](docs/moving-blocks.md) explains elevators and big doors, which are glued from ordinary blocks.

Open the block editor with `./gradlew :editor:run`. [docs/editor.md](docs/editor.md) explains how to use it.

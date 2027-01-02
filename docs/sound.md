# Sound

Everything in the world sounds like the place it is in. This needs no setup, and works for the sounds of Minecraft and of other mods too.

| Where | What you hear |
| --- | --- |
| In the open | No echo, except that shots roll away over the land |
| Between tall walls | A shorter and brighter echo of shots, and a little of the walls |
| In a room | An echo that fits its size and walls. Concrete rings, steel rings brighter and flutters, wool and rubber swallow it |
| Behind a wall | Dull and quiet. Thin glass lets more through than concrete |
| Around a corner or through an open door | A little dull, and from where the opening is |
| Far away | Less treble, and later than you see it |
| Under water | Only the low part |

## How it works

96 rays go out from the ear, 16 of them each tick, and bounce up to four times. They find out how far apart the walls are, what they are made of, and how much sky is above. The echo follows from
that with the same formula that is used for real rooms. More open sky means less echo, because nothing comes back from there.

Blocks of this mod use `absorb_low`, `absorb_mid`, `absorb_high`, `roughness` and `sound_loss` from `data/subvoid/data_maps/block/material.json`. Blocks without an entry
are judged by how they sound under someone's feet. That list is at the top of `Acoustics.java`.

The ways around corners come from the same rays, so a small hole far away can be missed for a moment. Blocks on a moving elevator do not stop sound yet.

## Options

In the list of mods, Subvoid, "Your sound": echoes on or off, how strong they are, and whether walls muffle sound. Computers without sound effects play everything plainly.

## Replacing sounds

A resource pack with the same file names replaces the recordings, for example `assets/subvoid/sounds/gun/pulse_1.ogg`. The echo of shots in the open is in `sounds/tail`, in stereo.

## Testing

`./gradlew :mod:runShowcase -Pviews=sound-` visits nine places and shoots in each. With OpenAL Soft's wave output it writes what the game plays to a file, as `SoundRooms.java` says.

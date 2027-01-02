# High-voltage lines

All sites of a [group](groups.md) hang on one power grid. Its one or two [power plants](places.md) feed it, pylons carry it over the land, and beside every site a fenced power station takes it down.
Everything is built from single blocks that players can break, use and build with.

- While a cable leads from a site to a plant that works, the batteries of the site stay full.
- Cut all cables to a site, break its transformer, or stop every plant of the group, and the site lives on its batteries, which now run out four times as fast. Then its lights go out.
- Hang the cables again, and it comes back. What people change stays, also when nobody is near.

Ruins, tents and tunnels are on no grid.

## Blocks

| Block | What it does |
| --- | --- |
| Steel strut | A thick bar that reaches to every other strut around it, also over edges and corners. Lights and insulators on it are held too |
| Steel brace | A thinner bar that runs the way you look. Put a second one in the same place for a cross |
| Glass, ceramic and cream insulator | Sit on any side of something and fall without it. They can hang under each other |
| High-voltage clamp | Sits on an insulator and holds the cables |
| Grid transformer | Joins ordinary wires to the clamps above it, up to 2 blocks to the side and 5 up. Up to 40,000 W |
| Transformer tank, cooling fins, footing, chain-link fence, marker lights | For looks. The lights glow in amber, green and red |

**High-voltage cable** hangs between two clamps that are up to 80 blocks apart: click one and then the other. Sneak and click a clamp to take its cables down. Explosions cut it, and it falls when the clamp does.
**Heavy power wire** is laid like any [wire](wires.md) and carries 40,000 W instead of 2,000, for the way from a dynamo to a transformer.

To join your own base, build a transformer with an insulator and a clamp on it, and hang a cable from that clamp to one of a pylon. The transformer gives what your wires need and takes what is left over on them.

## Where the lines go

`Power.java` plans them for a whole group at once, from the plan of its sites in `Atlas.java` and without any land. Each site gets a power station (`Yard.java`) on the flattest side, and a large pylon beside it. The shortest set of lines
that joins all sites follows, with a pylon about every 60 blocks. Lines go around sites. Legs are longer where a cable would come too close to the ground. `Pylon.java` has the two shapes:
the portal with three cables, and the tall one with two arms and four. `PowerFeature.java` builds what is in a chunk after its trees have grown, and cuts branches away from the cables.

Cables are in no block. Each chunk has all that cross it (`Lines.java`), and the game draws them as one curve. The far land leaves pylons out, because one of its cells is bigger than a bar.

`Grid.java` decides who has power. Sites and plants that nobody is near count with 2,000 W that they use and 70,000 W that they make. When someone is at a plant, what its transformers really send out counts after
two minutes, and a plant that sends nothing when they leave stays off.

Tests: `./gradlew :mod:runGameTest -Ptests=mod.places.PowerTests`. Pictures: `./gradlew :mod:runShowcase "-Pviews=land:pylon@-26,24,8,-140,-8,low_sun,3000;yard@-16,18,10,-140,18,low_sun,3000" -Pshots=/tmp/shots`.

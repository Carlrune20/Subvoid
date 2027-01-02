# Wires

Power wires come in eight colors, which only differ in looks. Data wires connect computers, switches and machines.

- **Place a wire**: click a machine, then another one. A green outline shows the way the wire will take.
- **Bend it**: click surfaces on the way. Sneak and click to take back the last bend.
- **Let it hang**: click the air. The next part then hangs in the air, for up to 16 blocks, until you click the air again. A wire also hangs
  by itself if no surface leads to where you click.
- **Give up**: hit anything while the wire is unfinished.
- **Remove a wire**: hold any spool and look at the wire. It lights up red. Hit it. Sneak and click a machine to remove all wires on
  that port.

Lights, switches, breakers, sensors, antennas, call panels and microcontrollers have no plugs that you can see. Their ports are on the side that faces you
when you put them down, or at the edge closest to you if they are flat. A wrench moves the ports to the side that you click, and their wires follow. Only
the data port of a breaker moves. [docs/lights.md](lights.md#where-the-wires-end) says more. Other machines have their ports in fixed places.

A hanging wire stops anyone who walks into it. Duck under it, step over a low one, or walk along it. It breaks under someone who falls more
than a block and a half onto it, and does not slow them down. Then both ends stay on their machines, and you can connect them again. If a
block gets in its way it hangs tighter, and if one end loses its surface it hangs on from the next place that holds it.

The rest of a wire lies on surfaces. When a block is placed on a wire, or the block behind it goes away, the wire finds a new way within 6 blocks. It
is cut only if there is none, or if its end is buried. A wire that carries more than 2,000 W burns through. Heavy power
wire takes 40,000 W, and [high-voltage cable](high-voltage.md) goes from one site to the next.

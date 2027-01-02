# Guards

The Guard item in the Weapons tab puts down one armed guard. Sneak while you do it to get a squad of four with a leader. In the world they keep the
[warehouses](warehouses.md) and the other [places](places.md).

## What they are

| Guard | Armor | Guns |
| --- | --- | --- |
| Rifleman, half of them | Rifleman | CS-CR3, KD-AR14 or CS-AR20 |
| Signals | Comms | CS-CR3 or KD-AR14 |
| Marksman | Vanguard | KD-BR7, KD-DM11 or KD-AR14, often with a scope |
| Breacher | Breach | CS-AR20, KD-AR14 or the pump shotgun |

Their visors are green, like a uniform. A leader has a red one, and about one guard in twenty has another color. Some wear the helmet of another set.
They have 100 health like players, and their armor counts like that of anyone else.

Each has a name and a [rank](groups.md#ranks), which stand over their heads. Those who come with a place are from the list of its people, so the same names are in the mail there. Who is dead writes no more.

## What they do

* **Patrol.** They walk around the place where they were put, or along a route. They stop, look around, and write into computers.
* **Notice.** They see up to 40 blocks ahead of them, and to the sides, but not behind them. Darkness, distance, cover, standing still, crouching and
  lying down all help you. They hear running steps through walls, and shots up to 64 blocks away, or 14 with a suppressor.
  Someone who is not sure goes to look.
* **Fight.** They run to something that stops bullets, duck behind it or stand at its corner, come out to shoot in bursts, and hide again to reload. Behind something low they kneel,
  with the top of the helmet just over a wall of one block. Close to a wall they turn the gun up, so that nothing of them sticks through.
  After a while, or when someone comes around the corner, they change their place. The first shots mostly miss. Distance, fear, your speed and their own
  wounds make their aim worse.
* **Search.** When they lose you they shoot at where you were, then spread out and look for you, and go back in the end.

## The squad

Guards know only what they saw and what someone near them called out. What they say stands over their heads in green, and in the chat of everyone who is close
enough to hear it: 40 blocks for shouts, and 14 for talk. They have no voices yet.

The leader aims better, reacts faster, and sends others around you or tells them to keep your head down. When the leader dies, those who notice panic for about ten
seconds: some run away, all of them aim worse, stay behind cover and forget to tell each other things. Until another leader is near, nobody gives orders.

## What they use

They open doors, shut the steel doors of shipping containers behind them, press the buttons and levers of iron doors, and work the [switches](wires.md) of sliding doors when something blocks their way. In the dark they look for the switch of a
[light](lights.md), and they reset breakers that have tripped. On a patrol they write into the log of a [computer](terminals.md) where someone is logged in. When a fight starts, the signals guard runs to
one and starts the program `alarm`. Write a script of that name into `/usr/bin` to decide what it does. Without one, it is only a line in the log.

They step over hanging wires, which stop everyone else. Their bullets break lights and screens like yours do.

## For builders

`/summon subvoid:guard ~ ~ ~ {Leader:1b}` makes a leader. These can also be set:

| Tag | What it is |
| --- | --- |
| `Leader` | Whether it leads |
| `Faction` | Guards of different factions fight each other. It is `guards` if nothing else is chosen |
| `Alias` | The name |
| `Rank` | Such as `VECTOR` or `UNIT` |
| `Site`, `Member` | The place it belongs to, and its number in the list there |
| `Home` | Where it walks around, such as `[I;10,64,10]` |
| `Route` | Places that it walks to one after the other, such as `[[I;10,64,10],[I;20,64,10]]` |

The color of a visor is the component `subvoid:visor` on each piece of armor, as one number: `/give @s subvoid:rifleman_helmet[subvoid:visor=16721436]`.
Other factions can use the same armor in another color.

`Guard.post` puts one down while the world is being made. Guards from it who are near each other are a squad, and lead only if they are told to.

How they notice, aim and panic is in `sim/src/main/java/subvoid/sim/guard`, and what they decide in `mod/src/main/java/subvoid/mod/guard`.

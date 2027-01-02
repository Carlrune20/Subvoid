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
* **No shots at walls.** They shoot only when the bullet gets to you, or within two blocks of where you went out of sight. They look through windows, and shoot through glass
  that a bullet breaks, but not at armored glass.
* **Search.** When they lose you they shoot at where you were. Then the leader gathers everyone near, out of your sight, and they go in together. One stays behind and keeps your head down.
  Without a leader, whoever is first does that. They spread out and look for you, and go back in the end.
* **No death funnel.** Everyone remembers for about a minute and a half where people were hit, and tells the others. They take a way around such a place, even a much longer one. If there is none, they
  stop, stay out of the doorway, and wait for you to come. They try again when it is no longer as fresh, or after a minute if they are four or more. Nobody takes cover in a doorway.
* **Cover each other.** Before they change their place, they wait for someone to shoot at you. When you reload in sight of them, they call it out and come closer.

## The squad

Guards know only what they saw and what someone near them called out. What they say stands over their heads in green, and in the chat of everyone who is close
enough to hear it: 40 blocks for shouts, and 14 for talk. They have no voices yet.

The leader aims better, reacts faster, and sends others around you or tells them to keep your head down. When the leader dies, those who notice panic for about ten
seconds: some run away, all of them aim worse, stay behind cover and forget to tell each other things. Until another leader is near, nobody gives orders.

Leaders, signals guards and whoever is at the desk have a radio, which reaches everyone at the same site. When someone with a radio reports you, up to four guards who are close come to that person,
and the others stay at their posts and watch. Kill those with radios first, and nobody else hears of you, unless someone runs to a computer. You hear a radio within 10 blocks of anyone who has one.
The report also goes to the other sites of their group by mail, once in five minutes. Nobody comes from there.

## The one at the desk

Where at least three guards are, one of them who is posted near a computer works there. They sit down if there is a seat in front of the screen. They know only what the radio tells them:

- They open and shut doors when a leader asks. A squad that waits before a deadly doorway asks for its door to be shut, and for it to be opened when they go in.
- When you are reported, they shut an open blast door behind you, if none of their own people are there, and start the program `alarm` if their computer has one. Afterwards they open it again.
- They write all of that into the log of the computer.

They can do nothing when they are dead, see you themselves, or their computer has no power. The door needs its own power too, but no wire to the desk.

## What they use

They go through sliding doors and blast doors. They turn the switch on their side, and shut the door behind them on a patrol. Now and then a patrol takes an [elevator](moving-blocks.md) to another floor, and comes back later.


They open doors, shut the steel doors of shipping containers behind them, press the buttons and levers of iron doors, and work the [switches](wires.md) of sliding doors when something blocks their way. In the dark they look for the switch of a
[light](lights.md), and they reset breakers that have tripped. On a patrol they write into the log of a [computer](terminals.md) where someone is logged in. When a fight starts, the one at the desk
starts the program `alarm`, or the signals guard runs to a computer if nobody is at a desk. Write a script of that name into `/usr/bin` to decide what it does. Without one, it is only a line in the log.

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

# Groups

The soldiers of the world belong to a faction, which has no name yet. It is divided into groups, and each group has about a dozen [places](places.md), one or two power plants and a chain of command. Everything here follows from
the seed of the world, so it is the same whenever someone looks.

## Names

| What | Example | Where it comes from |
| --- | --- | --- |
| Sector | `Delta79`, `BN0153` | The land is divided into sectors about 1,500 blocks wide |
| Area | `Delta79-Des`, `BN0153-Mnts` | A sector and the kind of land in it: `Des` and `Rok` are deserts, `Mnts` peaks, `Hlnd` highlands, `Frst` forest, `Stp` steppe, `Scr` scrub, `Shr` shore |
| Group | `Ares-Delta79` | The sector where most of its strongest sites are |
| Site | `Base Palisade-23` | On networks it is `palisade-23` |
| Soldier | `Thyr47ron`, `Цианид` | Nobody in a group has the name of someone else |

## Ranks

| Rank | Code | Who |
| --- | --- | --- |
| Prime | P6 | Commands a group, from its head site |
| Arbiter | A5 | Three at the head site, for security, supply and signals |
| Warden | W4 | Answers for a site |
| Vector | V3 | Leads a squad |
| Operator | O2 | Has a duty, such as signals or systems |
| Unit | U1 | Stands guard |

The code is in `sim/src/main/java/subvoid/sim/faction`.

## Mail

Everyone in a group writes to the others: orders, security and mission briefings, requests for supplies, status reports, letters, and stories that go on for several days between the same people. All of it follows
from the group and the time, so a place has a past when someone first comes there, and nothing has to run where nobody is. Days are counted in cycles, and the first day of the world is cycle 7301.

The texts are in `sim/src/main/resources/subvoid/mail`:

| File | What it has |
| --- | --- |
| `arcs.txt` | Stories. Two begin each day |
| `singles.txt` | Mails that stand alone, two for each site and day |
| `notices.txt` | Mails to the whole group, one each day |
| `status.txt` | What each site reports to its head site once a day |
| `alarm.txt` | What goes around after an attack |
| `logs.txt` | Lines for logs and papers, for each kind of room |

A script looks like this:

```
= coolant
site p plant
site h head
cast a systems p
cast b command h
- 0 a>b | Loop {loop=2-6}: pressure is low
Loop {loop} has lost pressure since {t}. [I have checked it twice.|Nobody has checked it.]
- 2h-5h b>a | Re: Loop {loop}
Keep it running.
```

`site` chooses a site by its kind (`plant`, `station|warehouse`), or `head` or `any`, and `cast` someone there with a duty: `command`, `security`, `signals`, `systems`, `supply`, `research`, `medical` or `provision`. Each
mail has the time since the last one, who writes to whom, and a subject. `@p` is everyone at a site and `@*` the whole group.

In texts, `[one|two]` is one of both, `{3-9}` a number, `{x=3-9}` a number that `{x}` repeats later, `{t}` a time before now, `{later}` one after it, and `{h4}` four random digits. `{a}` is the name of someone, and `{p}` that of a site.
Tests try all of them: `./gradlew :sim:test --tests '*faction*'`.

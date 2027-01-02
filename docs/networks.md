# Networks

Machines on the same data wires hear each other and go by their names. That is enough for one house. For more than about a hundred
machines, for several houses, or to keep people out of some rooms, split the wires into networks and join those with routers.

## Your first router

A router has a power port and four data ports, 1 to 4 from left to right as you stand behind it. Each port is a network of its own.

1. Connect the router to power, and each network to one of its ports.
2. Wait a moment. Every computer gets an address by itself. Type `ip` on one to see it.
3. Type `networks` for a list of all networks, and `scan` for everyone on yours.

A router is a computer without a screen. It says who it is on every port, so find its name with `ping` and log in with `ssh router-4821`. Its networks are in
`/etc/network`, and it reads that file again as soon as you save it:

```
place home
1 10.37.17.1/24 offices
2 10.37.18.1/24 lab
3 - upstairs
```

Each line has a port, the address of the router there and a name for the network. A port with `-` only leads to other routers. `place` is the name that
other places know yours by. You only need one when there is a [dish](#between-places).

## Names and addresses

An address has four numbers, as in `10.37.17.20`. The part after the slash says how many of its bits belong to the network. With `/24` that is the first three
numbers, which leaves room for 254 computers.

| To reach | Type |
| --- | --- |
| Someone on your own network | `ssh gate` |
| Someone on another network of your place | `ssh gate.lab` |
| Someone in another place | `ssh gate.lab.home` |
| An address | `ssh 10.37.18.20` |

That works for `ssh`, `scp`, `ping`, `mail`, `fetch` and `trace`. `trace gate.lab` lists the routers on the way.

Routers give out addresses from 100 to 199. To choose one yourself, type `ip set 10.37.17.20/24` with a number below 100, and `ip auto` to give it back. The same
address is in `/etc/ip`. Who has which one is in `/etc/leases` on the router.

Everything in `/dev`, such as lamps and doors, stays on its own network. To switch something on another one, go through a computer there:
`ssh gate.lab "echo 1 > /dev/lamp0"`.

## More than one router

Connect two routers with a wire. They tell each other what they reach, and everyone finds everyone after a few seconds. They can be up to eight routers apart. Give each
network its own first three numbers. New routers do that by themselves.

## Rules

`/etc/firewall` on a router says who may talk to whom across it. The first line that fits counts, and what no line is about goes through.

```
allow 10.37.17.20 lab ssh
deny all lab ssh
deny lab all
```

Each line has `allow` or `deny`, where it comes from, where it goes, and what it is about: `ssh`, `ping`, `mail` or `all`. Without the last word it is about everything.
From and to can be `all`, an address, a subnet or the name of one of its own networks. Answers always come back. `mail` is also about shared files. What it refused is in the `log` of the router.
Computers on the same network never ask the router, so a rule cannot keep them apart.

## Wireless

An access point puts everyone within 32 blocks on the network that it is wired to. They need a radio card, and the shorter of the two ranges counts. Give it a name and a key from any computer on its
wires:

```
echo "LAB-3 secret" > /dev/access_point0
```

Then type `wifi` on the other computer for a list, and `wifi join LAB-3 secret`. `wifi leave` goes back to the radio channel. A computer with a data wire uses the wire. Without a
key everyone gets in. Jammers and pulses stop it.

## Between places

A dish links the router that it is wired to with those of other places, as far as 1,024 blocks. It needs 100 W and open sky. Leave one port of the router for it, and
connect nothing else there, because only what routers say goes through a dish. Give your place a name in `/etc/network`.

`networks` shows what yours reaches.

A dish only talks to others on the same network. Yours starts without one, like all dishes that nobody named, and those form a network together. To join another, give the dish its name from the router
that it is wired to, and `-` to leave it:

```
ssh router-4821 "echo Ares-Delta79 > /dev/dish0"
```

Dishes pass on what they hear on their network, so a chain of them goes much further than 1,024 blocks.

Every [group](groups.md) has a network with its own name, and each of its sites has a dish on a roof. Whoever finds out the name, for example from a letter, can listen in, fetch what its computers share
and write to people there.

## Mail and shared files

| To do this | Type |
| --- | --- |
| Write to the owner of a computer | `mail gate.lab "Meet me at the gate"` |
| Write to one of its users | `mail anna@gate.lab "Bring a lamp"` |
| Read yours | `mail`, then `cat ~/mail/001` |
| See what a computer shares | `fetch gate.lab` |
| Copy some of it | `fetch gate.lab map` |

Everything in `/share` is for everyone, without a password.

Both work with places where nobody is. Mail waits until someone goes there and the computer runs again, and files are as they were the last time. You cannot log in to a
computer there, because it stands still.

## Large networks

A wire carries 256 bytes a tick. Machines take turns to report, so 120 of them fit on one network. With 200, one report in five gets lost.

## In the block editor

| Block | Setting | What it does |
| --- | --- | --- |
| Any computer | `name`, `/etc/ip` | Its name, and its address if it should have a fixed one |
| Router | `name`, `/etc/network`, `/etc/firewall` | As above |
| Access point | `name`, `network`, `key` | What `/dev` calls it, and the name and key of its network |
| Dish | `name`, `network` | What `/dev` calls it, and the network that it is on |

In [buildings that the world makes](places.md), settings can say `{place}`, `{region}`, `{level}` and `{below}`: a name that no other place of its group has, the second number of all addresses there, the level that the
machine is on, and the one under it.

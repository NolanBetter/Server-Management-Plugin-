# ServerManagement

A Paper 26.2 plugin that keeps the dangerous stuff to the owner, with one menu to change who can do what. Friends can also make their own worlds with `/worlds`.

![The rules page of the menu](docs/menu.png)

## What it controls

Each one is set to **Only You** or **Everyone**, and you can allow or block single players on top of that.

| Rule | Id for commands | Covers |
| --- | --- | --- |
| TNT | `tnt` | Placing, lighting, dispensing and spawning TNT, TNT minecarts, TNT in sulfur cubes |
| Command Blocks | `commandblocks` | Placing, opening, breaking and running command blocks, structure blocks and jigsaws |
| Attributes | `attributes` | `/attribute`, `/data`, items with boosted stats |
| OP Items | `opitems` | Sharpness 255, unbreakable, custom potion effects and other hacked items |
| Spawn Mobs | `mobs` | `/summon`, spawners placed by ops or in creative |
| Spawn Eggs | `eggs` | Having or using any spawn egg |
| Ban & Kick | `bankick` | `/ban`, `/kick`, `/pardon` and the versions from other plugins |
| Give OP | `op` | `/op`, `/deop`, LuckPerms commands |
| Server Control | `server` | `/stop`, `/reload`, `/whitelist`, `/sudo`, plugin managers |

Commands hidden inside `/execute` are caught too. If someone still gets op some other way, it is removed within a second.

## Install

1. Put [ServerManagement.jar](https://github.com/NolanBetter/Server-Management-Plugin-/releases/latest/download/ServerManagement.jar) in the `plugins` folder and restart.
2. Join as the owner and type `/sm`.

The owner is `Funnyfam14`. Change that from console with `sm owner add <name>` and `sm owner remove <name>`.

Optional plugins it works with:

- [Multiverse-Core](https://modrinth.com/plugin/multiverse-core) 5.9 or newer, for `/worlds`.
- [Geyser and Floodgate](https://geysermc.org), for Bedrock players. See [Bedrock players](#bedrock-players).

Good to know:

- Players who already had op keep it until you take it away, in the menu under Players > OP or with `sm deop <player>`.
- Command blocks and dispensers belong to whoever last placed or opened them. Ones from before the plugin don't run until the owner opens them once.
- TNT that was already in the world, or that comes from world generation, doesn't go off by redstone while TNT is on Only You.
- On a cracked (offline mode) server anyone can join with the owner's name. Use online mode or a login plugin.

## The menu

`/sm` opens it, and only the owner can. Move the mouse and click. Esc goes back a page, and closes the menu on the first page. E, Shift or taking damage closes it from anywhere.

Fight Bots and other fake players aren't counted as online. TNT carts from Fight Bots are blocked like everybody else's, unless you turn on Settings > Fight Bots Use TNT.

## Worlds

![The worlds menu](docs/worlds.png)

`/worlds` is for everybody. It shows the Overworld, Nether and End first, then every other world with a photo of its spawn. Click Join to go there.

Friends can make their own worlds with a name, a seed and a type (normal, flat, empty, amplified, large biomes, Nether or End). For each world its creator chooses:

- who can join: everyone, invited players or nobody else
- what visitors can do: **Look** (walk around), **Build**, or **Everything** (also TNT and spawning mobs)
- the game mode people get when they join, difficulty, time, weather, PvP, mobs and keeping items on death
- whether it has its own Nether and End
- single players: invite them, give them another role, or ban them from the world

In their own world friends can use TNT, spawn eggs and `/summon`. All other rules, such as command blocks and hacked items, stay the same everywhere. Spawn eggs are taken away when they come back.

The owner can join and manage every world under `/sm` > Worlds, and choose there whether friends can make worlds, how many each, and how big they are.

Good to know:

- Items are shared between all worlds. Things from a creative world can be brought home.
- Whoever leaves the server in another world starts at the main spawn next time.
- Friends' worlds are unloaded after 5 empty minutes and load again when somebody joins.

## Bedrock players

They are in the online, OP, whitelist and banned lists with the prefix from Floodgate's config, such as `Bedrock-`. You can also add them by name before they ever joined, like `sm whitelist add Bedrock-Steve`.

The floating menu doesn't show on Bedrock, so `/worlds` opens as Bedrock's own kind of menu there, without photos.

Floodgate cuts names to 16 letters including the prefix. With `Bedrock-` only the first 8 letters of a gamertag are left, so two long gamertags can look the same. A shorter prefix helps.

## Console commands

These work from the server console, a hosting panel or RCON. In game they need a `/` and only work for the owner.

```
sm status                                     show every rule
sm rule <id> owner|everyone                   who can use it
sm allow|block|reset <player> <id|all>        one player
sm protection on|off                          turn all rules on or off
sm list online|banned|whitelist|ops|exceptions
sm player <player>                            everything about one player
sm kick <player> [reason]
sm ban <player> [time] [reason]               sm ban Bob 7d griefing
sm unban <player or ip>
sm op|deop <player>
sm whitelist on|off
sm whitelist add|remove <player>
sm world list                                 every world and who made it
sm world access <world> everyone|invited|nobody
sm world give <world> <player>                change who manages it
sm world delete <world> confirm               gone forever
sm log [lines]                                what was blocked or changed
sm update                                     get the newest version now
sm reload                                     read config.yml again
sm owner list|add|remove [name]               console only
```

World names with spaces need quotes: `sm world give "Big Hills" Bob`.

Everybody can use `/worlds`, `/worlds list` and `/worlds join <world>`.

## Updates

The server checks this repository every 30 minutes, downloads a new version when there is one, checks it against its SHA-256, and switches to it at the next restart. You never have to replace the jar.

**Restart When Empty** (in the menu under Settings) restarts the server for an update once no real player has been online for a minute. A plugin can only switch the server off, so your host has to switch it on again. The first time, the menu does a test restart while you're there. If the server doesn't come back by itself, the setting stays off.

To publish an update, change the code, raise `version` in `gradle.properties` and push to `main`. GitHub builds it, runs the tests and publishes the release.

Anyone who can push to this repository can change what runs on the server, so be careful who you add as a collaborator.

## Building it yourself

Needs Java 25. Run `./gradlew build` and take `build/libs/ServerManagement.jar`.

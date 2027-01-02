# ServerManagement

A Paper 26.4.1 plugin that keeps the dangerous stuff to the owner, and gives every friend worlds of their own that work like little servers inside the server. No Velocity or Multiverse needed.

- `/admin` (or `/sm`): the owner's menu, to choose who can do what.
- `/menu`: the home page for everybody. It opens by itself when somebody joins.
- `/worlds` (or `/world`): the worlds part of that menu.

![The rules page of the menu](docs/menu.png)

## What it controls

Each one is set to **Only You** or **Everyone**, and you can allow or block single players on top of that.

| Rule | Id for commands | Covers |
| --- | --- | --- |
| TNT | `tnt` | Placing, lighting, dispensing and spawning TNT, TNT minecarts, TNT in sulfur cubes, items that act like TNT in a dispenser |
| Command Blocks | `commandblocks` | Placing, opening, breaking and running command blocks, structure blocks and jigsaws, and signs that run commands |
| Attributes | `attributes` | `/attribute`, `/data`, items with boosted stats |
| OP Items | `opitems` | Sharpness 255, unbreakable, custom potion effects and other hacked items |
| Spawn Mobs | `mobs` | `/summon`, spawners placed by ops or in creative |
| Spawn Eggs | `eggs` | Having or using any spawn egg |
| Ban & Kick | `bankick` | `/ban`, `/kick`, `/pardon` and the versions from other plugins |
| Give OP | `op` | `/op`, `/deop`, LuckPerms commands |
| Server Control | `server` | `/stop`, `/reload`, `/whitelist`, `/forceload`, plugin managers, and `/gamerule`, `/difficulty` and `/worldborder` in the main worlds |

Commands hidden inside `/execute` are caught too. If someone still gets op some other way, it is removed within a second.

## Install

1. Put [ServerManagement.jar](https://github.com/NolanBetter/Server-Management-Plugin-/releases/latest/download/ServerManagement.jar) in the `plugins` folder and restart.
2. Join as the owner and type `/admin`.

The owner is `Funnyfam14`. Change that from console with `sm owner add <name>` and `sm owner remove <name>`.

Coming from Multiverse-Core? Leave its folder where it is for the first start. The worlds in it are taken over with their name, spawn and settings, and Multiverse is turned off. After that you can delete its jar.

It also works with [Geyser and Floodgate](https://geysermc.org), see [Bedrock players](#bedrock-players), and with Eaglercraft, see [Browser players](#browser-players).

Good to know:

- Players who already had op keep it until you take it away, in the menu under Players > OP or with `sm deop <player>`.
- Command blocks and dispensers belong to whoever last placed or opened them. Ones from before the plugin don't run until the owner opens them once.
- TNT that was already in the world, or that comes from world generation, doesn't go off by redstone while TNT is on Only You.
- When the owner clicks a sign that runs a command, it first shows the command. A second click runs it.
- On a cracked (offline mode) server anyone can join with the owner's name. Use online mode or a login plugin.

## The menu

![The home page](docs/home.png)

The home page shows everybody's last played worlds, your news, their stats, who is online and where, and which worlds are popular right now. Write the news in `/admin` > Settings or with `sm news <text>`.

Move the mouse and click. Esc goes back a page, and closes the menu on the first page. E, Shift or taking damage closes it from anywhere.

Fight Bots and other fake players aren't counted as online and aren't on the Tab list. TNT carts from Fight Bots are blocked like everybody else's, unless you turn on Settings > Fight Bots Use TNT.

## Worlds

![The worlds menu](docs/worlds.png)

Everybody can make up to 5 worlds with a name, a seed and a type (normal, flat, empty, amplified, large biomes, Nether or End). Each one has its own Nether and End, game rules, time and weather. Its creator chooses:

- **who can join**: everyone, invited players or nobody else, and how many at once
- **what visitors can do**: Look (walk around), Build, or Everything (also TNT and spawning mobs)
- **ops**: a second manager who can use commands, change settings, and invite, kick and ban players there. Only the creator can pick ops and copy, reset or delete the world.
- **cheats**: lets the creator and ops use commands like `/give`, `/time`, `/gamerule`, `/summon` and `/tp`. On for new creative worlds and off for survival ones, like in singleplayer. Commands never reach out of the world: `/kill @e` only looks in there, and players in other worlds can't be named.
- **own inventory**: items, ender chest, XP, health and hunger are separate from the main world. It starts empty, and OP items and boosted attributes are only allowed with this on. Everything is put away when somebody leaves and given back when they return.
- **chat**: shared with all worlds or only for this one
- every game rule, game mode, difficulty, time, weather, PvP and more

Coming back to a world puts people where they were, in the game mode they had. The main Overworld is different: it always starts at its spawn in survival, also when joining the server.

**Game mode.** Everybody can switch with F3 + F4 or `/gamemode` in the main worlds. In a friend's world the creator and ops can if it is creative or has cheats on, and they can open it to everyone.

**Teleporting.** `/tp` and the spectator hotbar only work between players in the same world. When the owner teleports to somebody in another world, he arrives as a spectator, and that visit isn't remembered.

The owner can join and manage every world under `/admin` > Worlds, and choose there whether friends can make worlds, how many each, and how big they are.

Good to know:

- Without own inventory a world shares items with the main world, so things from a creative world can be brought home.
- Potion effects and beds are always separate per world, and changes from `/attribute` are undone when somebody leaves.
- Friends' worlds are unloaded after 2 empty minutes and load again when somebody joins. Worlds with bots in them stay awake, and are loaded at the start so the bots come back to them.
- Some game rules have a highest value in friends' worlds, such as 100 for `random_tick_speed`, because all worlds share one server.

## Lag protection

So nobody can crash the server with a pile of armor stands. Everything is under `/admin` > Lag or `sm lag`, and it counts for everybody, the owner too.

**Limits.** Only so many of each can be in one place. More can't be placed, summoned or dispensed.

| | In one chunk | In one world |
| --- | --- | --- |
| Armor stands | 30 | 300 |
| Minecarts | 20 | 150 |
| Boats | 20 | 150 |
| Mobs | 100 | 800 |
| Item frames and paintings | 256 | 3000 |
| Falling blocks | 200 | 800 |
| Dropped items (the oldest go) | 300 | 3000 |
| Arrows and such (the oldest go) | 200 | 1000 |

That is Normal. Strict is half of it, High is three times as much, and Off is no limit. If there are more than twice as many somewhere, for example from before this version, the extra ones are removed. Pets, villagers and things with a name are kept the longest.

**Lag machines.** A chunk where pistons, redstone or dispensers do far too much for 3 seconds is paused for 30 seconds. If the server is already slow it happens sooner. Normal farms and doors stay far below it.

**Smart view distance.** When the server can't keep up, everybody sees less far, step by step. It goes back up when it is calm. Friends' worlds never show more than 12 chunks, which you can change.

**Fight Bots.** There can be 100 at the same time. The plugin puts this number in Fight Bot's own settings, and puts it back if somebody changes it there. **Bots Come Back** decides if they are there again after a restart.

You also see how busy the server is and where the most stuff is, and you can remove all armor stands, minecarts, items, mobs or bots with two clicks. That is better than `/kill @e`, which takes pets and villagers too.

`/particle` with more than 5000 particles is blocked, because it freezes everybody's game.

## Errors

Errors of the whole server and all its plugins are saved in `plugins/ServerManagement/errors`, in a new file for every start and every day. The same error a hundred times is one entry with a count, and it says which plugin it came from and which command was typed right before. IP addresses are left out, so you can send the file to somebody who can help. Files older than 14 days are deleted.

`sm errors` shows the newest ones, and the Lag page shows how many there are.

How the server is doing is in `plugins/ServerManagement/status.txt`, written again every minute. It is for looking at the server from outside the game.

## The whitelist

While the whitelist is on, only Java players on it can join. Bedrock and browser players are sent away, even if they are on it. Turn off **Java Only** under `/admin` > Players to let them in again.

## Bedrock players

They are in the online, OP, whitelist and banned lists with the prefix from Floodgate's config, such as `Bed-`. You can also add them by name before they ever joined, like `sm whitelist add Bed-Steve`.

The floating menu doesn't show on Bedrock, so `/menu` and `/worlds` open as Bedrock's own kind of menu there, without photos.

Floodgate cuts names to 16 letters including the prefix. With `Bedrock-` only the first 8 letters of a gamertag are left, so two long gamertags can look the same. With `Bed-` it is 12.

## Browser players

People can join from their browser with Eaglercraft, **while the server stays in online mode**. Everybody else still has to log in to Minecraft.

- Their names start with `Web-` and they have ids of their own. They can never be the owner or somebody with a real account.
- Every name has its own password. Whoever uses a name first makes one up, before getting into any world. 26.x asks for it every time, 1.12.2 remembers it for 7 days. Passwords are only saved as a slow hash.
- Somebody forgot theirs? `sm web password <player>` makes a new one, or press New Password on their page in `/admin` > Players.
- They can't make worlds unless you turn that on, and see 8 chunks far at most.
- Versions before 1.19.4 can't show the floating menu. They get a chest with all the worlds.

Tried with Eaglercraft 26.3, 26.2 and 1.12.2. For 1.8.8 you also need ViaRewind.

Setting it up:

1. Put EaglerXServer in `plugins`. For 26.x that is [this version](https://github.com/zythmc/eaglerxserver), which you have to build yourself. Also needed: ViaVersion and ViaBackwards.
2. Start the server twice. The first start turns on passwords in EaglerXServer, the second one uses them.
3. In `plugins/EaglercraftXServer/listener.yml` set `forward_ip` and `forward_secret` to `true` and `forward_ip_header` to `X-Player-IP`, and put a long random text in `eagler_forwarding.secret` next to `server.properties`. This way browsers only get in through the secure address, and bans by IP work.
4. Make a Cloudflare Worker from [worker.js](docs/eaglercraft/worker.js). It gives you the secure address, like `wss://something.workers.dev`. Open it as a website to see if it reaches your server.
5. Restart, and type `sm web on`.

A banned player can come back under another name, because anybody can make one. Turn off Can Join if that gets annoying.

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
sm whitelist javaonly on|off                  keep Bedrock and browser players out while the whitelist is on
sm lag                                        how busy the server is, and the fullest places
sm lag remove <thing>                         in every world: sm lag remove armor_stands
sm lag limits off|strict|normal|high          how much can be in one place
sm lag machines on|off                        pause lag machines
sm lag smartdistance on|off                   see less far while the server is slow
sm lag worlds <chunks>                        how far you can see in friends' worlds
sm lag bots <number>                          the most Fight Bots, 0 is no limit
sm lag botscomeback on|off                    if Fight Bots come back after a restart
sm world list                                 every world and who made it
sm world access <world> everyone|invited|nobody
sm world give <world> <player>                change who manages it
sm world op|deop <world> <player>             a second manager for one world
sm world set <world> mode|cheats|inventory|chat|visitors|players <value>
sm world reset <world> confirm [seed]         make it again from nothing
sm world delete <world> confirm               gone forever
sm web on|off                                 let people join from the browser
sm web worlds on|off                          if those can make worlds
sm web password <player>                      a new password for a browser player who forgot it
sm news <text>                                shown on the home page, \n starts a new line
sm errors                                     what went wrong on the server, and the file with all of it
sm log [lines]                                what was blocked or changed
sm update                                     get the newest version now
sm reload                                     read config.yml again
sm owner list|add|remove [name]               console only
```

World names with spaces need quotes: `sm world give "Big Hills" Bob`.

Everybody can use `/menu`, `/worlds`, `/worlds list` and `/worlds join <world>`.

## Updates

The server checks this repository every 30 minutes, downloads a new version when there is one, checks it against its SHA-256, and switches to it at the next restart. You never have to replace the jar.

**Restart When Empty** (in the menu under Settings) restarts the server for an update once no real player has been online for a minute. A plugin can only switch the server off, so your host has to switch it on again. The first time, the menu does a test restart while you're there. If the server doesn't come back by itself, the setting stays off.

To publish an update, change the code, raise `version` in `gradle.properties` and push to `main`. GitHub builds it, runs the tests and publishes the release.

Anyone who can push to this repository can change what runs on the server, so be careful who you add as a collaborator.

## Building it yourself

Needs Java 25. Run `./gradlew build` and take `build/libs/ServerManagement.jar`.

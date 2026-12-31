# ServerManagement

A Paper 26.2 plugin that keeps the dangerous stuff to the owner, with one menu to change who can do what.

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

Good to know:

- Players who already had op keep it until you take it away, in the menu under Players > OP or with `sm deop <player>`.
- Command blocks and dispensers belong to whoever last placed or opened them. Ones from before the plugin don't run until the owner opens them once.
- TNT that was already in the world, or that comes from world generation, doesn't go off by redstone while TNT is on Only You.
- On a cracked (offline mode) server anyone can join with the owner's name. Use online mode or a login plugin.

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
sm log [lines]                                what was blocked or changed
sm update                                     get the newest version now
sm reload                                     read config.yml again
sm owner list|add|remove [name]               console only
```

## Updates

The server checks this repository every 30 minutes, downloads a new version when there is one, checks it against its SHA-256, and switches to it at the next restart. You never have to replace the jar.

To publish an update, change the code, raise `version` in `gradle.properties` and push to `main`. GitHub builds it, runs the tests and publishes the release.

Anyone who can push to this repository can change what runs on the server, so be careful who you add as a collaborator.

## Building it yourself

Needs Java 25. Run `./gradlew build` and take `build/libs/ServerManagement.jar`.

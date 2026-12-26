<img src="docs/icon.png" width="128" align="right" alt="">

# Osmium Utils

Osmium Utils is a client-side mod for Fabric and NeoForge that bundles a handful of quality-of-life tools into one menu. Everything runs
on your side only, so it works on any server, and nothing shows you information the game doesn't already give you.

[Modrinth](https://modrinth.com/project/df6p2eYA) · [Changelog](CHANGELOG.md)

## Getting started

Type `/osmium` to open the main menu. Features are sorted into groups, each with its key, settings and an ON/OFF switch. The Commands
button in the bottom left lists every command, with buttons to copy it or put it in chat.

All keys start unbound so they don't clash with your other mods. Set the ones you want in the
menu: click a feature's key button and press a key.

![Main menu](docs/menu.png)

## Features

**Stats HUD.** Your armor, damage, defense against each kind of hit, mining speed and fishing times.

![Stats HUD](docs/stats-hud.png)

**Item locks.** Lock items in your inventory so you can't drop or move them by accident.

![Item locks](docs/locks.png)

**Damage preview** (`/damagepreview`). Above the mob or player you look at: damage per hit and crit after their armor, and how many hits it takes.

![Damage preview](docs/damage-preview.png)

**Tab info.** Shows a player's tab-list rank, score, game mode and ping above their head. Pick which parts to show.

![Tab info](docs/tab-info.png)

**Data inspector** (`/datainspect`). Hold Shift over an item to see its data; Ctrl+Shift+C copies it as data or a `/give` command.
There's also a viewer for the entity you look at.

![Data inspector tooltip](docs/data-inspect.png)
![Entity data viewer](docs/data-inspect-viewer.png)

**Image Text** (`/imagetext`). Turns a picture into colored text in an item's tooltip or a book. `/bookeditor` writes books with colors and styles.

**FPS & Ping**. Your frame rate and ping in a box you can move. Off by default.

**Coordinates**. Your position and direction in a box you can move. Off by default.

**Free Look**. Hold a key to look around in third person while you keep facing the same way. Some servers don't allow it.

**Skin Changer** (`/skinchanger`). Change your skin without restarting the game. On a server it rejoins for you, so others see it.

**Saturation**. An outline in any color on the hunger bar for your saturation, a preview of the food in your hand, and both in food tooltips.

**Command generator** (`/cmdgen`). Build `/give`, `/summon`, `/effect` and `/attribute` commands with styled names and lore.

![Command generator](docs/cmdgen.png)

**Pack mixer and pixel editor** (`/packmixer`). Pick each texture from a different resource pack, or draw your own.

![Pack mixer](docs/packmixer.png)
![Pixel editor](docs/create.png)

**Tweaks** (`/tweaks`). Smaller held items, lower fire, custom crosshair, heart colors, hidden particles, armor trims only you see and more.

![Tweaks](docs/tweaks.png)

## Requirements

Minecraft 1.21 to 26.4. Fabric (with Fabric API) or NeoForge.

## Building

`./gradlew bundle` builds everything and makes one jar per loader for all 1.21 versions and one for all 26 versions, in `build/libs/<version>/`.

## License

MIT

<img src="docs/icon.png" width="128" align="right" alt="">

# Osmium Utils

A client-side Fabric mod with a handful of quality-of-life tools: a stats HUD, item locks, a command generator,
a resource pack mixer with a pixel editor, visual tweaks, a damage preview and tab-list info above players.

Everything is client-side and works on any server. Nothing gives you information the game doesn't already show you
somewhere; it just puts it where you can see it.

![Main menu](docs/menu.png)

## Getting started

Type **`/osmium`** to open the main menu. Every feature has an ON/OFF switch and a Settings button there, and the
**Commands** button in the bottom left lists every command with buttons to copy it or put it in chat.

All keys start **unbound**, so nothing clashes with your other mods. Set the ones you want under
**Options > Controls > Key Binds > Osmium Utils**.

## Features

### Stats HUD
Boxes on the left of the screen with your stats (max health, armor, attack speed, move speed, luck...), how much damage your armor
and enchantments stop, mining speed for the block you're looking at, and fishing info (time until a bite, with Lure and
Luck of the Sea counted, plus a running average of your real bites).

![Stats HUD](docs/stats-hud.png)

### Item locks
Lock and Unlock buttons above your inventory. Locked items get a red overlay and can't be dropped, thrown or moved
by accident.

### Command generator (`/cmdgen`)
Build `/give` and `/summon` commands with a few clicks: custom names and lore with colors, gradients and styles,
enchantments, attribute modifiers, unbreakable, and mob options for `/summon`. Copy the result or run it straight away.

![Command generator](docs/cmdgen.png)

### Packs & Tweaks (`/tweaks`, `/packmixer`)
One window with tabs:

- **PVP / ALL pack mixer** – scans your resource packs and lets you pick, texture by texture, which pack each one comes
  from. Apply builds one combined pack.
- **CREATE** – a pixel editor for making your own textures; they go on top of the mix.
- **TWEAKS** – custom crosshair (pick a shape or draw one), held item size / position / turn, lower shield, lower or
  hidden fire overlay, smaller totem pop, hide particles by type, hide block-breaking cracks, and swing speed (only on
  your screen; other players see the normal swing).

![Pack mixer](docs/packmixer.png)
![Pixel editor](docs/create.png)
![Tweaks](docs/tweaks.png)

### Damage preview (`/damagepreview`)
Above the mob or player you're aiming at, shows how much your hit and crit will do after their armor and Protection,
and how many hits it takes to kill them. Choose which lines show in its settings.

### Tab info
Above the player you're looking at, shows their tab-list entry: rank, name, tab score, game mode and ping. Pick which
pieces show in its settings screen; your picks are remembered per server.

![Tab info](docs/tab-info.png)

## Commands

| Command | What it does |
| --- | --- |
| `/osmium` | Open the main menu |
| `/cmdgen` | Open the command generator |
| `/tweaks` | Open tweaks |
| `/packmixer` | Open the pack mixer |
| `/damagepreview` | Open damage preview settings |

## Requirements

- Minecraft 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API
- Java 25

## Building

```
./gradlew build
```

The jar ends up in `build/libs/`. In-game tests run with `./gradlew runClientGameTest`.

## License

MIT, see [LICENSE](LICENSE).

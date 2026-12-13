<img src="docs/icon.png" width="128" align="right" alt="">

# Osmium Utils

Osmium Utils is a client-side mod for Fabric and NeoForge that bundles a handful of quality-of-life tools into one menu. Everything runs
on your side only, so it works on any server, and nothing shows you information the game doesn't already give you.

- Stats HUD
- Item locks
- Command generator (`/cmdgen`)
- Pack mixer and pixel editor (`/packmixer`)
- Tweaks (`/tweaks`)
- Damage preview (`/damagepreview`)
- Tab info
- Data inspector: item data in tooltips, Ctrl+Shift+C to copy it (`/datainspect`)

## Getting started

Type `/osmium` to open the main menu. Every feature has an ON/OFF switch and a Settings button there. The Commands
button in the bottom left lists every command, with buttons to copy it or put it in chat.

All keys start unbound so they don't clash with your other mods. Set the ones you want under
Options → Controls → Key Binds → Osmium Utils.

![Main menu](docs/menu.png)

## Requirements

Minecraft 1.21 to 26.4. Fabric (with Fabric API) or NeoForge.

## Building

`./gradlew build` builds every version and loader; the jars end up in `versions/<version>-<loader>/build/libs/`.

## License

MIT

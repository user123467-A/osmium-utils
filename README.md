<img src="docs/icon.png" width="128" align="right" alt="">

# Osmium Utils

Osmium Utils is a client-side Fabric mod that bundles a handful of quality-of-life tools into one menu. Everything runs
on your side only, so it works on any server, and nothing shows you information the game doesn't already give you.

- Stats HUD
- Item locks
- Command generator (`/cmdgen`)
- Pack mixer and pixel editor (`/packmixer`)
- Tweaks (`/tweaks`)
- Damage preview (`/damagepreview`)
- Tab info

## Getting started

Type `/osmium` to open the main menu. Every feature has an ON/OFF switch and a Settings button there. The Commands
button in the bottom left lists every command, with buttons to copy it or put it in chat.

All keys start unbound so they don't clash with your other mods. Set the ones you want under
Options → Controls → Key Binds → Osmium Utils.

![Main menu](docs/menu.png)

## Requirements

Minecraft 26.3, Fabric Loader 0.20.1+, Fabric API, Java 25.

## Building

`./gradlew build`, the jar ends up in `build/libs/`.

## License

MIT

# spare clothes

switch skins **in-game**, without leaving your world.

## requirements

- minecraft **26.3**
- java **25+**
- fabric loader **> 0.20.1**
- **fabric api**

## how to use

1. drop the `.jar` into your `mods` folder.
2. in-game, press **c** (rebindable in options → controls).
3. click **equip** on the desired skin. the icon turns colored and the button locks.
4. **undo** reverts to your previous skin.

## skin sources

| source | when it shows up |
|--------|------------------|
| **mojang** | always (official skin from your username) |
| **`skins/` folder** | always — place 64×64 (or 64×32) `.png` files in your game folder |
| **official launcher** | reads `launcher_custom_skins.json` / `launcher_skins.json` |
| **tlauncher** | only if tlauncher folders/files are detected |
| **sklauncher** | detected; remote skins still rely on sk — use the `skins/` folder |

## multiplayer / lan

anyone with the mod installed sees skin changes from other players with the mod **in real time**.

## slim / wide

automatically detected (via api metadata or skin pixel) and applies the right model upon equipping.

## config

- `config/spareclothes.json` — equipped skin + undo history
- `skins/` — local png folder (created automatically)

## build

```bash
./gradlew build
```

the compiled jar outputs to `build/libs/`.
# Terravox

An original, Minecraft-inspired block game for Android, written in Java. Not affiliated with
Mojang or Microsoft; it contains no Minecraft code, textures or sounds.

## Status

Version 0.1. The game core is tested on a desktop JVM. The Android layer has **not yet been
compiled with the real Android SDK or run on a device**.

## Install and run

Needs Android 7.0 (API 24) or newer.

### Option A: Android Studio
1. Unzip, then *File > Open* and choose the `terravox` folder. Let Gradle sync (needs internet once).
2. On the phone, enable *Developer options > USB debugging* and connect it.
3. Press **Run**.

### Option B: command line (JDK 17 or 21 plus the Android SDK)
    export ANDROID_HOME=/path/to/Android/Sdk
    sh gradlew assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

### Option C: no PC tools (GitHub builds the APK)
1. Create a GitHub repository and push the contents of this folder, including `.github`.
2. Open *Actions > Build APK* and wait for the run to finish.
3. Download `terravox-debug-apk`, unzip it and open the APK on the phone
   (allow "install unknown apps").

If a build fails, copy the first error message; that is what is needed to fix it.

## Controls
| Control | Action |
|---|---|
| Joystick | move |
| Sprint / Sneak | tap to toggle; sneaking never walks off ledges |
| Jump | hold (also swims up) |
| Attack | hit the mob under the crosshair |
| Break | hold to mine the outlined block |
| Place | place block, eat food, or wear armor |
| Use | doors, crafting table, furnace, bed, villagers, boss altar |
| Drag right side | camera (also works while holding Jump, Attack, Break, Place, Use) |
| Bag / Pause / Chat / Profile | open those screens |

*Controls* in the menu lets you drag and resize buttons. Layout, sensitivity, opacity and
language (English / Arabic) are saved.

## How to play
- Punch a tree, make planks, then a crafting table. Stand near it for tools and armor.
- A wood pickaxe collects cobblestone, stone collects iron, iron collects gold and diamond.
- Smelting: stand near a furnace and carry coal.
- Villagers trade 3 coal for 1 bread.
- Boss: craft the Boss Altar (4 gold, 4 bones, 4 bricks), place it and press Use.

## Multiplayer (same Wi-Fi, up to 8 players)
Host: *Multiplayer > Host a World*; note the IP shown. Others: *Join by IP address*.
No encryption or accounts: use only on networks you trust.

## Project layout
    core/src    game rules, world generation, AI, networking, touch controls, UI (plain Java)
    core/test   tests
    app         Android layer: OpenGL ES 2.0, touch events, sound, storage
    tools       test.sh and a desktop screenshot renderer (Preview.java)

Run tests with `sh tools/test.sh` (JDK only).

## What each requested feature includes
| Feature | Included | Not yet |
|---|---|---|
| Graphics | textures, ambient occlusion, sun/torch light, day/night, fog | shadows, shaders, moving water |
| World | ocean, plains, forest, desert, snow, mountains, caves, ores, village | infinite world (it is 128x64x128) |
| Mobs | pig, sheep, cow, villager, zombie, spider, stalker, Titan boss | breeding, ranged attacks |
| Crafting/building | recipe list, table, furnace, doors, torches, bed | 3x3 grid, chests, door orientation |
| Items | 4 tool tiers, 2 armor sets, food | bows, durability, enchanting |
| Survival | health, hunger, air, falls, XP, respawn | item drops on death |
| AI | wander, flee, chase with line of sight, wall steering, villagers go home | full pathfinding, jobs |
| Multiplayer | LAN host/join, blocks, mobs, chat | internet play, saved client inventories |
| Performance | face culling, chunk buffers, 2 rebuilds per frame, view distance | measured on a real device |
| Animation/sound | walking legs, synthesised effects | arm/held item, music |

## Real touchscreen checklist
- [ ] Move, turn the camera and jump with three fingers at once
- [ ] Drag while holding Break: camera turns and mining continues on the aimed block
- [ ] Pull down the notification shade while moving: the player stops
- [ ] Every button, all 9 hotbar slots, and the Android back button
- [ ] Move and resize a button, restart the app, confirm it stayed
- [ ] Switch to another app and back: world still drawn, progress saved
- [ ] Arabic language on the same screens
- [ ] Two phones on one Wi-Fi: host, join, build, chat
- [ ] Frame rate at render distance 2 and 4 on the weakest phone

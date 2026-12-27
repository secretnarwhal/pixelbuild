# PixelBuild

Fabric mod for Minecraft 1.21.11. Loads a pixel-art JSON (rows of block texture names), shows a see-through
preview you can position, then builds it instantly.

## Install

Needs Fabric Loader and [Fabric API](https://modrinth.com/mod/fabric-api). Put `build/libs/pixelbuild-1.0.0.jar`
in `mods/`. On a server, both the server and the player need the mod, the JSON must be in both `pixelbuild`
folders, and the player must be an operator.

## Use

| Key | Does |
| --- | --- |
| `B` | Menu: pick a file, nudge, place, undo |
| `Left Alt` + scroll | Move the preview the way you're looking (+ sneak = 10 blocks) |
| `R` | Rotate |
| `V` | Wall / floor / ceiling |
| `Enter` | Place |

Keys can be changed in Controls. JSON files live in `.minecraft/pixelbuild/`; you can also drag them onto the
game window while the menu is open. `result.json` is included.

## How textures become blocks

`tools/gen_mapping.py` draws every block state from the front, top and bottom. A texture that a real block can
show from that side uses that block; otherwise (bed tops and sniffer egg bottoms on a wall, blocks newer than
1.21.11) the closest colour is used. Behind every pixel is a solid block so see-through textures keep their colour.

Blocks that grow, spread or oxidise by themselves are never used (`tools/random_ticking.txt`).
Plants and powders are placed without block updates, so they float. Breaking a neighbour can make them pop or fall.

## Develop

Gradle needs Java 25 (`JAVA_HOME=/usr/lib/jvm/java-25-openjdk`).

    ./gradlew build                # jar in build/libs
    ./gradlew runClient            # play with the mod
    ./gradlew runClientGameTest    # in-game test; keep its window visible or it crawls
    ./gradlew genSources           # decompile Minecraft with Vineflower

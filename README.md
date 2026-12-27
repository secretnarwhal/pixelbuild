# PixelBuild

Fabric mod for Minecraft 1.21.11. Loads a pixel-art JSON (rows of block texture names), shows a see-through
preview you can position, then builds it instantly.

![Preview on the left, finished build on the right](docs/preview-and-build.png)

## Install

Needs Fabric Loader and [Fabric API](https://modrinth.com/mod/fabric-api). Download the jar from
[Releases](https://github.com/secretnarwhal/pixelbuild/releases) and put it in `mods/`. On a server, both the server and the player need the mod, the JSON must be in both `pixelbuild`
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

In singleplayer you can place in any game mode, no cheats needed. Undo covers your last 10 builds until the
world closes.

## File format

A JSON array of rows, top to bottom, each an array of block texture names. All rows must be the same length, up
to 1024x1024. Names are the file names in `assets/minecraft/textures/block`, without `.png`:

    [["red_wool", "white_wool"],
     ["oak_log_top", "bell_top"]]

Unknown names are skipped, and the mod tells you how many there were.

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
    ./gradlew runProductionGameTest # same test against the release jar
    ./gradlew genSources           # decompile Minecraft with Vineflower

To regenerate the mapping, extract the `assets` folder of the 1.21.11 client jar (and optionally a newer one, for
names of newer textures), then run `python3 tools/gen_mapping.py src/main/resources/data/pixelbuild/mapping.json
MC_1_21_11_DIR [NEWER_DIR]`. It needs Pillow.

To release: update `version` in `gradle.properties` and `CHANGELOG.md`, run both tests, then tag `vX.Y.Z`.

## License

[MIT](LICENSE). Not affiliated with Mojang or Microsoft.

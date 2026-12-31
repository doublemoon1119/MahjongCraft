# Minecraft Persistence

How MahjongCraft's data survives an upgrade of Minecraft. MahjongCraft's own formats follow
[Persistence](../../persistence.md).

## Minecraft Version Upgrades

Players open worlds made with an older Minecraft version in a newer one, and MahjongCraft's data in them
must survive. This is a Minecraft upgrade, not a change of MahjongCraft's own formats, so it applies before
the first release too.

- **A newer version reads the worlds of every older supported version**, in the shape Minecraft's own
  upgrade leaves them. Only upgrading is supported, never downgrading.
- **Share a format across versions wherever Minecraft allows**, and split it only where Minecraft forces a
  difference. For example, from 1.20.5 on items keep their data in data components instead of NBT.
- **When the format differs, split it at the Minecraft version that changed it** and leave the older
  versions untouched:
  - The decision of when to convert old data, such as falling back to the old tag when an item's own
    component is empty, moving the value into the component and removing the tag, needs no Minecraft
    classes. It lives in code shared by every version, written and tested once.
  - The code that reads and writes the Minecraft format lives in the folder shared by every version of that
    format. The item component format starts at 1.20.5; within the supported range only 1.20.1 still uses
    item NBT. A shared folder for component versions is created when a second one is added, and the 1.21.1
    component code moves into it; until then it stays in the 1.21.1 module.
  - Conversion has to know where Minecraft's upgrade moves the data. When items became components in
    1.20.5, NBT that vanilla does not know moved unchanged into `minecraft:custom_data`. Every older version
    passes through that step, so the converter does not depend on which version a world comes from.
- **Every version before 1.20.5 stores an item field under the same name at the top level of the item
  NBT**, today `tile` for a tile's face and `denomination` for a scoring stick. A newly supported older
  version that stores them differently needs its own reader of the old shape.
- **Registry IDs of items, blocks, entities and data components stay the same across versions.** When one
  has to be renamed, register a mapping from the old name.
- **Each pair of adjacent supported versions has a world upgrade test**, plus one from the oldest to the
  newest supported version, since players may skip versions; not every combination. A target lists the
  targets it upgrades from under `upgrade-from` in its `targets.toml`, and adding a Minecraft version adds
  its upgrade tests. See the [world upgrade test](build.md#world-upgrade-test).
- **Downgrading is not supported, but it must not crash or damage the world.** Authoritative state follows
  the rule for [data from a newer version](../../persistence.md#persistence-evolution): it is rejected, the
  dependent features are disabled, nothing
  is written back and administrators are told. Items opened in an older version lose their faces, the same
  as what happens to vanilla items. Documentation and release notes say that only upgrading is supported and
  to back up a world before downgrading.

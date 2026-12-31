# Minecraft Versions and Compatibility

What [Versions and Compatibility](../../versioning.md) means for the Minecraft mod and for the mods that extend it.

- `mod.api` signatures contain Minecraft types such as `Entity` and `ServerLevel`, so compatibility is judged per
  Minecraft target. Each target keeps its own promise; a new target does not affect existing ones. When
  Minecraft itself breaks an existing target's API, the mod's breaking-change rule applies.
- Mods that extend MahjongCraft compile against `mahjong-extension-api` and one of the Minecraft API files, which have
  the mod's version. All of them are `compileOnly`; the installed mod provides the classes, and other libraries the mod
  bundles, such as kotlinx.serialization, are `compileOnly` as well:
  - `mahjong-minecraft-api`: the same for every Minecraft version, without Minecraft classes. Tools that do not read
    Gradle's metadata use `mahjong-minecraft-api-jvm`.
  - `mahjong-minecraft-v<version>-api`, for example `mahjong-minecraft-v1.21.1-api`: what uses Minecraft classes, for
    every loader of that Minecraft version. It brings `mahjong-minecraft-api`.

  ```kotlin
  dependencies {
      compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1.21.1-api:<mod version>")
      compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:<version>")
  }
  ```

  The version-specific file has only a compile variant, so with `implementation` Gradle fails when it resolves the runtime
  classpath. It uses Mojang's names: with
  Fabric Loom, set `mappings(loom.officialMojangMappings())` and use `compileOnly`, not `modCompileOnly`. Minecraft and
  the loader come from the project's own loader plugin. The [Minecraft example](../../../../example/platform/minecraft/README.md)
  is compiled against exactly these files.
- Connection check: on Fabric the mod compares the versions during login; on Forge and NeoForge the channel
  protocol version is the mod version and the loader refuses the connection. A client or server without the mod
  is not refused by this check.
- Dependency ranges in the extension mod's metadata:
  - Fabric (`fabric.mod.json`): `"~0.4.0"`, which means `>=0.4.0 <0.5.0-`. Do not write `">=0.4.0 <0.5.0"`; it
    accepts `0.5.0-beta.1`.
  - Forge and NeoForge (`mods.toml`, `neoforge.mods.toml`): `"[0.4.0,0.5.0-alpha)"`. `alpha` is the lowest
    pre-release label in Maven ordering, so the range excludes every pre-release of `0.5.0`; `[0.4.0,0.5.0)`
    would accept `0.5.0-beta.1`.
  - Both ranges still accept pre-releases of later patch versions, such as `0.4.1-beta.1`.
  - `-SNAPSHOT` builds are for local development and are never given to players. On Forge and NeoForge a
    range that starts at `0.4.0` also accepts a local `0.4.0-SNAPSHOT` build, because Maven ordering reads
    `SNAPSHOT+` as an unknown label and sorts it after the release.
- Declare the Minecraft versions the extension supports separately.
- When the installed version is outside the range, the loader refuses to start the game and names the
  version that is needed.
- The example extension declares its range with `MahjongCraftDependencyRange` from the build logic, and its
  packaging tests check the range with each loader's own version comparison.

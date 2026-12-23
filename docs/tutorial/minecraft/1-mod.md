# 1. Make It a Mod

The rule and its tests stay as they are. This page adds a mod project around them, and a class that gives the rule its
names and settings screen.

## Gradle settings

These files replace the ones from the first page of the tutorial.

File: `settings.gradle.kts`

```kotlin
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
    }
}

rootProject.name = "my-mahjong"
```

File: `build.gradle.kts`

```kotlin
plugins {
    kotlin("jvm") version "2.4.20"
    kotlin("plugin.serialization") version "2.4.20"
    id("fabric-loom") version "1.17.19"
}

version = "1.0.0"

repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") }
        filter { includeGroup("maven.modrinth") }
    }
}

// Mods for the game that Gradle starts, installed the way players install them.
val installedMods = configurations.create("installedMods")

dependencies {
    minecraft("com.mojang:minecraft:1.21.1")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:0.20.1")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.116.5+1.21.1")
    modImplementation("net.fabricmc:fabric-language-kotlin:1.13.14+kotlin.2.4.20")

    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:0.4.0")
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-api:0.4.0")
    installedMods("maven.modrinth:mahjongcraft:0.4.0+1.21.1-fabric")

    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:0.4.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}

val installMods = tasks.register<Sync>("installMods") {
    from(installedMods)
    into("run/mods")
}

tasks.runClient {
    dependsOn(installMods)
}
```

- The code compiles against the API files from Maven Central. The game started by Gradle runs the complete mod, which
  comes from Modrinth. Its version always includes the Minecraft version and the loader. Use the same mod version for
  both.
- The complete mod is copied to `run/mods` instead of being added with `modLocalRuntime`. Fabric Loom removes the
  libraries that a mod carries inside its file, and MahjongCraft does not start without them. `installMods` also
  removes files that it did not put there, so add other mods to `installedMods`.
- The Minecraft API and this mod are first published with MahjongCraft 0.4.0. Before that release, only the
  platform-neutral pages of the tutorial can be followed.
- `mahjong-minecraft-api` has no Minecraft classes and is the same for every Minecraft version. This tutorial needs
  nothing else.
- To add entities, blocks or seats, use the API for your Minecraft version instead, for example
  `mahjong-minecraft-v1.21.1-api`. It brings `mahjong-minecraft-api` with it. See
  [Minecraft](../../contributing/versioning.md#minecraft) in the guide on versions.
- On Forge and NeoForge, the loader's plugin, its dependencies, the mod metadata and the task that builds the finished
  JAR differ, and Kotlin comes from Kotlin for Forge. The code on these pages is the same. The builds of the
  [NeoForge](../../../example/platform/minecraft/v1.21.1/neoforge/README.md) and
  [Forge](../../../example/platform/minecraft/v1.20.1/forge/README.md) examples show the details.

## The Minecraft extension

One class implements both interfaces: `MahjongExtension`, through the class from the previous pages, and
`MinecraftMahjongExtension` for everything that players see.

File: `src/main/kotlin/com/example/mymahjong/minecraft/MyMinecraftExtension.kt`

```kotlin
package com.example.mymahjong.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.ai.v0.AiStrategyDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiStrategyDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.example.mymahjong.MyMahjongExtension
import com.example.mymahjong.TwinsIds

class MyMinecraftExtension :
    MyMahjongExtension(),
    MinecraftMahjongExtension {
    override fun registerRuleModuleDisplayNames(registry: RuleModuleDisplayNameRegistrar) {
        registry.register(RuleModuleDisplayNameDefinition(TwinsIds.RULE_MODULE, "my_mahjong.rule.twins"))
    }

    override fun registerAiStrategyDisplayNames(registry: AiStrategyDisplayNameRegistrar) {
        registry.register(AiStrategyDisplayNameDefinition(DRAWN_TILE_STRATEGY, "my_mahjong.ai.drawn_tile"))
    }

    override fun registerExhaustiveDrawReasonDisplayNames(registry: ExhaustiveDrawReasonDisplayNameRegistrar) {
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition(TwinsIds.WALL_EMPTY, "my_mahjong.draw.wall_empty"))
    }

    override fun registerGameConfigPresentations(registry: GameConfigPresentationRegistrar) {
        registry.register(twinsGameConfigPresentation())
    }
}
```

The room's settings screen is built from a description of the fields. Without it, players cannot choose the rule.
MahjongCraft adds the settings that every rule has, such as the time per turn. A rule that players can choose also needs
the wall layout and the opening that [Add a rule](../2-rule.md#tiles) shows; the game checks this at startup.

File: `src/main/kotlin/com/example/mymahjong/minecraft/TwinsGameConfigPresentation.kt`

```kotlin
package com.example.mymahjong.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigCategoryDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigFieldDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.example.mymahjong.TwinsIds
import com.example.mymahjong.TwinsRuleConfig

private const val CATEGORY = "my_mahjong:twins/settings"

internal fun twinsGameConfigPresentation() = GameConfigPresentationDefinition(
    ruleModuleId = TwinsIds.RULE_MODULE,
    descriptionTranslationKey = "my_mahjong.rule.twins.description",
    selectable = true,
    defaultRuleConfig = ::TwinsRuleConfig,
    categories = listOf(GameConfigCategoryDefinition(id = CATEGORY, nameTranslationKey = "my_mahjong.rule.twins")),
    fields = listOf(
        numberField("payment", range = 1..100, read = { it.paymentPerPlayer }, update = { copy(paymentPerPlayer = it) }),
        numberField("rounds", range = 1..16, read = { it.roundCount }, update = { copy(roundCount = it) }),
    ),
)

private fun numberField(
    name: String,
    range: IntRange,
    read: (TwinsRuleConfig) -> Int,
    update: TwinsRuleConfig.(Int) -> TwinsRuleConfig,
) = GameConfigFieldDefinition(
    id = "my_mahjong:twins/$name",
    categoryId = CATEGORY,
    nameTranslationKey = "my_mahjong.setting.$name",
    descriptionTranslationKey = "my_mahjong.setting.$name.description",
    editor = GameConfigEditorSpec.IntegerInput(range.first, range.last),
    isEditable = true,
    read = { GameConfigPresentationValue.IntegerValue(read(it.ruleConfig as TwinsRuleConfig)) },
    update = { config, value ->
        val number = requireNotNull((value as GameConfigPresentationValue.IntegerValue).number)
        config.copy(ruleConfig = (config.ruleConfig as TwinsRuleConfig).update(number))
    },
)
```

The names are translation keys. Their texts are in a normal Minecraft language file:

File: `src/main/resources/assets/my_mahjong/lang/en_us.json`

```json
{
  "my_mahjong.rule.twins": "Twins",
  "my_mahjong.rule.twins.description": "Draw the same tile as the one in your hand to win.",
  "my_mahjong.setting.payment": "Base payment",
  "my_mahjong.setting.payment.description": "Each other player pays this times the number on the winning tile.",
  "my_mahjong.setting.rounds": "Number of rounds",
  "my_mahjong.setting.rounds.description": "Number of rounds in the match.",
  "my_mahjong.ai.drawn_tile": "Discards the drawn tile",
  "my_mahjong.draw.wall_empty": "Wall empty"
}
```

## Declare the extension

MahjongCraft finds the extension through the mod's metadata. On Fabric it is an entrypoint named
`mahjongcraft:extension`:

File: `src/main/resources/fabric.mod.json`

```json
{
  "schemaVersion": 1,
  "id": "my_mahjong",
  "version": "1.0.0",
  "name": "My Mahjong",
  "environment": "*",
  "entrypoints": {
    "mahjongcraft:extension": ["com.example.mymahjong.minecraft.MyMinecraftExtension"]
  },
  "depends": {
    "mahjongcraft": "~0.4.0",
    "minecraft": "~1.21.1",
    "fabric-language-kotlin": ">=1.13.14"
  }
}
```

On Forge and NeoForge it is a mod property in `mods.toml` or `neoforge.mods.toml`:

```toml
[modproperties.my_mahjong]
"mahjongcraft:extension" = "com.example.mymahjong.minecraft.MyMinecraftExtension"

[[dependencies.my_mahjong]]
modId = "mahjongcraft"
type = "required" # Forge: mandatory = true
versionRange = "[0.4.0,0.5.0-alpha)"
ordering = "AFTER"
side = "BOTH"
```

The version range accepts every release that is compatible with the API you compiled against. Write it exactly like
this; [Minecraft](../../contributing/versioning.md#minecraft) explains why.

## Try it

Start the game:

```shell
./gradlew runClient
```

Create a world, place a mahjong table and open a room. Twins is in the list of rules, with its two settings, and
"Discards the drawn tile" is in the list of AI strategies.

## Go further

- Next: [Tiles and table](2-tiles-and-table.md).
- A list to choose from, a switch, or variants of a rule in the settings screen:
  [`ExamplePairingGameConfigPresentation`](../../../example/platform/minecraft/common/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/room/ExamplePairingGameConfigPresentation.kt).
- A page in the rule guide and a settlement panel of your own: the
  [registration map](../../../example/platform/minecraft/common/README.md#registration-map) of the example.

# 2. Tiles and Table

The star tile has no face yet, and the table does not tell players how many tiles are left. This page adds both, and
shows the star in the middle of the table as a reminder of the most valuable tile.

## A tile face

A tile needs a texture and a model.

- The texture is a PNG of 48×64 pixels with a transparent background. Save it as
  `src/main/resources/assets/my_mahjong/textures/item/mahjong_tile/star.png`.
- The model reuses the shape of the standard tile and puts the texture on its front:

File: `src/main/resources/assets/my_mahjong/models/item/mahjong_tile/star.json`

```json
{
  "parent": "mahjongcraft:item/mahjong_tile_base",
  "textures": {
    "0": "my_mahjong:item/mahjong_tile/star"
  }
}
```

The registration below connects them to the tile. Note that the texture ID there is a file name with `textures/` and
`.png`, while Minecraft's model files leave both out.

## Round information and table objects

Three more registrations go into the extension:

- `registerTileAssets` and `registerTileDisplayNames` give the star its face and its name.
- `registerRoundInfoPresentations` adds a line to the information shown above the table. The rule supplies the numbers;
  the text is a translation.
- `registerTablePropDescribers` describes which objects lie on the table right now. MahjongCraft calls it again when
  the table changes and adds, moves or removes the objects.

File: `src/main/kotlin/com/example/mymahjong/minecraft/TwinsTable.kt`

```kotlin
package com.example.mymahjong.minecraft

import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInTablePropKinds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriber
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileAssetDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MinecraftTileResources
import com.example.mymahjong.STAR
import com.example.mymahjong.STAR_TYPE
import com.example.mymahjong.TwinsIds

private const val TILES_LEFT = "my_mahjong:twins/tiles_left"

internal fun registerStarAsset(registry: MinecraftTileAssetRegistrar) {
    registry.register(
        MinecraftTileAssetDefinition(
            typeId = STAR_TYPE,
            assetKey = "my_mahjong:star",
            resources = MinecraftTileResources(
                textureId = "my_mahjong:textures/item/mahjong_tile/star.png",
                modelId = "my_mahjong:item/mahjong_tile/star",
            ),
        ),
    )
}

internal fun registerTwinsRoundInfo(registry: RoundInfoLineDisplayRegistrar) {
    registry.register(RoundInfoLineDisplayDefinition(key = TILES_LEFT, display = RoundInfoLineDisplay("my_mahjong.info.tiles_left")))
    registry.register(
        RoundInfoLineProviderDefinition(ruleModuleId = TwinsIds.RULE_MODULE) { table ->
            listOf(RoundInfoLine(key = TILES_LEFT, args = listOf(RoundInfoArgument.Number(table.tileWall.remainingCount))))
        },
    )
}

/** Shows the most valuable tile in the middle of the table. It is only a picture, not a tile of the wall. */
internal val twinsTableProps = TablePropDescriber { _, _ ->
    listOf(
        TablePropPlacement(
            id = "my_mahjong:twins/star",
            kind = BuiltInTablePropKinds.FACE_UP_TILE,
            content = TablePropContent.FaceUpTile(TileFaceView(STAR)),
            location = TablePropLocation.Center(order = 0),
        ),
    )
}
```

File: `src/main/kotlin/com/example/mymahjong/minecraft/MyMinecraftExtension.kt`

```kotlin
package com.example.mymahjong.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.ai.v0.AiStrategyDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.extension.v0.MinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.AiStrategyDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.ExhaustiveDrawReasonDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.GameConfigPresentationRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.MinecraftTileAssetRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RuleModuleDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TablePropDescriberRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.TileDisplayNameRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.rule.v0.RuleModuleDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDescriberDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileDisplayNameDefinition
import com.example.mymahjong.MyMahjongExtension
import com.example.mymahjong.STAR_TYPE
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

    override fun registerTileAssets(registry: MinecraftTileAssetRegistrar) = registerStarAsset(registry)

    override fun registerTileDisplayNames(registry: TileDisplayNameRegistrar) {
        registry.register(TileDisplayNameDefinition(STAR_TYPE, "my_mahjong.tile.star"))
    }

    override fun registerRoundInfoPresentations(registry: RoundInfoLineDisplayRegistrar) = registerTwinsRoundInfo(registry)

    override fun registerTablePropDescribers(registry: TablePropDescriberRegistrar) {
        registry.register(TablePropDescriberDefinition(TwinsIds.RULE_MODULE, twinsTableProps))
    }
}
```

Add the new texts to `en_us.json`:

```json
"my_mahjong.tile.star": "Star",
"my_mahjong.info.tiles_left": "Tiles left: %s"
```

## Go further

- Corner labels, chat symbols and a different tile body:
  [`ExampleMinecraftTileAssets`](../../../../example/platform/minecraft/common/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/tile/ExampleMinecraftTileAssets.kt).
- Objects that change with the round, such as bonus tiles and chips:
  [`ExamplePairingTableProps`](../../../../example/platform/minecraft/common/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/minecraft/presentation/ExamplePairingTableProps.kt).
- Furniture to sit on, tables and characters for AI players: the
  [shared Minecraft example](../../../../example/platform/minecraft/mod/README.md).

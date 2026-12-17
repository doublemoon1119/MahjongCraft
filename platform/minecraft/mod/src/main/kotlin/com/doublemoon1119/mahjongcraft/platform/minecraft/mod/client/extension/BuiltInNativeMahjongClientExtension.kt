package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.extension

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.BuiltInAiCharacters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.AiCharacterPreviewRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.registration.v0.TablePropPreviewRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.TablePropPreviewDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongScoringStickStacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongClientExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.BuiltInTablePropDefinitions
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import net.minecraft.world.entity.Entity

/**
 * 內建角色與桌上物件也透過客戶端公開登記入口建立預覽。
 *
 * @property tileAssets 明牌物件選擇牌面素材與規則外觀的來源，與對局中生成的明牌相同。
 * @property tileLayoutProfiles 明牌物件依規則取得的牌大小，與對局中生成的明牌相同。
 */
internal class BuiltInNativeMahjongClientExtension(
    private val tileAssets: MinecraftTileAssetRegistry,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
) : NativeMahjongClientExtension {
    override val id: String = "mahjongcraft:built_in_client"

    override fun registerCharacterPreviews(registry: AiCharacterPreviewRegistrar) {
        registry.register(
            definition = AiCharacterPreviewDefinition(BuiltInAiCharacters.TILE_MASCOT_CAPABILITY_ID) { world, character ->
                val model = MahjongBotEntity(type = ModEntities.mahjongBot, world = world)
                model.faceAssetKey = (character.face as? AiCharacterFace.Tile)?.assetKey ?: model.faceAssetKey
                object : AiCharacterPreviewHandle {
                    override val entity: Entity = model

                    override fun close() {
                        model.discard()
                    }
                }
            },
        )
    }

    override fun registerTablePropPreviews(registry: TablePropPreviewRegistrar) {
        registry.register(
            definition = TablePropPreviewDefinition(
                definition = BuiltInTablePropDefinitions.SCORING_STICK,
                iconProvider = { content -> scoringStickDenomination(content)?.let(MahjongScoringStickStacks::of) },
            ) { world, target ->
                scoringStickDenomination(target.content)?.let { MahjongScoringStickEntity(type = ModEntities.mahjongScoringStick, world = world).apply { this.denomination = it } }
            },
        )
        registry.register(
            definition = TablePropPreviewDefinition(BuiltInTablePropDefinitions.FACE_UP_TILE) { world, target ->
                val content = target.content as? TablePropContent.FaceUpTile
                val appearance = tileAssets.findAppearanceForRule(target.ruleModuleId)
                if (content == null || appearance == null) {
                    null
                } else {
                    TablePropTileEntity(type = ModEntities.tablePropTile, world = world).apply {
                        assetKey = content.face.toAssetKey(tileAssets)
                        appearanceId = appearance.id
                        tileScale = tileLayoutProfiles.profileFor(target.ruleModuleId).tileScale
                    }
                }
            },
        )
    }

    /**
     * @param content 點棒物件的內容。
     * @return 內容表示的面額。不是已知面額時為 null。
     */
    private fun scoringStickDenomination(content: TablePropContent): MahjongScoringStickDenomination? {
        val value = (content as? TablePropContent.CustomVariant)?.value
        return MahjongScoringStickDenomination.entries.firstOrNull { it.points.toString() == value }
    }
}

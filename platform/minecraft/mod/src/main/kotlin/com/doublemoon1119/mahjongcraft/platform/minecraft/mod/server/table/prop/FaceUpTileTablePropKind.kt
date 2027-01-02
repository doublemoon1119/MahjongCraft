package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.TablePropKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.BuiltInTablePropDefinitions
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 公開牌面展示種類。副本不具有正式牌張身分或互動能力。
 *
 * 牌面依組件的公開效果選擇素材，與同樣牌面的正式牌張一致。
 *
 * @property tileAssets 牌種資源與規則外觀的唯一查詢來源。
 * @property faceCodec 保存與還原展示牌面的格式。
 * @property tileLayoutProfiles 取得規則的牌大小，展示牌與同桌的正式牌張一樣大。
 */
internal class FaceUpTileTablePropKind(
    private val tileAssets: MinecraftTileAssetRegistry,
    private val faceCodec: TablePropTileFaceCodec,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
) : TablePropKind {
    override val definition = BuiltInTablePropDefinitions.FACE_UP_TILE

    override fun ruleModuleIdOf(entity: Entity): String? = (entity as? TablePropTileEntity)?.tablePropRuleModuleId?.takeIf(String::isNotBlank)

    override fun findManaged(world: ServerLevel, tableId: Uuid, searchBox: AABB): List<Entity> = world.getEntitiesOfClass(
        TablePropTileEntity::class.java,
        searchBox,
    ) { it.managedTableId == tableId }

    override fun placementIdOf(entity: Entity): String? = (entity as? TablePropTileEntity)?.placementId?.takeIf { it.isNotBlank() }

    override fun contentOf(entity: Entity): TablePropContent? = (entity as? TablePropTileEntity)
        ?.let { prop -> faceCodec.decode(prop.faceData) }
        ?.let(TablePropContent::FaceUpTile)

    override fun create(world: ServerLevel, target: TablePropTarget): Entity? {
        val content = target.content as? TablePropContent.FaceUpTile ?: return null
        val appearance = tileAssets.findAppearanceForRule(target.ruleModuleId) ?: return null
        return TablePropTileEntity(type = ModEntities.tablePropTile, world = world).apply {
            placementId = target.id
            faceData = faceCodec.encode(content.face)
            assetKey = content.face.toAssetKey(tileAssets)
            appearanceId = appearance.id
            tablePropRuleModuleId = target.ruleModuleId
            tileScale = tileLayoutProfiles.profileFor(target.ruleModuleId).tileScale
            placeAt(target.x, target.y, target.z, target.yaw, 0f)
        }
    }
}

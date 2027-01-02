package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.tableprop.v0.TablePropKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.BuiltInTablePropDefinitions
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 內建的點棒種類，對應 [MahjongScoringStickEntity]。
 *
 * 變體是面額的點數字串（例如 `"1000"`），對應 [MahjongScoringStickDenomination.points]。
 */
object ScoringStickTablePropKind : TablePropKind {
    override val definition = BuiltInTablePropDefinitions.SCORING_STICK

    override fun placementIdOf(entity: Entity): String? = (entity as? MahjongScoringStickEntity)?.tablePropPlacementId?.takeIf { it.isNotBlank() }

    override fun ruleModuleIdOf(entity: Entity): String? = (entity as? MahjongScoringStickEntity)?.tablePropRuleModuleId?.takeIf(String::isNotBlank)

    override fun findManaged(world: ServerLevel, tableId: Uuid, searchBox: AABB): List<Entity> = world.getEntitiesOfClass(
        MahjongScoringStickEntity::class.java,
        searchBox,
    ) { stick -> stick.managedTableId == tableId }

    override fun contentOf(entity: Entity): TablePropContent? = (entity as? MahjongScoringStickEntity)?.let { TablePropContent.CustomVariant(it.denomination.points.toString()) }

    override fun create(world: ServerLevel, target: TablePropTarget): Entity? {
        val denomination = MahjongScoringStickDenomination.entries.firstOrNull { it.points.toString() == (target.content as? TablePropContent.CustomVariant)?.value }
            ?: return null
        return MahjongScoringStickEntity(type = ModEntities.mahjongScoringStick, world = world).apply {
            tablePropRuleModuleId = target.ruleModuleId
            placeAt(target.x, target.y, target.z, target.yaw, 0.0f)
            tablePropPlacementId = target.id
            this.denomination = denomination
        }
    }

    override fun onSpawned(entity: Entity) {
        (entity as? MahjongScoringStickEntity)?.enqueueDropAnimation()
    }
}

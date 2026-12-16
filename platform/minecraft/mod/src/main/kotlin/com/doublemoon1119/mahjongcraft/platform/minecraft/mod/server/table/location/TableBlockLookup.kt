package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.MahjongTableStructureBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.state.BlockState
import kotlin.uuid.Uuid

/**
 * 一張桌子的控制點。
 *
 * @property tableId 桌子 UUID。
 * @property pos 控制方塊位置。
 */
internal data class TableControllerRef(val tableId: Uuid, val pos: BlockPos)

/** 玩家破壞判斷從世界讀取桌子方塊的方式。 */
internal interface TableBlockLookup {
    /**
     * 判斷方塊是不是麻將桌的組成方塊。
     *
     * @param state 方塊狀態。
     * @return 是任何麻將桌的組成方塊時為 true。
     */
    fun isTablePart(state: BlockState): Boolean

    /**
     * 找出組成方塊所屬桌子的控制點。
     *
     * @param world 方塊所在世界。
     * @param pos 組成方塊位置。
     * @param state 組成方塊狀態。
     * @return 控制點；不是組成方塊或控制點已不在時為 null。
     */
    fun controllerOf(world: ServerLevel, pos: BlockPos, state: BlockState): TableControllerRef?

    /**
     * 判斷指定位置是不是這張桌子的控制點。
     *
     * @param world 控制點所在世界。
     * @param controllerPos 控制方塊位置。
     * @param tableId 桌子 UUID。
     * @return 該位置有 UUID 相同的控制點時為 true。
     */
    fun isController(world: ServerLevel, controllerPos: BlockPos, tableId: Uuid): Boolean
}

/** 由世界中的方塊與方塊實體讀取桌子。 */
internal object WorldTableBlockLookup : TableBlockLookup {
    override fun isTablePart(state: BlockState): Boolean = state.block is MahjongTableStructureBlock

    override fun controllerOf(world: ServerLevel, pos: BlockPos, state: BlockState): TableControllerRef? {
        val block = state.block as? MahjongTableStructureBlock ?: return null
        val table = block.mahjongTableControllerPos(world, pos, state)?.let { MahjongTableLookup.find(world, it) } ?: return null
        return TableControllerRef(table.tableId, table.pos.immutable())
    }

    override fun isController(world: ServerLevel, controllerPos: BlockPos, tableId: Uuid): Boolean = MahjongTableLookup.find(world, controllerPos, tableId) != null
}

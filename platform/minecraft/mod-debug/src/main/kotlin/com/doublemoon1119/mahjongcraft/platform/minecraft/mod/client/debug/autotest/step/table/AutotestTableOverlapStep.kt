package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableStructure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import kotlin.uuid.Uuid

/**
 * 同一個 ID 的兩張桌子格位重疊時，拆掉舊桌只拆它自己的格子。
 *
 * - 內建桌與範例平桌各做一次。舊桌先放下並登記；新桌放在東邊兩格、沿用同一個 ID，蓋過舊桌東側一排格子後登記（最後登記的為準）。
 * - 以非玩家的方式拆掉舊桌西側的一格：舊桌其餘的格子都被拆掉，新桌拆之前完整、之後每一格不變，位置索引仍是新桌登記時的同一個項目。
 * - 權威狀態與呈現不受影響由單元測試涵蓋，這裡只看方塊與位置索引。
 * - 最後以 `/setblock` 取代新桌的控制方塊，整張桌子都被拆掉，不留給之後的步驟。
 */
internal object AutotestTableOverlapStep : AutotestStep {
    override val id: String = "table-overlap"

    override suspend fun run(context: AutotestContext) {
        if (!context.teleport(x = FLAT.x + 1.5, y = FLAT.y.toDouble(), z = FLAT.z - 5.5, yaw = 0f, pitch = 30f)) return
        if (!checkOverlap(context, name = "built-in table", blockId = BUILT_IN_TABLE, controller = BUILT_IN, cells = ::builtInCells)) return
        checkOverlap(context, name = "example flat table", blockId = FLAT_TABLE, controller = FLAT, cells = ::flatCells)
    }

    /**
     * 放下舊桌與蓋過它東側一排的新桌，拆掉舊桌西側一格，確認新桌不受影響，再拆掉新桌。
     *
     * @param context 自動測試的環境。
     * @param name 檢查名稱中的桌子種類。
     * @param blockId 桌子的方塊 ID。
     * @param controller 舊桌的控制方塊位置。
     * @param cells 由控制方塊位置算出整張桌子的格子。
     * @return 每一項都成立時為 true。
     */
    private suspend fun checkOverlap(context: AutotestContext, name: String, blockId: String, controller: BlockPos, cells: (BlockPos) -> Set<BlockPos>): Boolean {
        val tableId = Uuid.random()
        val newController = controller.east(2)
        val old = place(context, tableId, blockId, controller) ?: return false
        if (!context.check("The old $name registers", old.location == locationOf(controller))) return false
        val current = place(context, tableId, blockId, newController) ?: return false
        if (!context.check("The overlapping $name registers last", current.location == locationOf(newController))) return false
        val result = context.onServer { server ->
            val level = server.overworld()
            val table = tableBlock(blockId)
            val newStates = cells(newController).associateWith(level::getBlockState)
            val newComplete = newStates.values.all { it.block === table }
            level.setBlock(controller.west(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
            val oldOnly = cells(controller) - cells(newController)
            listOf(
                newComplete,
                newStates.all { (pos, state) -> level.getBlockState(pos) == state },
                AutotestWorldServices.services(server).tableLocationRegistry.get(tableId) === current,
                oldOnly.all { pos -> level.getBlockState(pos).isAir },
            )
        }
        val passed = context.check("Removing the old $name keeps every cell and the location of the new one", result.all { it }, "new table complete, new cells kept, location, old cells removed: $result")
        if (!context.runCheckedCommand("setblock ${newController.x} ${newController.y} ${newController.z} minecraft:air")) return false
        val remaining = context.onServer { server -> cells(newController).filterNot { pos -> server.overworld().getBlockState(pos).isAir } }
        return context.check("Replacing the controller of the $name by command removes the whole table", remaining.isEmpty(), "remaining cells: $remaining") && passed
    }

    /**
     * 放下控制方塊、寫入 [tableId]，以放置流程補上其餘格子，等位置索引記下這個位置。
     *
     * @param context 自動測試的環境。
     * @param tableId 桌子 ID。
     * @param blockId 桌子的方塊 ID。
     * @param controller 控制方塊位置。
     * @return 登記後的位置索引項目；沒有在時限內登記時為 null。
     */
    private suspend fun place(context: AutotestContext, tableId: Uuid, blockId: String, controller: BlockPos): TableLocationEntry? {
        context.onServer { server ->
            val level = server.overworld()
            val state = tableBlock(blockId).defaultBlockState()
            level.setBlock(controller, state, Block.UPDATE_ALL)
            checkNotNull(level.getBlockEntity(controller) as? MahjongTableController).mahjongTableState.restore(
                tableId = tableId,
                presentationBusyUntilGameTime = 0L,
                continuingWinPresentationBusyUntilGameTime = 0L,
                presentedMatchId = null,
            )
            state.block.setPlacedBy(level, controller, state, null, ItemStack.EMPTY)
        }
        var entry: TableLocationEntry? = null
        val registered = context.waitUntil {
            entry = context.onServer { server -> AutotestWorldServices.services(server).tableLocationRegistry.get(tableId) }
            entry?.location == locationOf(controller)
        }
        return entry.takeIf { context.check("The table at $controller registers", registered, "location ${entry?.location}") }
    }

    /**
     * 以 ID 找出桌子的方塊。
     *
     * @param blockId 方塊 ID。
     * @return 方塊。
     */
    private fun tableBlock(blockId: String): Block = BuiltInRegistries.BLOCK.first { BuiltInRegistries.BLOCK.getKey(it).toString() == blockId }

    /** 內建桌朝北時的全部格子。 */
    private fun builtInCells(controller: BlockPos): Set<BlockPos> = MahjongTableStructure.placements(controller, Direction.NORTH).values.toSet()

    /** 範例平桌以中央為中心的 3×3 格子。 */
    private fun flatCells(center: BlockPos): Set<BlockPos> = (-1..1).flatMap { dx -> (-1..1).map { dz -> center.offset(dx, 0, dz) } }.toSet()

    /**
     * 主世界中一格的桌子位置。
     *
     * @param pos 方塊位置。
     * @return 桌子位置。
     */
    private fun locationOf(pos: BlockPos): TableLocation = TableLocation(OVERWORLD, pos.x, pos.y, pos.z)

    /** 內建桌舊桌的控制方塊位置，離其他步驟的桌子夠遠。 */
    private val BUILT_IN: BlockPos = BlockPos(40, -60, -12)

    /** 範例平桌舊桌的中央方塊位置。 */
    private val FLAT: BlockPos = BlockPos(40, -60, -20)

    /** 主世界的維度 ID。 */
    private const val OVERWORLD = "minecraft:overworld"

    /** 內建麻將桌的方塊 ID。 */
    private const val BUILT_IN_TABLE = "mahjongcraft:wooden_mahjong_table"

    /** 範例模組矮桌的方塊 ID。 */
    private const val FLAT_TABLE = "mahjongcraft_example:low_table"
}

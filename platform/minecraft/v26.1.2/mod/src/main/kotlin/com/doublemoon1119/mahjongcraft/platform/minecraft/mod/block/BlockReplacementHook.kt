package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTables
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.Container
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState

/**
 * 在方塊變成其他方塊時通知，不論用什麼方式取代。
 *
 * 這個版本的原版只在部分情況通知方塊與方塊實體：`/setblock`、`/fill` 與 `/clone` 取代方塊時都不通知。牌桌被這樣拆掉時仍要清理，
 * 所以由這裡通知。
 */
object BlockReplacementHook {
    /**
     * 伺服器上的方塊已換成另一種、方塊實體還沒移除時呼叫。
     *
     * @param level 所在世界。
     * @param pos 方塊位置。
     * @param oldState 原本的方塊狀態。
     * @param flags 原版設置方塊的選項。
     */
    @JvmStatic
    fun beforeBlockEntityRemoved(level: ServerLevel, pos: BlockPos, oldState: BlockState, @Block.UpdateFlags flags: Int) {
        val block = oldState.block
        if (block is MahjongEntityBlock) {
            block.beforeReplaced(oldState, level, pos)
            return
        }
        // 其他模組的牌桌從方塊實體的 `preRemoveSideEffects` 通知，原版略過它時代為呼叫，讓它和以其他方式移除時做同樣的清理。
        if (flags and Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS == 0) return
        val blockEntity = level.getBlockEntity(pos)
        if (blockEntity !is MahjongTableController) return
        // 容器的 `preRemoveSideEffects` 會掉出裡面的物品，而 `/clone` 搬移時物品已經複製到目的地，所以容器只通知牌桌移除。
        if (blockEntity is Container) MahjongTables.onControllerRemoved(level, pos) else blockEntity.preRemoveSideEffects(pos, oldState)
    }
}

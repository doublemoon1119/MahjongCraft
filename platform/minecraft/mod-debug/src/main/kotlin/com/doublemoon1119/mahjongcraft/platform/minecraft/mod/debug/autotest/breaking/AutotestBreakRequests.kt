package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer

/**
 * 自動測試的破壞要求追蹤，由版本轉接的 mixin 呼叫：
 * - 伺服器處理玩家動作、呼叫 `ServerPlayerGameMode.handleBlockBreakAction` 的前後（[open]、[close]、[clear]），只處理
 *   `START_DESTROY_BLOCK`；在呼叫端掛，載入器在那個方法開頭取消時也收得到結果。
 * - `handleBlockBreakAction` 的開頭（[shouldCancel]），讓測試模擬判斷之前的取消。
 */
internal object AutotestBreakRequests {
    /** 追蹤狀態。 */
    val tracker = BreakRequestTracker()

    /**
     * 開啟這次要求的範圍。
     *
     * @param listener 伺服器端連線處理者。
     * @param player 玩家。
     * @param pos 位置。
     * @param start 動作是否為 `START_DESTROY_BLOCK`。
     * @param sequence 預測序號。
     * @return 開啟時為 true。
     */
    @JvmStatic
    fun open(listener: Any, player: ServerPlayer, pos: BlockPos, start: Boolean, sequence: Int): Boolean = start && tracker.open(listener, sequence, player.uuid, pos.immutable())

    /**
     * 處理正常回傳：讀這時伺服器上的方塊並交出結果。
     *
     * @param level 玩家所在的世界。
     * @param pos 位置。
     */
    @JvmStatic
    fun close(level: ServerLevel, pos: BlockPos) {
        tracker.close(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).block).toString())
    }

    /** 關掉範圍。 */
    @JvmStatic
    fun clear() {
        tracker.clear()
    }

    /**
     * @param player 玩家。
     * @param pos 位置。
     * @param start 動作是否為 `START_DESTROY_BLOCK`。
     * @return 這次處理要在開頭取消時為 true。
     */
    @JvmStatic
    fun shouldCancel(player: ServerPlayer, pos: BlockPos, start: Boolean): Boolean = tracker.shouldCancel(player.connection, pos, start)
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid

/**
 * 逐 client tick 追蹤各桌的捨牌是否已經落到牌河，見 [DiscardSettlementState]。捨牌的標示與說明只在牌落定後顯示。
 *
 * @property stateStore 玩家看得到的桌況。
 */
class ClientDiscardSettlementTracker(
    private val stateStore: ClientMahjongStateStore,
) {
    /** 各桌捨牌的落定狀態。 */
    private val state = DiscardSettlementState<Vec3>()

    /**
     * 註冊 client tick 更新。要在讀取落定狀態的功能之前註冊。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onClientTickEnd(::tick)
    }

    /**
     * 判斷一張牌是否已經落到牌河。
     *
     * @param tableId 桌子。
     * @param matchId 牌所屬的場次。
     * @param tileId 牌。
     * @return 已經落定時為 true。
     */
    fun isSettled(tableId: Uuid, matchId: Uuid, tileId: Uuid): Boolean = state.isSettled(tableId, matchId, tileId)

    /**
     * 依各桌的牌河紀錄與牌實體更新落定狀態。
     *
     * @param client Minecraft client 狀態與當前世界。
     */
    private fun tick(client: Minecraft) {
        val tableIds = stateStore.gameTableIds()
        state.retainTables(tableIds)
        val tilesByTable = client.level?.entitiesForRendering()?.filterIsInstance<MahjongTileEntity>()?.groupBy { it.managedTableId }.orEmpty()
        tableIds.forEach { tableId ->
            val snapshot = stateStore.gameSnapshot(tableId) ?: return@forEach
            val matchId = stateStore.matchId(tableId) ?: return@forEach
            val tiles = tilesByTable[tableId].orEmpty().mapNotNull { tile -> tile.snapshotTileId(matchId)?.let { it to tile } }.toMap()
            val discardTileIds = snapshot.players.flatMapTo(mutableSetOf()) { player -> player.discardPile.entries.map { it.tile.id } }
            state.update(
                tableId = tableId,
                matchId = matchId,
                discardTileIds = discardTileIds,
                positionOf = { tileId -> tiles[tileId]?.position() },
                isMoving = { tileId -> tiles[tileId]?.animating == true },
            )
        }
    }
}

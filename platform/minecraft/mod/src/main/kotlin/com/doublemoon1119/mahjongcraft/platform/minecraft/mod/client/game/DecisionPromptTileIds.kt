package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongTileEntity
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 一張牌在目前決策提示裡的牌識別碼字串，與提示中的牌識別碼比對用。規則見 [promptTileIdOf]。
 *
 * @param tile 麻將牌實體。
 * @param stateStore 玩家可見的桌況。
 * @return 牌識別碼字串。牌不屬於提示所在的場地、不屬於那一場或沒有提示時為 null。
 */
internal fun ClientDecisionPromptStore.promptTileId(tile: MahjongTileEntity, stateStore: ClientMahjongStateStore): String? {
    val venueId = gameId ?: return null
    return promptTileIdOf(
        venueId = venueId,
        venueMatchId = stateStore.matchId(venueId),
        managedByGame = tile.managedByGame,
        tableId = tile.managedTableId,
        matchId = tile.managedMatchId,
        logicalTileId = tile.logicalTileId,
        entityId = tile.uuid.toKotlinUuid(),
    )
}

/**
 * 一張牌在決策提示裡的牌識別碼字串。
 *
 * - 管理中的牌：牌屬於提示所在的桌子，且屬於那張桌子快照的場次時，為邏輯牌識別碼。
 * - 自由放置的牌：提示所在的場地沒有對局（例如 debug 的決策預覽）時，為實體 UUID。
 *
 * @param venueId 提示所在的場地。
 * @param venueMatchId 場地快照的場次。沒有對局時為 null。
 * @param managedByGame 牌是否受對局管理。
 * @param tableId 牌所屬的桌子。
 * @param matchId 牌所屬的場次。
 * @param logicalTileId 牌的邏輯牌識別碼。
 * @param entityId 牌的實體 UUID。
 * @return 牌識別碼字串。不屬於提示的場地或那一場時為 null。
 */
internal fun promptTileIdOf(
    venueId: Uuid,
    venueMatchId: Uuid?,
    managedByGame: Boolean,
    tableId: Uuid?,
    matchId: Uuid?,
    logicalTileId: Uuid?,
    entityId: Uuid,
): String? = when {
    managedByGame -> logicalTileId?.takeIf { tableId == venueId && venueMatchId != null && matchId == venueMatchId }?.toString()
    venueMatchId == null -> entityId.toString()
    else -> null
}

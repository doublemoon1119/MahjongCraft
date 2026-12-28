package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import kotlin.uuid.Uuid

/**
 * 一局開局時建牌牆、擲骰與發牌的呈現資料。第一局與之後各局相同。
 *
 * @property tableState 發牌完成後的桌況。立牌是整理後的最終牌序，與發牌順序分開。
 * @param wallStructure 牌牆組裝完成、尚未開門時的格位。有 [wallLayout] 時不可為 null。
 * @param wallLayout 牌牆開門後的實體排列。規則不砌實體牌牆時為 null。
 * @property revealedTileIds 牌牆建立當下就公開且正面朝上的牌。
 * @property dealOrderHandTileIdsBySeatIndex 按座位索引、依發牌順序排列的手牌識別碼。
 * @property dealBatchSizes 每一批發牌的張數。
 */
internal class RoundOpeningPresentation(
    private val tableState: TableState,
    wallStructure: Map<Uuid, TileWallPosition>?,
    wallLayout: TileWallPhysicalLayout?,
    private val revealedTileIds: Set<Uuid>,
    private val dealOrderHandTileIdsBySeatIndex: Map<Int, List<Uuid>>,
    private val dealBatchSizes: List<Int>,
) {
    /** 實體牌牆。沒有時為 null。 */
    private val wall: OpeningWallStructure? = wallLayout?.let { OpeningWallStructure(assemblyStructure = requireNotNull(wallStructure), layout = it) }

    /**
     * 依序排入牌牆、骰子與發牌。
     *
     * - 真實麻將先砌好牌牆才擲骰決定開門位置，平台依賴這個固定順序。
     * - 沒有實體牌牆時仍發布牌牆步驟，讓平台清除既有的牌張呈現。
     *
     * @param publisher 對局呈現發布器。
     * @param gameId 對局的場地。
     * @param matchId 這一場的場次。
     * @param openingGeneration 這一局所屬的開局世代。
     */
    fun publishTo(
        publisher: GamePresentationPublisher,
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
    ) {
        val openingDiceCounts = tableState.openingDiceRolls.map { it.dice.values.size }
        publisher.publishWallStructure(
            gameId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = tableState.roundSerial,
            wall = wall,
            dealerSeatIndex = tableState.dealerIndex,
            reservedWallTileIds = if (wall == null) emptySet() else tableState.reservedWallTiles.mapTo(mutableSetOf()) { it.id },
            openingDiceCounts = openingDiceCounts,
            revealedTileIds = revealedTileIds,
        )
        if (tableState.openingDiceRolls.isNotEmpty()) {
            publisher.publishOpeningRolls(
                gameId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                roundSerial = tableState.roundSerial,
                rolls = tableState.openingDiceRolls,
            )
        }
        publisher.publishInitialDeal(
            gameId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            tableState = tableState,
            handTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
            dealBatchSizes = dealBatchSizes,
            openingDiceCounts = openingDiceCounts,
        )
    }
}

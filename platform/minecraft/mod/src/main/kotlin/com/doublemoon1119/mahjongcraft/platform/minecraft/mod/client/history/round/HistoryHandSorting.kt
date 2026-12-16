package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.round

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayPlayerStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder

/**
 * 保存歷史牌面中各玩家的手牌排序偏好，並提供不修改來源資料的排序結果。
 *
 * 排序偏好以對局識別碼與玩家識別碼共同索引，預設為規則排序。因此同一玩家切換排序不會影響
 * 其他玩家，也不會把某場對局的顯示狀態帶到另一場對局。
 */
internal class HistoryHandSorting {
    /** 只存在本次瀏覽的對局與玩家排序選擇。 */
    private val sortedByPlayer = mutableMapOf<PreferenceKey, Boolean>()

    /**
     * 取得指定玩家目前是否使用規則排序。
     *
     * @param matchId 對局識別碼。
     * @param playerId 玩家識別碼。
     * @return 尚未切換時為 true。
     */
    fun isSorted(matchId: String, playerId: String): Boolean = sortedByPlayer[PreferenceKey(matchId, playerId)] ?: true

    /**
     * 切換指定玩家的手牌排序偏好。
     *
     * @param matchId 對局識別碼。
     * @param playerId 玩家識別碼。
     * @return 切換後是否使用規則排序。
     */
    fun toggle(matchId: String, playerId: String): Boolean {
        val key = PreferenceKey(matchId, playerId)
        val sorted = !(sortedByPlayer[key] ?: true)
        sortedByPlayer[key] = sorted
        return sorted
    }

    /**
     * 依規則排序手牌立牌，並保留最近摸牌的獨立欄位語意。
     *
     * 從 [HistoryReplayPlayerStateDto.handTiles] 排除 [HistoryReplayPlayerStateDto.lastDrawn] 的實體索引，使最近摸牌保留為獨立顯示。
     * 相同牌面的不同實體依來源順序穩定排序。目錄中找不到的索引排在有效牌之後。
     *
     * @param player 已驗證的玩家桌況。
     * @param catalog 同一筆歷史桌況的牌面目錄。
     * @param order 規則提供的牌面排序策略。為 null 時保留原本順序。
     * @return 不修改原始 DTO 的立牌索引列表。
     */
    fun orderedTiles(
        player: HistoryReplayPlayerStateDto,
        catalog: List<TileFaceViewDto>,
        order: TileOrder?,
    ): List<Int> {
        val standingTiles = player.handTiles.filterNot { it == player.lastDrawn }
        if (order == null) return standingTiles.toList()

        return standingTiles.withIndex().sortedWith { left, right ->
            val leftTile = catalog.getOrNull(left.value)?.tile?.toDomain()
            val rightTile = catalog.getOrNull(right.value)?.tile?.toDomain()
            when {
                leftTile == null && rightTile == null -> left.index.compareTo(right.index)
                leftTile == null -> 1
                rightTile == null -> -1
                else -> order.compare(leftTile, rightTile).takeIf { it != 0 } ?: left.index.compareTo(right.index)
            }
        }.map { it.value }
    }

    /**
     * 把玩家立著的手牌依規則排好，最近摸的牌不變。不使用排序偏好，例如牌譜回放一律排好。
     *
     * @param player 已驗證的玩家桌況。
     * @param catalog 同一筆歷史桌況的牌面目錄。
     * @param order 規則提供的牌面排序策略。
     * @return 手牌排好的玩家桌況。最近摸的牌原本也列在手牌中時，排在最後。
     */
    fun sortedPlayer(
        player: HistoryReplayPlayerStateDto,
        catalog: List<TileFaceViewDto>,
        order: TileOrder,
    ): HistoryReplayPlayerStateDto {
        val drawn = player.lastDrawn?.takeIf { it in player.handTiles }
        return player.copy(handTiles = orderedTiles(player, catalog, order) + listOfNotNull(drawn))
    }

    /**
     * 對局與玩家的顯示偏好鍵。
     *
     * @property matchId 對局識別碼。
     * @property playerId 玩家身分或穩定初始座位鍵。
     */
    private data class PreferenceKey(
        val matchId: String,
        val playerId: String,
    )
}

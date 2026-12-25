package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import kotlin.uuid.Uuid

/**
 * 一場對局最後呈現到桌上的內容，讀檔後與權威狀態比較，一致時接手存檔中的桌上實體。
 *
 * @property matchId 場次。
 * @property openingGeneration 開局世代。
 * @property tableState 呈現的桌況，以桌況的保存格式編碼。
 * @property arrangement 呈現的擺放，之後的步驟以它為基準。發布器沒有擺放時為 null。
 * @property presentationKey 這一場一次性表演的識別碼。這一場還沒有表演時為 null。
 */
data class PresentedTableRecord(
    val matchId: Uuid,
    val openingGeneration: Long,
    val tableState: String,
    val arrangement: List<ArrangedTile>?,
    val presentationKey: Uuid?,
) {
    /**
     * 重擺 [game] 的桌面時，可以沿用手牌順序的擺放。
     *
     * @param game 場地目前的對局。
     * @return 以牌索引的擺放。不是同一場的同一開局，或存檔時沒有擺放時為 null。
     */
    fun arrangementFor(game: Game): Map<Uuid, ArrangedTile>? = arrangement
        ?.takeIf { matchId == game.matchId && openingGeneration == game.openingGeneration }
        ?.associateBy { it.tileId }
}

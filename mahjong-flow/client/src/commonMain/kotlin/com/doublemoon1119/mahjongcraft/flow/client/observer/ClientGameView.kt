package com.doublemoon1119.mahjongcraft.flow.client.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlin.uuid.Uuid

/**
 * 用戶端收到的一張桌子的對局內容。
 *
 * @property matchId 這份內容所屬的場次。
 * @property openingGeneration 這份內容所屬的開局世代。
 * @property config 這一場的設定。
 * @property game 依觀看政策裁切過的對局快照。
 * @property aiPlayerIds 由 AI 操控的玩家，依收到的順序，不重複。
 * @property handReadiness 只向該局參與者本人公開的目前手牌分析。沒有時為 null。
 * @property spectatorHandAnalysis 只向看得到各家手牌的旁觀者公開的各家聽牌與放銃牌。沒有時為 null。
 */
data class ClientGameView(
    val matchId: Uuid,
    val openingGeneration: Long,
    val config: GameConfig,
    val game: TableStateSnapshot,
    val aiPlayerIds: List<Uuid>,
    val handReadiness: HandReadinessSnapshot?,
    val spectatorHandAnalysis: SpectatorHandAnalysis?,
) {
    /**
     * 依牌 UUID 索引的快照中的牌：牌山、手牌、副露、牌河與移出的牌。
     *
     * 已按讀取者裁切的牌直接沿用，不重新授權或強制公開牌面。已公開但仍在手牌中的牌（例如等待搶和的宣告牌）對其他觀察者
     * 是隱藏的手牌，排在後面以公開的牌面覆蓋。
     */
    val tilesById: Map<Uuid, IdentifiedTileSnapshot> by lazy {
        buildList {
            addAll(game.tileWall.tiles)
            game.players.forEach { player -> addAll(player.hand.standingTiles + listOfNotNull(player.hand.lastDrawn)) }
            game.players.forEach { player -> player.hand.melds.forEach { meld -> addAll(meld.tiles) } }
            game.players.forEach { player -> addAll(player.discardPile.entries.map { entry -> entry.tile }) }
            game.players.forEach { player -> addAll(player.setAsideTiles) }
        }.associateBy { it.id }
    }
}

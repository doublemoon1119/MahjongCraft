package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayPlayerStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import kotlin.uuid.Uuid

/** 從牌面算出各家聽的牌，供沒有記下 [ReplayHandAnalysis] 的牌譜使用。只看手牌的組成，不知道剩餘張數、振聽與和牌資格。 */
object HistoryReplayWaits {
    /**
     * 各家聽的牌。無法計算的玩家不列出。玩家剛摸進一張牌時，依摸牌前的手牌計算。
     *
     * 玩家公開的狀態是一個選項時，和牌可能還受這個選擇限制，例如川麻的定缺。只看手牌會列錯，所以不列出這些玩家。
     *
     * @param state 牌面。
     * @param module 這場對局的規則模組。
     * @param indicators 依座位的公開狀態。
     * @return 依座位的聽牌，沒有聽牌的座位不列出。本局已經結束或規則不提供手牌分析時為空。
     */
    fun of(state: HistoryRoundStateDto, module: MahjongRuleModule<*>, indicators: Map<Int, List<PublicPlayerIndicator>>): Map<Int, List<Tile>> {
        if (state.outcome != null || module.createDiscardReadinessAnalyzer() == null) return emptyMap()
        val calculator = module.createShantenCalculator()
        return state.players.withIndex().mapNotNull { (seat, player) ->
            if (player.initialSeatIndex in state.finishedPlayerSeats) return@mapNotNull null
            if (indicators[seat].orEmpty().any { it.indicatorValue is PublicPlayerIndicatorValue.Option }) return@mapNotNull null
            val result = runCatching { calculator.calculate(hand(state, player)) }.getOrNull() as? ShantenResult.Tenpai
            result?.winningTiles?.takeIf { it.isNotEmpty() }?.let { seat to it }
        }.toMap()
    }

    /**
     * 還原一家摸牌前的手牌。
     *
     * @param state 牌面。
     * @param player 這一家。
     * @return 手牌。
     */
    private fun hand(state: HistoryRoundStateDto, player: HistoryReplayPlayerStateDto): Hand {
        val tiles = { indexes: List<Int> -> indexes.map { IdentifiedTile(id = Uuid.fromLongs(0L, it.toLong()), tile = state.tileCatalog[it].tile.toDomain()) } }
        return Hand(
            tiles = tiles(player.handTiles),
            melds = player.melds.map { meld ->
                val meldTiles = tiles(meld.tiles)
                Meld(
                    type = meld.type.toDomain(),
                    tiles = meldTiles,
                    sourceTile = meld.sourceTile?.let { meldTiles[meld.tiles.indexOf(it)] },
                    sourceDirection = meld.sourceDirection?.toDomain() ?: RelativeDirection.Self,
                    publiclyRevealedTileIds = tiles(meld.publiclyRevealedTileIds.toList()).mapTo(mutableSetOf()) { it.id },
                    faceDownTileIds = tiles(meld.faceDownTileIds.toList()).mapTo(mutableSetOf()) { it.id },
                )
            },
        )
    }
}

package com.doublemoon1119.mahjongcraft.flow.server.game.policy

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.visibleTilesOutsideDrawPool
import kotlin.uuid.Uuid

/**
 * 只為對局參與者本人產生目前手牌分析，不向旁觀者公開。
 *
 * @property moduleRegistry 取得這一局規則模組的手牌分析器。
 * @property visibilityPolicy 產生參與者本人的桌況快照，剩餘張數只扣除其中看得到的牌。
 */
class HandReadinessVisibilityPolicy(
    private val moduleRegistry: MahjongModuleRegistry,
    private val visibilityPolicy: GameVisibilityPolicy,
) {
    /**
     * 取得參與者本人的手牌分析。本局已結算、整場已結束、本局已經和牌、未參與對局、規則未提供分析器或分析結果不存在時回傳 null。
     *
     * @param game 欲分析的權威遊戲。
     * @param observerId 欲查詢的玩家識別碼。
     * @return 玩家的手牌分析快照。無法提供分析時為 null。
     */
    fun snapshotFor(game: Game, observerId: Uuid): HandReadinessSnapshot? = snapshotFor(game, observerId) { visibilityPolicy.snapshotFor(game, observerId) }

    /**
     * 以呼叫端已依同一觀看政策裁切好的桌況取得參與者本人的手牌分析，不再裁切第二次。
     *
     * @param game 欲分析的權威遊戲。
     * @param observerId 欲查詢的玩家識別碼。
     * @param visibleSnapshot [observerId] 依觀看政策看到的桌況，必須由 [game] 裁切而來。
     * @return 玩家的手牌分析快照。無法提供分析時為 null。
     */
    fun snapshotFor(game: Game, observerId: Uuid, visibleSnapshot: TableStateSnapshot): HandReadinessSnapshot? = snapshotFor(game, observerId) { visibleSnapshot }

    /** 依 [visibleSnapshot] 提供的桌況分析，只在確定需要分析時才取得桌況。 */
    private inline fun snapshotFor(game: Game, observerId: Uuid, visibleSnapshot: () -> TableStateSnapshot): HandReadinessSnapshot? {
        // 本局結算期間與整場結束後（終局時本局結算已清除）都不提供分析。
        if (game.roundCompletion != null || game.isMatchOver) return null
        val player = game.tableState.players.firstOrNull { it.id == observerId } ?: return null
        // 和牌後本局仍繼續的規則中，已經和牌的玩家不再需要分析。
        if (observerId in game.tableState.finishedPlayerIds || player.actionHistory.any { it == GameAction.Tsumo || it is GameAction.Ron }) return null
        val module = moduleRegistry.getModule(game.tableState.config)
        val analyzer = module.createDiscardReadinessAnalyzer() ?: return null
        val analysis = analyzer.analyzeCurrentHand(
            tableState = game.tableState,
            player = player,
            visibleTiles = visibleSnapshot().visibleTilesOutsideDrawPool(module.createTileInterpretationPolicy()),
        ) ?: return null
        return HandReadinessSnapshot(module.id, analysis)
    }
}

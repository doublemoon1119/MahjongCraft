package com.doublemoon1119.mahjongcraft.flow.server.game.analysis

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 向看得到各家手牌的旁觀者提供各家聽的牌與會放銃的牌。
 *
 * - 對局中的玩家不論是否已經和牌都不會取得，房間沒有對旁觀者公開手牌時也不提供。
 * - 內容見 [TableHandAnalyzer]。
 *
 * @param moduleRegistry 取得這一局規則的手牌分析器與合法動作判定器。
 * @property visibilityPolicy 產生各家自己的桌況快照，剩餘張數只扣除其中看得到的牌。
 * @param componentRegistry 正式組件定義與純效果來源。
 */
@OptIn(ExperimentalAtomicApi::class)
class SpectatorHandAnalysisPolicy(
    moduleRegistry: MahjongModuleRegistry,
    private val visibilityPolicy: GameVisibilityPolicy,
    componentRegistry: ComponentRegistry,
) {
    /** 分析完整的桌況。 */
    private val analyzer = TableHandAnalyzer(moduleRegistry, componentRegistry)

    /** 最近一次分析的對局與結果。所有旁觀者的結果相同，同一份對局只分析一次。 */
    private val latest = AtomicReference<Pair<Game, SpectatorHandAnalysis>?>(null)

    /**
     * 取得旁觀者可以看到的分析。
     *
     * @param game 欲分析的權威遊戲。
     * @param observerId 觀察者。
     * @return 各家聽的牌與會放銃的牌。觀察者不能取得、本局已經結束或規則不提供手牌分析時為 null。
     */
    fun analysisFor(game: Game, observerId: Uuid): SpectatorHandAnalysis? {
        val revealed = game.flowConfig.spectatingPolicy == SpectatingPolicy.ENABLED && game.flowConfig.spectatorHandVisibility == SpectatorHandVisibility.REVEALED
        if (!revealed || game.tableState.players.any { it.id == observerId }) return null
        if (game.roundCompletion != null || game.isMatchOver) return null
        latest.load()?.let { (analyzed, analysis) -> if (analyzed === game) return analysis }
        val analysis = analyzer.analyze(game.tableState) { playerId -> visibilityPolicy.snapshotFor(game, playerId) } ?: return null
        latest.store(game to analysis)
        return analysis
    }
}

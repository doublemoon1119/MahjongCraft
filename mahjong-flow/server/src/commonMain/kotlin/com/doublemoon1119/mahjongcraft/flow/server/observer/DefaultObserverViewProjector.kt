package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.automaticControlSnapshotFor
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.conservativeSnapshotFor
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.facelessSnapshot
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 以觀看政策裁切對局、以房間快照呈現房間的預設投影。
 *
 * 對局依身分裁切：
 *
 * - [ObserverRole.SEATED]：參與者本人的內容，附帶規則選擇與手牌分析；對局尚未結束時另附本人的自動操作設定。
 * - [ObserverRole.SPECTATOR]：依對局的旁觀設定裁切。看得到各家手牌時附帶各家聽的牌與會放銃的牌。
 * - [ObserverRole.PUBLIC]：只有公開內容，不論對局的旁觀設定。
 *
 * 規則提供的程式碼拋出可隔離的失敗時，只降級失敗的那一部分，其餘照常提供；不可隔離的失敗照常往外傳：
 *
 * - 桌況裁切失敗：改用只含本人牌面與公開證據的保守桌況，規則選擇與各種手牌分析都不提供。[ObserverRole.PUBLIC] 改用沒有任何牌面的桌況。
 * - 規則選擇失敗：不提供規則選擇。
 * - 手牌分析失敗：不提供手牌分析。
 * - 旁觀者的各家手牌分析失敗：不提供這份分析。
 * - 自動操作設定失敗：不提供自動操作設定。
 *
 * @property visibilityPolicy 依觀察者裁切對局。
 * @property handReadinessVisibilityPolicy 以同一份裁切結果產生參與者本人的手牌分析。
 * @property spectatorHandAnalysisPolicy 產生旁觀者可以看到的各家手牌分析。
 * @property moduleRegistry 取得對局規則支援的自動操作。
 * @property failurePolicy 判斷規則程式碼的失敗能否隔離。
 * @property failureListener 降級時的通知。
 */
class DefaultObserverViewProjector(
    private val visibilityPolicy: GameVisibilityPolicy,
    private val handReadinessVisibilityPolicy: HandReadinessVisibilityPolicy,
    private val spectatorHandAnalysisPolicy: SpectatorHandAnalysisPolicy,
    private val moduleRegistry: MahjongModuleRegistry,
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureListener: ObserverViewProjectionFailureListener,
) : ObserverViewProjector {
    override fun project(venue: Any?, gameRevision: Long?, observerId: Uuid, role: ObserverRole): ObserverView {
        if (role == ObserverRole.NONE) return ObserverView.HIDDEN
        val base = when (venue) {
            is Game -> projectGame(venue, checkNotNull(gameRevision) { "A game needs its revision" }, observerId, role)
            is Room -> ObserverBase.Room(venue.toSnapshot(observerId))
            else -> ObserverBase.Vacant
        }
        val automaticControl = (venue as? Game)?.takeIf { role == ObserverRole.SEATED && !it.isMatchOver }?.let { game ->
            isolated(game, observerId) { game.automaticControlSnapshotFor(observerId, moduleRegistry) }
        }
        return ObserverView(base = base, automaticControl = automaticControl)
    }

    /** 依身分裁切對局，各部分失敗時分別降級。只有參與者本人才取得規則選擇與手牌分析。 */
    private fun projectGame(game: Game, revision: Long, observerId: Uuid, role: ObserverRole): ObserverBase.Game {
        val isSeated = role == ObserverRole.SEATED
        val isPublic = role == ObserverRole.PUBLIC
        val table = isolated(game, observerId) {
            if (isPublic) visibilityPolicy.publicSnapshotFor(game) else visibilityPolicy.snapshotFor(game, observerId)
        }
        return ObserverBase.Game(
            matchId = game.matchId,
            openingGeneration = game.openingGeneration,
            revision = revision,
            config = GameConfig(game.tableState.config, game.flowConfig),
            game = table ?: if (isPublic) game.facelessSnapshot() else game.conservativeSnapshotFor(observerId),
            ruleDecision = table?.takeIf { isSeated }?.let { isolated(game, observerId) { visibilityPolicy.ruleDecisionSnapshotFor(game, observerId) } },
            handReadinessAnalysis = table?.takeIf { isSeated }?.let { visible ->
                isolated(game, observerId) { handReadinessVisibilityPolicy.snapshotFor(game, observerId, visible) }
            },
            spectatorHandAnalysis = table?.takeIf { role == ObserverRole.SPECTATOR }?.let {
                isolated(game, observerId) { spectatorHandAnalysisPolicy.analysisFor(game, observerId) }
            },
            aiPlayerIds = game.aiPlayerIds,
        )
    }

    /** 執行規則提供的程式碼。可隔離的失敗通知後回傳 `null`，不可隔離的失敗往外傳。 */
    private inline fun <T : Any> isolated(game: Game, observerId: Uuid, block: () -> T?): T? = isolatedProjection(game, observerId, failurePolicy, failureListener, block)
}

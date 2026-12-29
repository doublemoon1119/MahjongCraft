package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.TableHandAnalyzer
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationRequestFactory
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.isolatedExtensionCall
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.publicTablePropTileFaces
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.ScatteredDiscardLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileLayoutProfileRegistry
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

/**
 * 牌譜保存時，依每份桌況寫下 [ReplayTableNotes]，算法與對局中擺牌、畫出本局資訊、玩家資訊與桌上物件時相同。
 *
 * @property moduleRegistry 依規則設定取得規則模組。
 * @property tileLayoutProfiles 規則的桌面牌位配置。
 * @property tablePropDescribers 規則的桌上物件描述。
 * @property roundInfoLines 規則的本局資訊內容。
 * @property componentRegistry 解析桌上物件公開牌面所用的牌張組件。
 * @property networkRegistries 寫出桌上物件牌面所用的網路資料登記。
 * @property failurePolicy 判斷規則的手牌分析丟出的失敗能否隔離。
 * @property failureReporter 記錄隔離的失敗。
 */
class ReplayTableNotesRecorder(
    private val moduleRegistry: MahjongModuleRegistry,
    private val tileLayoutProfiles: TableTileLayoutProfileRegistry,
    private val tablePropDescribers: TablePropDescriberRegistry,
    private val roundInfoLines: RoundInfoLineDisplayRegistry,
    private val componentRegistry: ComponentRegistry,
    private val networkRegistries: NetworkDtoRegistries,
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureReporter: ExtensionCallFailureReporter,
) : ReplayPresentationNotes {
    /** 裁切出各家自己看得到的牌，算剩餘張數時使用。 */
    private val visibility = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry)

    /** 分析各家的手牌。 */
    private val handAnalyzer = TableHandAnalyzer(moduleRegistry, componentRegistry)

    override fun notesFor(state: TableState): JsonObject? = notes(state).encode(networkRegistries)

    override fun notesFor(state: TableState, tileIndex: (Uuid) -> Int): JsonObject? = notes(state).copy(handAnalysis = handAnalysis(state, tileIndex)).encode(networkRegistries)

    /**
     * 算出一份桌況的擺放附註，不含需要局內牌索引的各家分析。
     *
     * @param state 交易完成後的權威桌況。
     * @return 擺放附註。
     */
    fun notes(state: TableState): ReplayTableNotes {
        val module = moduleRegistry.getModule(state.config)
        val current = state.physicalWallLayout?.placements?.values?.toSet().orEmpty()
        val reach = module.createPhysicalWallLayoutPolicy()?.roundReach(state).orEmpty()
        val scattered = tileLayoutProfiles.profileFor(module.id).discardArea == TableDiscardArea.SCATTERED
        val describer = tablePropDescribers.find(module.id)
        return ReplayTableNotes(
            extraWallReach = reach - current,
            scatterPatternSeed = if (scattered) ScatteredDiscardLayout.roundPatternSeed(state.id, state.roundSerial) else null,
            roundInfo = roundInfoLines.buildLines(module.id, state),
            tableInfo = roundInfoLines.buildTableLines(module.id, state),
            playerIndicators = state.players.withIndex().associate { (seat, player) -> seat to module.getPublicPlayerIndicators(state, player) }.filterValues { it.isNotEmpty() },
            tableProps = describer?.describe(state, publicTablePropTileFaces(state, module, componentRegistry)).orEmpty(),
            drawHandReveals = drawHandReveals(state),
            handAnalysis = null,
        )
    }

    /**
     * 分析各家聽的牌與會放銃的牌。規則的程式碼失敗時視為沒有分析，不中斷牌譜記錄。
     *
     * @param state 權威桌況。
     * @param tileIndex 取得一張牌的局內牌索引。
     * @return 分析。本局已經結束時沒有內容，規則不提供手牌分析或分析失敗時為 null。
     */
    private fun handAnalysis(state: TableState, tileIndex: (Uuid) -> Int): ReplayHandAnalysis? {
        if (state.turnPhase is TurnPhase.RoundOver) return ReplayHandAnalysis(readiness = emptyMap(), dealInTiles = emptySet())
        val analysis = isolatedExtensionCall(
            failurePolicy = failurePolicy,
            failureReporter = failureReporter,
            extensionPoint = "hand analysis for replays",
            registrationId = moduleRegistry.getModule(state.config).id,
            fallback = { null },
        ) { handAnalyzer.analyze(state) { playerId -> visibility.playerSnapshotFor(state, playerId) } } ?: return null
        return ReplayHandAnalysis(
            readiness = state.players.withIndex().mapNotNull { (seat, player) -> analysis.readiness[player.id]?.let { seat to it.analysis } }.toMap(),
            dealInTiles = analysis.dealInTileIds.mapTo(mutableSetOf(), tileIndex),
        )
    }

    /**
     * 流局（包含途中流局）結束時各座位的手牌是否公開，與對局中的流局演出相同。本局先胡牌退場的座位不列出。
     *
     * @param state 權威桌況。
     * @return 依座位的公開與否。不是流局結束的桌況為空。
     */
    private fun drawHandReveals(state: TableState): Map<Int, Boolean> {
        val conclusion = (state.turnPhase as? TurnPhase.RoundOver)?.conclusion
        if (conclusion !is RoundConclusion.ExhaustiveDraw && conclusion !is RoundConclusion.AbortiveDraw) return emptyMap()
        val revealed = ExhaustiveDrawSettlementPresentationRequestFactory.revealedHandPlayerIds(state, state.revealedHandSettlements)
        return state.players.withIndex()
            .filter { (_, player) -> player.id !in state.finishedPlayerIds }
            .associate { (seat, player) -> seat to (player.id in revealed) }
    }
}

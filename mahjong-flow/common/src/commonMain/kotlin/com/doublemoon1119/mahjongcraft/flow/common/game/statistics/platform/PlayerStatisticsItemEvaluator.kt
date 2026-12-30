package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsAction
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsMatchResult
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWin
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.uuid.Uuid

/**
 * 依登記的項目，把動作、和牌與最終結果換成 [StatisticsContribution]。進行中的對局與牌譜使用同一份計算。
 *
 * @property registry 登記的項目。
 * @property failurePolicy 判斷規則的失敗能否隔離。
 * @property failureReporter 接收已隔離的失敗。
 */
@MahjongCraftPlatformApi
class PlayerStatisticsItemEvaluator(
    private val registry: PlayerStatisticsItemRegistry,
    private val failurePolicy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default,
    private val failureReporter: PlayerStatisticsItemFailureReporter = PlayerStatisticsItemFailureReporter.NONE,
) {
    /**
     * 取得一個規則全部項目的累計方式。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 以項目 ID 索引的累計方式，依顯示順序排列。
     */
    fun kindsOf(ruleModuleId: String): Map<String, PlayerStatisticsItemKind> = registry.kindsOf(ruleModuleId)

    /**
     * 計算一個已成立的動作。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param playerId 執行動作的玩家。
     * @param roundSerial 所在的局。
     * @param action 動作。
     * @return 列入的項目。
     */
    internal fun onAction(ruleModuleId: String, playerId: Uuid, roundSerial: Int, action: StatisticsAction): List<StatisticsContribution> = evaluate<PlayerStatisticsItem.RoundShare>(ruleModuleId, playerId, roundSerial) { item -> 1.takeIf { item.counts(action) } }

    /**
     * 計算一次和牌。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param playerId 和牌的玩家。
     * @param roundSerial 所在的局。
     * @param win 和牌內容。
     * @return 列入的項目。
     */
    internal fun onWin(ruleModuleId: String, playerId: Uuid, roundSerial: Int, win: StatisticsWin): List<StatisticsContribution> = evaluate<PlayerStatisticsItem.WinAverage>(ruleModuleId, playerId, roundSerial) { item -> item.amount(win) }

    /**
     * 計算打完的對局中每位玩家的最終結果。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param ruleConfig 這場對局的規則設定。
     * @param reasonId 整場結束原因識別碼。
     * @param result 最終名次與分數。
     * @return 列入的項目。
     */
    fun onMatchCompleted(
        ruleModuleId: String,
        ruleConfig: MahjongRuleConfig,
        reasonId: String,
        result: MatchStatisticsEnding.Completed,
    ): List<StatisticsContribution> = result.finalRanksByPlayerId.flatMap { (playerId, rank) ->
        val matchResult = StatisticsMatchResult(
            reasonId = reasonId,
            ruleConfig = ruleConfig,
            finalRank = rank,
            finalScore = result.finalScoresByPlayerId.getValue(playerId),
        )
        evaluate<PlayerStatisticsItem.MatchShare>(ruleModuleId, playerId, result.roundCount - 1) { item -> 1.takeIf { item.counts(matchResult) } }
    }

    /**
     * 逐一計算一種項目，隔離規則的失敗。
     *
     * @param T 項目種類。
     * @param ruleModuleId 規則模組 ID。
     * @param playerId 玩家。
     * @param roundSerial 所在的局。
     * @param amount 取得項目的數值。不列入時為 null。
     * @return 列入的項目。
     */
    private inline fun <reified T : PlayerStatisticsItem> evaluate(
        ruleModuleId: String,
        playerId: Uuid,
        roundSerial: Int,
        amount: (T) -> Int?,
    ): List<StatisticsContribution> = registry.itemsOf(ruleModuleId).filterIsInstance<T>().mapNotNull { item ->
        val counted = try {
            amount(item)
        } catch (cause: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
            failureReporter.itemFailed(ruleModuleId, item.id, cause)
            null
        }
        counted?.let { StatisticsContribution(playerId = playerId, itemId = item.id, roundSerial = roundSerial, amount = it) }
    }
}

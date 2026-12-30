package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsAction
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsMatchResult
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWin
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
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
    internal fun onWin(ruleModuleId: String, playerId: Uuid, roundSerial: Int, win: StatisticsWin): List<StatisticsContribution> = evaluate<PlayerStatisticsItem.WinAverage>(ruleModuleId, playerId, roundSerial) { item -> item.amount(win) } +
        evaluate<PlayerStatisticsItem.WinCount>(ruleModuleId, playerId, roundSerial) { item -> 1.takeIf { item.counts(win) } }

    /**
     * 取得一個規則累計的和牌條目所在的詳情欄位。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 詳情欄位 ID。這個規則不累計和牌條目時為 null。
     */
    fun patternFieldIdOf(ruleModuleId: String): String? = registry.definitionOf(ruleModuleId).winPatterns?.detailFieldId

    /**
     * 記下一次和牌的內容，用來選出最大的和牌與累計和牌條目。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param playerId 和牌的玩家。
     * @param win 和牌內容。
     * @param hand 以和牌的大小建立和牌的牌面與詳情。
     * @return 和牌內容。
     */
    internal fun recordWin(ruleModuleId: String, playerId: Uuid, win: StatisticsWin, hand: (size: Int) -> StatisticsWonHand): StatisticsWinRecord {
        val definition = registry.definitionOf(ruleModuleId)
        val patterns = definition.winPatterns
        return StatisticsWinRecord(
            playerId = playerId,
            patternIds = win.detailFields.filter { it.id == patterns?.detailFieldId }.flatMap { field -> field.entries.map { it.id } }.toSet() - patterns?.excludedEntryIds.orEmpty(),
            hand = hand(isolated(ruleModuleId, WIN_SIZE) { definition.winSize(win) } ?: win.points),
        )
    }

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
        isolated(ruleModuleId, item.id) { amount(item) }?.let { StatisticsContribution(playerId = playerId, itemId = item.id, roundSerial = roundSerial, amount = it) }
    }

    /**
     * 執行規則的判斷，隔離並回報失敗。
     *
     * @param T 判斷的結果。
     * @param ruleModuleId 規則模組 ID。
     * @param itemId 回報失敗時的項目 ID。
     * @param judge 規則的判斷。
     * @return 判斷的結果。失敗時為 null。
     */
    private inline fun <T : Any> isolated(ruleModuleId: String, itemId: String, judge: () -> T?): T? = try {
        judge()
    } catch (cause: Throwable) {
        if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
        failureReporter.itemFailed(ruleModuleId, itemId, cause)
        null
    }

    private companion object {
        /** 回報判斷和牌大小失敗時的項目 ID。 */
        val WIN_SIZE = MahjongCraftMetadata.id("statistics/win_size")
    }
}

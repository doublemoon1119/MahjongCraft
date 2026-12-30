package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withSmallInterface
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 對局數據畫面：以指令開啟，依規則與對手篩選，並在小視窗與沒有符合的對局時截圖。
 *
 * 直接在伺服器的對局數據資料庫加入本機玩家的對局，數字固定，不必真的打完很多場。
 */
internal object AutotestStatisticsStep : AutotestStep {
    override val id: String = "statistics"

    override suspend fun run(context: AutotestContext) {
        val attached = AutotestWorldServices.runtime().services.matchStatistics.store != null
        if (!context.check("The statistics database is attached", attached)) return
        context.client.setScreen(null)
        try {
            store().importCompleted(matches(context.playerId()))
            screens().openFromCommand()
            if (!context.awaitMatches("The statistics list the played rules", RIICHI, matchCount = null)) return
            if (!context.show(RIICHI, StatisticsHumanFilterDto.ALL, minimum = RIICHI_RANKS.size)) return
            context.screenshot("statistics-riichi")
            context.withSmallInterface { context.screenshot("statistics-small") }
            if (!context.show(THREE_PLAYER_RIICHI, StatisticsHumanFilterDto.ALL, minimum = THREE_PLAYER_RANKS.size)) return
            context.screenshot("statistics-three-player")
            if (!context.show(THREE_PLAYER_RIICHI, StatisticsHumanFilterDto.HUMANS_ONLY, minimum = 0)) return
            context.screenshot("statistics-no-match")
        } finally {
            context.client.setScreen(null)
        }
    }

    /**
     * 改變條件並確認對局數與伺服器的資料庫相同。
     *
     * @param rule 規則模組 ID。
     * @param humans 對手篩選。
     * @param minimum 至少應有的對局數。為 0 時不應該有對局。
     * @return 顯示預期的對局數時為 true。
     */
    private suspend fun AutotestContext.show(rule: String, humans: StatisticsHumanFilterDto, minimum: Int): Boolean {
        val stored = store().readStatistics(playerId(), PlayerStatisticsQuery(ruleModuleId = rule, humans = humans.toDomain())).matchCount
        if (!check("The database has the added matches", if (minimum == 0) stored == 0 else stored >= minimum, "$stored of $minimum")) return false
        if (!check("The statistics accept $rule and $humans", screens().automationFilter(ruleModuleId = rule, humans = humans, recentOnly = false))) return false
        return awaitMatches("The statistics show $stored matches of $rule with $humans", rule, stored)
    }

    /**
     * 等到對局數據載入並檢查內容。
     *
     * @param what 檢查的內容。
     * @param rule 應該打過的規則。
     * @param matchCount 預期的對局數。不檢查時為 null。
     * @return 符合時為 true。
     */
    private suspend fun AutotestContext.awaitMatches(what: String, rule: String, matchCount: Int?): Boolean {
        val loaded = awaitOutcome("the player statistics") {
            screens().automationResponse()?.let { AutotestWaitOutcome.Ready(it) } ?: AutotestWaitOutcome.Pending("The statistics are loading")
        }
        val response = (loaded as? AutotestWaitResult.Ready)?.value
        val shown = response?.statistics?.matchCountByRank?.values?.sum()
        return check(what, response != null && rule in response.playedRuleModuleIds && (matchCount == null || shown == matchCount && response.ruleModuleId == rule), "$loaded")
    }

    /** @return 本機玩家的識別碼。 */
    private fun AutotestContext.playerId(): Uuid = checkNotNull(client.player).uuid.toKotlinUuid()

    /** @return 伺服器的對局數據資料庫。 */
    private fun store(): MatchStatisticsStore = checkNotNull(AutotestWorldServices.runtime().services.matchStatistics.store)

    /**
     * 本機玩家打完的對局：四人日麻與三人日麻，同桌都有 AI。
     *
     * @param playerId 本機玩家。
     * @return 對局數據。
     */
    private fun matches(playerId: Uuid): List<CompletedMatchStatistics> = RIICHI_RANKS.mapIndexed { index, rank -> match(playerId, RIICHI, playerCount = 4, rank = rank, age = index) } +
        THREE_PLAYER_RANKS.mapIndexed { index, rank -> match(playerId, THREE_PLAYER_RIICHI, playerCount = 3, rank = rank, age = index) }

    /**
     * 建立一場對局的對局數據。
     *
     * @param playerId 本機玩家。
     * @param rule 規則模組 ID。
     * @param playerCount 玩家人數。
     * @param rank 本機玩家的名次。
     * @param age 由近到遠的順序。
     * @return 對局數據。
     */
    private fun match(playerId: Uuid, rule: String, playerCount: Int, rank: Int, age: Int) = CompletedMatchStatistics(
        matchId = Uuid.random(),
        ruleModuleId = rule,
        endedAtEpochMillis = NEWEST_END - age,
        playerCount = playerCount,
        roundCount = ROUNDS,
        players = listOf(
            element = PlayerMatchStatistics(
                playerId = playerId,
                wonRoundCount = playerCount - rank + 1,
                selfDrawnRoundCount = 1,
                dealtInRoundCount = rank - 1,
                finalRank = rank,
                finalScore = 0,
                items = items(rule, wins = playerCount - rank + 1),
            ),
        ),
    )

    /**
     * 一場對局中各統計項目的累計。
     *
     * @param rule 規則模組 ID。
     * @param wins 和牌的局數。
     * @return 以項目 ID 索引的累計。
     */
    private fun items(rule: String, wins: Int): Map<String, PlayerStatisticsItemCount> = GlobalContext.get().get<PlayerStatisticsItemRegistry>().itemsOf(rule).associate { item ->
        item.id to when (item) {
            is PlayerStatisticsItem.RoundShare -> PlayerStatisticsItemCount(total = 3, base = ROUNDS.toLong())
            is PlayerStatisticsItem.WinAverage -> PlayerStatisticsItemCount(total = wins * AVERAGE_VALUE, base = wins.toLong())
            is PlayerStatisticsItem.MatchShare -> PlayerStatisticsItemCount(total = 0, base = 1)
        }
    }

    /** @return 對局數據畫面的入口。 */
    private fun screens(): PlayerStatisticsScreenController = GlobalContext.get().get()

    /** 四人日麻的規則模組 ID。 */
    private const val RIICHI = "mahjongcraft:riichi"

    /** 三人日麻的規則模組 ID。 */
    private const val THREE_PLAYER_RIICHI = "mahjongcraft:riichi_three_player"

    /** 最近一場結束的 UTC 毫秒時間戳。 */
    private const val NEWEST_END = 1_700_000_000_000L

    /** 每場的局數。 */
    private const val ROUNDS = 10

    /** 平均項目每次和牌的數值。 */
    private const val AVERAGE_VALUE = 9L

    /** 四人日麻各場的名次，最近的在前。 */
    private val RIICHI_RANKS = listOf(1, 3, 2, 1, 4, 2, 2, 1, 3, 1, 4, 2)

    /** 三人日麻各場的名次，最近的在前。 */
    private val THREE_PLAYER_RANKS = listOf(2, 1, 3, 1)
}

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CommonStatisticsItems
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestMouse
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match.AutotestStatisticsStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics.PlayerStatisticsScreenController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInResourcePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiStatisticsItems
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 對局數據的宣傳圖：本機玩家打過幾十場日麻的數據，以預設外觀與內建主題各拍一張。
 *
 * - 直接在伺服器的對局數據資料庫加入固定的對局，並給予幾個進度作為徽章。
 * - 畫面背後是世界，拍攝前關掉桌上的面板。
 *
 * @property context 拍攝使用的環境。
 * @property interfaceShots 以本機玩家視角截圖。
 */
internal class ShowcaseStatistics(private val context: AutotestContext, private val interfaceShots: ShowcaseInterface) {
    /** 加入示範資料，拍預設外觀與內建主題。 */
    suspend fun shoot() {
        ShowcasePresentations.hide()
        val store = AutotestWorldServices.runtime().services.matchStatistics.store
        if (!context.check("The statistics database is attached", store != null) || store == null) return
        store.importCompleted(matches(checkNotNull(context.client.player).uuid.toKotlinUuid()))
        if (!BADGES.all { context.runCheckedCommand("advancement grant @s only mahjongcraft:$it") }) return
        if (!shootScreen("ui-statistics")) return
        val title = BuiltInResourcePack.WOODEN.title.string
        val theme = GlobalContext.get().get<ResourcePackSelection>().themes().find { it.title.string == title }
        if (!context.check("The built-in theme is listed", theme != null) || theme == null) return
        try {
            if (switchTheme(theme.id)) shootScreen("ui-statistics-theme")
        } finally {
            withContext(NonCancellable) { switchTheme(null) }
        }
    }

    /**
     * 開啟對局數據，選日麻後截圖，再關閉畫面。
     *
     * @param name 截圖名稱。
     * @return 拍到時為 true。
     */
    private suspend fun shootScreen(name: String): Boolean {
        val screens = GlobalContext.get().get<PlayerStatisticsScreenController>()
        context.client.setScreen(null)
        screens.openFromCommand()
        if (!context.check("The match data opens", context.waitUntil { screens.automationResponse() != null })) return false
        screens.automationFilter(ruleModuleId = RiichiRuleModuleIds.RIICHI, humans = StatisticsHumanFilterDto.ALL, recentOnly = false)
        val shown = context.waitUntil {
            screens.automationResponse()?.let { it.ruleModuleId == RiichiRuleModuleIds.RIICHI && it.statistics?.matchCountByRank?.values?.sum() == RANKS.size } == true
        }
        if (!context.check("The match data shows every demo match", shown, "${screens.automationResponse()}")) return false
        AutotestMouse.moveAway(context.client)
        context.waitTicks(SCREEN_SETTLE_TICKS)
        val captured = interfaceShots.shootOwnView(name)
        context.client.setScreen(null)
        return captured
    }

    /**
     * 更換主題並等資源載入完成。
     *
     * @param theme 主題的資源包識別碼。null 表示預設外觀。
     * @return 套用成功時為 true。
     */
    private suspend fun switchTheme(theme: String?): Boolean {
        context.client.setScreen(null)
        var result: ThemeSwitchResult? = null
        val started = GlobalContext.get().get<ThemeSwitcher>().switchTo(theme) { result = it }
        context.waitUntil { !started || result != null && context.client.overlay == null }
        return context.check("The theme changes to ${theme ?: "the default look"}", result == ThemeSwitchResult.APPLIED, "result $result")
    }

    /**
     * 示範的對局，名次見 [RANKS]。其他數字依名次與順序決定，合計後接近一般玩家的比例。
     *
     * @param playerId 本機玩家。
     * @return 對局數據，由近到遠。
     */
    private fun matches(playerId: Uuid): List<CompletedMatchStatistics> = RANKS.mapIndexed { age, rank ->
        val rounds = FEWEST_ROUNDS + age % ROUND_VARIATIONS
        val wins = WINS_BY_RANK[rank - 1]
        CompletedMatchStatistics(
            matchId = Uuid.random(),
            ruleModuleId = RiichiRuleModuleIds.RIICHI,
            endedAtEpochMillis = NEWEST_END - age,
            playerCount = PLAYER_COUNT,
            roundCount = rounds,
            players = listOf(
                element = PlayerMatchStatistics(
                    playerId = playerId,
                    wonRoundCount = wins,
                    selfDrawnRoundCount = wins / 2,
                    dealtInRoundCount = if (rank == PLAYER_COUNT) 2 else 1,
                    finalRank = rank,
                    finalScore = 0,
                    items = mapOf(
                        RiichiStatisticsItems.RIICHI_RATE to PlayerStatisticsItemCount(total = 2, base = rounds.toLong()),
                        CommonStatisticsItems.CALL_RATE to PlayerStatisticsItemCount(total = 3, base = rounds.toLong()),
                        RiichiStatisticsItems.WIN_POINTS to PlayerStatisticsItemCount(total = wins * (BASE_WIN_POINTS + age % ROUND_VARIATIONS * 100L), base = wins.toLong()),
                        CommonStatisticsItems.WIN_TURN to PlayerStatisticsItemCount(total = wins * WIN_TURN + age % 2, base = wins.toLong()),
                        RiichiStatisticsItems.YAKUMAN_WINS to PlayerStatisticsItemCount(total = if (age == YAKUMAN_AGE) 1 else 0, base = wins.toLong()),
                        RiichiStatisticsItems.BUSTED_RATE to PlayerStatisticsItemCount(total = if (rank == PLAYER_COUNT && age % 2 == 0) 1 else 0, base = 1),
                    ),
                    patternCounts = AutotestStatisticsStep.LARGE_YAKU.associate { RiichiWinSettlementIds.yaku(it) to 1 },
                    largestWin = if (age == LARGEST_AGE) AutotestStatisticsStep.largeWin() else null,
                ),
            ),
        )
    }

    private companion object {
        /** 作為徽章的進度，不含命名空間。 */
        val BADGES = listOf(
            "mahjong/first_place",
            "mahjong/hundred_wins",
            "mahjong/double_deal_in",
            "riichi/ippatsu",
            "riichi/thirty_ippatsu_wins",
            "riichi/nagashi_mangan",
            "riichi/yakuman",
            "riichi/yakuman/suuankou",
        )

        /** 每一場的名次，最近的在前。 */
        val RANKS = listOf(1, 2, 1, 3, 1, 2, 2, 1, 4, 2) + List(size = 5) { listOf(1, 2, 3, 2, 1, 4, 2, 3, 1, 2) }.flatten()

        /** 各名次的對局中和牌幾次，第一名在前。 */
        val WINS_BY_RANK = listOf(3, 2, 2, 1)

        /** 玩家人數，也是最後一名的名次。 */
        const val PLAYER_COUNT = 4

        /** 一場最少的局數。 */
        const val FEWEST_ROUNDS = 8

        /** 局數與打點有幾種變化。 */
        const val ROUND_VARIATIONS = 4

        /** 每次和牌的基本得分。 */
        const val BASE_WIN_POINTS = 6200L

        /** 每次和牌的巡數。 */
        const val WIN_TURN = 11L

        /** 和過役滿的對局，由近到遠的順序。 */
        const val YAKUMAN_AGE = 31

        /** 近期最大和牌所在的對局，由近到遠的順序。 */
        const val LARGEST_AGE = 2

        /** 最近一場結束的 UTC 毫秒時間戳。 */
        const val NEWEST_END = 1_700_000_000_000L

        /** 畫面打開後等介面穩定的刻數。 */
        const val SCREEN_SETTLE_TICKS = 20
    }
}

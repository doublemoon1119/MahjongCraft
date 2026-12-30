package com.doublemoon1119.mahjongcraft.rules.riichi.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWinPatterns
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType

/** 日麻的玩家統計項目，四人與三人日麻共用。 */
object RiichiStatisticsItems {
    /** 立直率：宣告過立直的局數占全部局數的比例。 */
    val RIICHI_RATE: String = MahjongCraftMetadata.id("riichi/statistics/riichi_rate")

    /** 平均打點：每次和牌得到的點數，不含本場與供託。 */
    val WIN_POINTS: String = MahjongCraftMetadata.id("riichi/statistics/win_points")

    /** 被飛率：對局因有人被飛而結束，而且自己的點數低於門檻的對局占全部對局的比例。 */
    val BUSTED_RATE: String = MahjongCraftMetadata.id("riichi/statistics/busted_rate")

    /** 役滿和牌次數：同一次和牌有多個役滿役種時算一次，不含累計役滿。 */
    val YAKUMAN_WINS: String = MahjongCraftMetadata.id("riichi/statistics/yakuman_wins")

    /** 只加翻數、不是役種的寶牌。 */
    val DORA_ENTRIES: Set<String> = setOf(RiichiYakuType.Dora, RiichiYakuType.UraDora, RiichiYakuType.AkaDora, RiichiYakuType.NukiDora).mapTo(mutableSetOf(), RiichiWinSettlementIds::yaku)

    /** 依顯示順序排列的項目。 */
    private val ALL: List<PlayerStatisticsItem> = listOf(
        PlayerStatisticsItem.RoundShare(RIICHI_RATE) { it.extensionActionId == RiichiGameAction.Riichi.id },
        PlayerStatisticsItem.WinAverage(WIN_POINTS) { it.points },
        PlayerStatisticsItem.WinCount(YAKUMAN_WINS) { it.quantity(fieldId = RiichiWinSettlementIds.YAKUMAN_TOTAL_FIELD, unitId = RiichiWinSettlementIds.YAKUMAN) != null },
        PlayerStatisticsItem.MatchShare(BUSTED_RATE) { result ->
            val threshold = result.ruleConfig.scoreConfig.bustThreshold
            result.reasonId == BuiltInMatchEndReasonIds.PLAYER_BUSTED && threshold != null && result.finalScore < threshold
        },
    )

    /**
     * 建立一個日麻規則的登記定義。寶牌不是役種，不列入役種的次數。
     *
     * @param ruleModuleId 四人或三人日麻的規則模組 ID。
     * @return 登記定義。
     */
    internal fun definition(ruleModuleId: String): PlayerStatisticsItemsDefinition = PlayerStatisticsItemsDefinition(
        ruleModuleId = ruleModuleId,
        items = ALL,
        winPatterns = StatisticsWinPatterns(detailFieldId = RiichiWinSettlementIds.YAKU_FIELD, excludedEntryIds = DORA_ENTRIES),
    )
}

package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/** 四川麻將圖鑑的分類、標籤與不適用原因。 */
internal object SichuanCatalogueKeys {
    /** 番種分類 ID。 */
    val FAN_CATEGORY_ID: String = MahjongCraftMetadata.id("sichuan/catalogue/category/fans")

    /** 番種分類名稱。 */
    const val FAN_CATEGORY: String = "mahjongcraft.sichuan.rule_catalogue.category.fans"

    /** 牌型番數標籤，依番數 0 到 4 排列。 */
    val FAN_VALUE_LABELS: List<String> = listOf(
        "mahjongcraft.sichuan.rule_catalogue.fan_value.0",
        "mahjongcraft.sichuan.rule_catalogue.fan_value.1",
        "mahjongcraft.sichuan.rule_catalogue.fan_value.2",
        "mahjongcraft.sichuan.rule_catalogue.fan_value.3",
        "mahjongcraft.sichuan.rule_catalogue.fan_value.4",
    )

    /** 加番項目的標籤。 */
    const val FAN_VALUE_PLUS_ONE: String = "mahjongcraft.sichuan.rule_catalogue.fan_value.plus_1"

    /** 直接以封頂計的標籤。 */
    const val FAN_VALUE_CAP: String = "mahjongcraft.sichuan.rule_catalogue.fan_value.cap"

    /** 這桌沒有開啟換三張。 */
    const val NO_EXCHANGE_UNAVAILABLE: String = "mahjongcraft.sichuan.rule_catalogue.unavailable.no_exchange"

    /** 這桌不定缺。 */
    const val VOID_SUIT_UNAVAILABLE: String = "mahjongcraft.sichuan.rule_catalogue.unavailable.void_suit"

    /** 這桌不限制放過和牌。 */
    const val PASSED_WIN_UNAVAILABLE: String = "mahjongcraft.sichuan.rule_catalogue.unavailable.passed_win"

    /** 這桌不承認七對。 */
    const val SEVEN_PAIRS_UNAVAILABLE: String = "mahjongcraft.sichuan.rule_catalogue.unavailable.seven_pairs"

    /** 這桌不算天胡、地胡。 */
    const val HEAVENLY_AND_EARTHLY_UNAVAILABLE: String = "mahjongcraft.sichuan.rule_catalogue.unavailable.heavenly_and_earthly"

    /** 這桌自摸加底，不加番。 */
    const val SELF_DRAW_FAN_UNAVAILABLE: String = "mahjongcraft.sichuan.rule_catalogue.unavailable.self_draw_fan"

    /** 每個番種的說明。 */
    val FAN_DESCRIPTIONS: Map<SichuanFanType, String> = mapOf(
        SichuanFanType.PLAIN to "mahjongcraft.sichuan.rule_catalogue.fan.plain.description",
        SichuanFanType.ALL_PUNGS to "mahjongcraft.sichuan.rule_catalogue.fan.all_pungs.description",
        SichuanFanType.FULL_FLUSH to "mahjongcraft.sichuan.rule_catalogue.fan.full_flush.description",
        SichuanFanType.SEVEN_PAIRS to "mahjongcraft.sichuan.rule_catalogue.fan.seven_pairs.description",
        SichuanFanType.TERMINALS_IN_ALL_SETS to "mahjongcraft.sichuan.rule_catalogue.fan.terminals_in_all_sets.description",
        SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS to "mahjongcraft.sichuan.rule_catalogue.fan.two_five_eight_all_pungs.description",
        SichuanFanType.FULL_FLUSH_ALL_PUNGS to "mahjongcraft.sichuan.rule_catalogue.fan.full_flush_all_pungs.description",
        SichuanFanType.FULL_FLUSH_SEVEN_PAIRS to "mahjongcraft.sichuan.rule_catalogue.fan.full_flush_seven_pairs.description",
        SichuanFanType.ROOT to "mahjongcraft.sichuan.rule_catalogue.fan.root.description",
        SichuanFanType.WIN_AFTER_KAN to "mahjongcraft.sichuan.rule_catalogue.fan.win_after_kan.description",
        SichuanFanType.WIN_ON_KAN_DISCARD to "mahjongcraft.sichuan.rule_catalogue.fan.win_on_kan_discard.description",
        SichuanFanType.ROBBING_KAN to "mahjongcraft.sichuan.rule_catalogue.fan.robbing_kan.description",
        SichuanFanType.LAST_TILE to "mahjongcraft.sichuan.rule_catalogue.fan.last_tile.description",
        SichuanFanType.SINGLE_WAIT_ON_LAST_TILE to "mahjongcraft.sichuan.rule_catalogue.fan.single_wait_on_last_tile.description",
        SichuanFanType.SELF_DRAW to "mahjongcraft.sichuan.rule_catalogue.fan.self_draw.description",
        SichuanFanType.HEAVENLY_WIN to "mahjongcraft.sichuan.rule_catalogue.fan.heavenly_win.description",
        SichuanFanType.EARTHLY_WIN to "mahjongcraft.sichuan.rule_catalogue.fan.earthly_win.description",
    )
}

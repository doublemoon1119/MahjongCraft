package com.doublemoon1119.mahjongcraft.rules.sichuan.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/** 四川麻將和牌結算詳情使用的穩定識別碼。 */
object SichuanWinSettlementIds {
    /** 番種與番數列表欄位。 */
    val FAN_FIELD: String = MahjongCraftMetadata.id("sichuan/win_settlement/fan")

    /** 計入付款的番數欄位，已套用封頂。 */
    val FAN_TOTAL_FIELD: String = MahjongCraftMetadata.id("sichuan/win_settlement/fan_total")

    /** 番數單位。 */
    val FAN_UNIT: String = MahjongCraftMetadata.id("sichuan/unit/fan")

    /** 每個番種的條目 ID。 */
    private val FAN_IDS: Map<SichuanFanType, String> = mapOf(
        SichuanFanType.PLAIN to MahjongCraftMetadata.id("sichuan/fan/plain"),
        SichuanFanType.ALL_PUNGS to MahjongCraftMetadata.id("sichuan/fan/all_pungs"),
        SichuanFanType.FULL_FLUSH to MahjongCraftMetadata.id("sichuan/fan/full_flush"),
        SichuanFanType.SEVEN_PAIRS to MahjongCraftMetadata.id("sichuan/fan/seven_pairs"),
        SichuanFanType.TERMINALS_IN_ALL_SETS to MahjongCraftMetadata.id("sichuan/fan/terminals_in_all_sets"),
        SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS to MahjongCraftMetadata.id("sichuan/fan/two_five_eight_all_pungs"),
        SichuanFanType.FULL_FLUSH_ALL_PUNGS to MahjongCraftMetadata.id("sichuan/fan/full_flush_all_pungs"),
        SichuanFanType.FULL_FLUSH_SEVEN_PAIRS to MahjongCraftMetadata.id("sichuan/fan/full_flush_seven_pairs"),
        SichuanFanType.ROOT to MahjongCraftMetadata.id("sichuan/fan/root"),
        SichuanFanType.WIN_AFTER_KAN to MahjongCraftMetadata.id("sichuan/fan/win_after_kan"),
        SichuanFanType.WIN_ON_KAN_DISCARD to MahjongCraftMetadata.id("sichuan/fan/win_on_kan_discard"),
        SichuanFanType.ROBBING_KAN to MahjongCraftMetadata.id("sichuan/fan/robbing_kan"),
        SichuanFanType.LAST_TILE to MahjongCraftMetadata.id("sichuan/fan/last_tile"),
        SichuanFanType.SINGLE_WAIT_ON_LAST_TILE to MahjongCraftMetadata.id("sichuan/fan/single_wait_on_last_tile"),
        SichuanFanType.SELF_DRAW to MahjongCraftMetadata.id("sichuan/fan/self_draw"),
        SichuanFanType.HEAVENLY_WIN to MahjongCraftMetadata.id("sichuan/fan/heavenly_win"),
        SichuanFanType.EARTHLY_WIN to MahjongCraftMetadata.id("sichuan/fan/earthly_win"),
    )

    /** 由條目 ID 反查番種。 */
    private val FAN_BY_ID: Map<String, SichuanFanType> = FAN_IDS.entries.associate { (type, id) -> id to type }

    /** 全部番種的條目 ID，依番種宣告順序排列。 */
    val ALL_FAN_IDS: List<String> = SichuanFanType.entries.map { FAN_IDS.getValue(it) }

    /**
     * 取得番種的條目 ID。
     *
     * @param type 番種。
     * @return 番種的 namespaced 條目 ID。
     */
    fun fan(type: SichuanFanType): String = FAN_IDS.getValue(type)

    /**
     * 由條目 ID 取得番種。
     *
     * @param id 條目 ID。
     * @return 對應的番種。不是番種的條目時為 null。
     */
    fun fanType(id: String): SichuanFanType? = FAN_BY_ID[id]
}

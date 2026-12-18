package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/** 四川麻將番種名稱的 translation key，放在 `mahjongcraft.sichuan.fan.` 底下。 */
object SichuanFanTranslationKeys {
    /** 番種名稱 key 的前綴。 */
    const val PREFIX: String = "mahjongcraft.sichuan.fan."

    /** 每個番種的名稱 key，依番種宣告順序排列。 */
    private val KEYS: Map<SichuanFanType, String> = mapOf(
        SichuanFanType.PLAIN to "mahjongcraft.sichuan.fan.plain",
        SichuanFanType.ALL_PUNGS to "mahjongcraft.sichuan.fan.all_pungs",
        SichuanFanType.FULL_FLUSH to "mahjongcraft.sichuan.fan.full_flush",
        SichuanFanType.SEVEN_PAIRS to "mahjongcraft.sichuan.fan.seven_pairs",
        SichuanFanType.TERMINALS_IN_ALL_SETS to "mahjongcraft.sichuan.fan.terminals_in_all_sets",
        SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS to "mahjongcraft.sichuan.fan.two_five_eight_all_pungs",
        SichuanFanType.FULL_FLUSH_ALL_PUNGS to "mahjongcraft.sichuan.fan.full_flush_all_pungs",
        SichuanFanType.FULL_FLUSH_SEVEN_PAIRS to "mahjongcraft.sichuan.fan.full_flush_seven_pairs",
        SichuanFanType.ROOT to "mahjongcraft.sichuan.fan.root",
        SichuanFanType.WIN_AFTER_KAN to "mahjongcraft.sichuan.fan.win_after_kan",
        SichuanFanType.WIN_ON_KAN_DISCARD to "mahjongcraft.sichuan.fan.win_on_kan_discard",
        SichuanFanType.ROBBING_KAN to "mahjongcraft.sichuan.fan.robbing_kan",
        SichuanFanType.LAST_TILE to "mahjongcraft.sichuan.fan.last_tile",
        SichuanFanType.SINGLE_WAIT_ON_LAST_TILE to "mahjongcraft.sichuan.fan.single_wait_on_last_tile",
        SichuanFanType.SELF_DRAW to "mahjongcraft.sichuan.fan.self_draw",
        SichuanFanType.HEAVENLY_WIN to "mahjongcraft.sichuan.fan.heavenly_win",
        SichuanFanType.EARTHLY_WIN to "mahjongcraft.sichuan.fan.earthly_win",
    )

    /** 結算條目 ID 對應的名稱 key。 */
    private val KEYS_BY_ENTRY_ID: Map<String, String> = KEYS.mapKeys { (type, _) -> SichuanWinSettlementIds.fan(type) }

    /** 全部番種名稱 key，語系檔必須剛好提供這些。 */
    val ALL: Set<String> = KEYS.values.toSet()

    /**
     * 取得番種的名稱 key。
     *
     * @param type 番種。
     * @return 名稱 key。
     */
    fun keyFor(type: SichuanFanType): String = KEYS.getValue(type)

    /**
     * 取得結算條目的名稱 key。
     *
     * @param entryId 結算條目 ID。
     * @return 名稱 key。不是四川麻將番種時為 null。
     */
    fun keyForEntry(entryId: String): String? = KEYS_BY_ENTRY_ID[entryId]
}

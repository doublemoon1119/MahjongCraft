package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType

/** 香港麻將番種名稱的 translation key，放在 `mahjongcraft.hongkong.fan.` 底下。 */
object HongKongFanTranslationKeys {
    /** 番種名稱 key 的前綴。 */
    const val PREFIX: String = "mahjongcraft.hongkong.fan."

    /** 每個番種的名稱 key，依番種宣告順序排列。 */
    private val KEYS: Map<HongKongFanType, String> = mapOf(
        HongKongFanType.BigFourWinds to "mahjongcraft.hongkong.fan.big_four_winds",
        HongKongFanType.SmallFourWinds to "mahjongcraft.hongkong.fan.small_four_winds",
        HongKongFanType.AllHonors to "mahjongcraft.hongkong.fan.all_honors",
        HongKongFanType.AllTerminals to "mahjongcraft.hongkong.fan.all_terminals",
        HongKongFanType.FourConcealedTriplets to "mahjongcraft.hongkong.fan.four_concealed_triplets",
        HongKongFanType.FourKongs to "mahjongcraft.hongkong.fan.four_kongs",
        HongKongFanType.HeavenlyHand to "mahjongcraft.hongkong.fan.heavenly_hand",
        HongKongFanType.EarthlyHand to "mahjongcraft.hongkong.fan.earthly_hand",
        HongKongFanType.ThirteenOrphans to "mahjongcraft.hongkong.fan.thirteen_orphans",
        HongKongFanType.ConsecutiveKongWin to "mahjongcraft.hongkong.fan.consecutive_kong_win",
        HongKongFanType.NineGates to "mahjongcraft.hongkong.fan.nine_gates",
        HongKongFanType.BigFlowerWin to "mahjongcraft.hongkong.fan.big_flower_win",
        HongKongFanType.FullFlush to "mahjongcraft.hongkong.fan.full_flush",
        HongKongFanType.BigThreeDragons to "mahjongcraft.hongkong.fan.big_three_dragons",
        HongKongFanType.HalfFlush to "mahjongcraft.hongkong.fan.half_flush",
        HongKongFanType.AllTriplets to "mahjongcraft.hongkong.fan.all_triplets",
        HongKongFanType.SmallThreeDragons to "mahjongcraft.hongkong.fan.small_three_dragons",
        HongKongFanType.SmallFlowerWin to "mahjongcraft.hongkong.fan.small_flower_win",
        HongKongFanType.AllSequences to "mahjongcraft.hongkong.fan.all_sequences",
        HongKongFanType.MixedTerminals to "mahjongcraft.hongkong.fan.mixed_terminals",
        HongKongFanType.DragonTriplet to "mahjongcraft.hongkong.fan.dragon_triplet",
        HongKongFanType.PrevailingWind to "mahjongcraft.hongkong.fan.prevailing_wind",
        HongKongFanType.SeatWind to "mahjongcraft.hongkong.fan.seat_wind",
        HongKongFanType.ConcealedHand to "mahjongcraft.hongkong.fan.concealed_hand",
        HongKongFanType.SelfDraw to "mahjongcraft.hongkong.fan.self_draw",
        HongKongFanType.KongReplacement to "mahjongcraft.hongkong.fan.kong_replacement",
        HongKongFanType.RobbingKong to "mahjongcraft.hongkong.fan.robbing_kong",
        HongKongFanType.LastWallTile to "mahjongcraft.hongkong.fan.last_wall_tile",
        HongKongFanType.FlowerSet to "mahjongcraft.hongkong.fan.flower_set",
        HongKongFanType.SeatFlower to "mahjongcraft.hongkong.fan.seat_flower",
        HongKongFanType.NoFlowers to "mahjongcraft.hongkong.fan.no_flowers",
    )

    /** 全部番種名稱 key，語系檔必須剛好提供這些。 */
    val ALL: Set<String> = KEYS.values.toSet()

    /**
     * 取得番種的名稱 key。
     *
     * @param type 番種。
     * @return 名稱 key。
     */
    fun keyFor(type: HongKongFanType): String = KEYS.getValue(type)

    /**
     * 取得結算條目的名稱 key。
     *
     * @param entryId 結算條目 ID。
     * @return 名稱 key。不是香港麻將番種時為 null。
     */
    fun keyForEntry(entryId: String): String? = HongKongWinSettlementIds.fanType(entryId)?.let(KEYS::getValue)
}

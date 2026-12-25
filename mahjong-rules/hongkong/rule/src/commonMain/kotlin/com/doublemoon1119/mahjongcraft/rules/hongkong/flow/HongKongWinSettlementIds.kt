package com.doublemoon1119.mahjongcraft.rules.hongkong.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType

/** 香港麻將食糊結算詳情使用的穩定識別碼。 */
object HongKongWinSettlementIds {
    /** 贏家亮出的花牌欄位。花糊時不含最後亮出的那張。 */
    val FLOWERS_FIELD: String = MahjongCraftMetadata.id("hongkong/win_settlement/flowers")

    /** 花糊時最後亮出的花牌欄位。 */
    val WINNING_FLOWER_FIELD: String = MahjongCraftMetadata.id("hongkong/win_settlement/winning_flower")

    /** 番種與番數列表欄位。 */
    val FAN_FIELD: String = MahjongCraftMetadata.id("hongkong/win_settlement/fan")

    /** 套用上限後的總番數欄位。 */
    val FAN_TOTAL_FIELD: String = MahjongCraftMetadata.id("hongkong/win_settlement/fan_total")

    /** 番數單位。 */
    val FAN_UNIT: String = MahjongCraftMetadata.id("hongkong/unit/fan")

    /** 每個番種的條目 ID。 */
    private val FAN_IDS: Map<HongKongFanType, String> = mapOf(
        HongKongFanType.BigFourWinds to MahjongCraftMetadata.id("hongkong/fan/big_four_winds"),
        HongKongFanType.SmallFourWinds to MahjongCraftMetadata.id("hongkong/fan/small_four_winds"),
        HongKongFanType.AllHonors to MahjongCraftMetadata.id("hongkong/fan/all_honors"),
        HongKongFanType.AllTerminals to MahjongCraftMetadata.id("hongkong/fan/all_terminals"),
        HongKongFanType.FourConcealedTriplets to MahjongCraftMetadata.id("hongkong/fan/four_concealed_triplets"),
        HongKongFanType.FourKongs to MahjongCraftMetadata.id("hongkong/fan/four_kongs"),
        HongKongFanType.HeavenlyHand to MahjongCraftMetadata.id("hongkong/fan/heavenly_hand"),
        HongKongFanType.EarthlyHand to MahjongCraftMetadata.id("hongkong/fan/earthly_hand"),
        HongKongFanType.ThirteenOrphans to MahjongCraftMetadata.id("hongkong/fan/thirteen_orphans"),
        HongKongFanType.ConsecutiveKongWin to MahjongCraftMetadata.id("hongkong/fan/consecutive_kong_win"),
        HongKongFanType.NineGates to MahjongCraftMetadata.id("hongkong/fan/nine_gates"),
        HongKongFanType.BigFlowerWin to MahjongCraftMetadata.id("hongkong/fan/big_flower_win"),
        HongKongFanType.FullFlush to MahjongCraftMetadata.id("hongkong/fan/full_flush"),
        HongKongFanType.BigThreeDragons to MahjongCraftMetadata.id("hongkong/fan/big_three_dragons"),
        HongKongFanType.HalfFlush to MahjongCraftMetadata.id("hongkong/fan/half_flush"),
        HongKongFanType.AllTriplets to MahjongCraftMetadata.id("hongkong/fan/all_triplets"),
        HongKongFanType.SmallThreeDragons to MahjongCraftMetadata.id("hongkong/fan/small_three_dragons"),
        HongKongFanType.SmallFlowerWin to MahjongCraftMetadata.id("hongkong/fan/small_flower_win"),
        HongKongFanType.AllSequences to MahjongCraftMetadata.id("hongkong/fan/all_sequences"),
        HongKongFanType.MixedTerminals to MahjongCraftMetadata.id("hongkong/fan/mixed_terminals"),
        HongKongFanType.DragonTriplet to MahjongCraftMetadata.id("hongkong/fan/dragon_triplet"),
        HongKongFanType.PrevailingWind to MahjongCraftMetadata.id("hongkong/fan/prevailing_wind"),
        HongKongFanType.SeatWind to MahjongCraftMetadata.id("hongkong/fan/seat_wind"),
        HongKongFanType.ConcealedHand to MahjongCraftMetadata.id("hongkong/fan/concealed_hand"),
        HongKongFanType.SelfDraw to MahjongCraftMetadata.id("hongkong/fan/self_draw"),
        HongKongFanType.KongReplacement to MahjongCraftMetadata.id("hongkong/fan/kong_replacement"),
        HongKongFanType.RobbingKong to MahjongCraftMetadata.id("hongkong/fan/robbing_kong"),
        HongKongFanType.LastWallTile to MahjongCraftMetadata.id("hongkong/fan/last_wall_tile"),
        HongKongFanType.FlowerSet to MahjongCraftMetadata.id("hongkong/fan/flower_set"),
        HongKongFanType.SeatFlower to MahjongCraftMetadata.id("hongkong/fan/seat_flower"),
        HongKongFanType.NoFlowers to MahjongCraftMetadata.id("hongkong/fan/no_flowers"),
    )

    /** 由條目 ID 反查番種。 */
    private val FAN_BY_ID: Map<String, HongKongFanType> = FAN_IDS.entries.associate { (type, id) -> id to type }

    /**
     * 取得番種的條目 ID。
     *
     * @param type 番種。
     * @return 番種的 namespaced 條目 ID。
     */
    fun fan(type: HongKongFanType): String = FAN_IDS.getValue(type)

    /**
     * 由條目 ID 取得番種。
     *
     * @param id 條目 ID。
     * @return 對應的番種。不是番種的條目時為 null。
     */
    fun fanType(id: String): HongKongFanType? = FAN_BY_ID[id]
}

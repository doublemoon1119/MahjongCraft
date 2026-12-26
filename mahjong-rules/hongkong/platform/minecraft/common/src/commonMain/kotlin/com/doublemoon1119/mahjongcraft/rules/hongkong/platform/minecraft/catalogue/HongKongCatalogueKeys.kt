package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType

/** 香港麻將圖鑑的分頁名稱、說明、牌例與不適用原因的翻譯鍵。 */
internal object HongKongCatalogueKeys {
    /** 每種番數的名稱，依番數由高到低排列，用作分頁名稱與條目標籤。 */
    val FAN_VALUES: Map<Int, String> = mapOf(
        10 to "mahjongcraft.hongkong.rule_catalogue.fan_value.10",
        7 to "mahjongcraft.hongkong.rule_catalogue.fan_value.7",
        5 to "mahjongcraft.hongkong.rule_catalogue.fan_value.5",
        3 to "mahjongcraft.hongkong.rule_catalogue.fan_value.3",
        1 to "mahjongcraft.hongkong.rule_catalogue.fan_value.1",
    )

    /** 這場對局沒有使用花牌。 */
    const val FLOWERS_UNAVAILABLE: String = "mahjongcraft.hongkong.rule_catalogue.unavailable.flowers"

    /** 這場對局使用花牌，不計門前清。 */
    const val CONCEALED_HAND_UNAVAILABLE: String = "mahjongcraft.hongkong.rule_catalogue.unavailable.concealed_hand"

    /** 「食糊條件」牌例的小標題。 */
    const val EXAMPLE_STANDARD: String = "mahjongcraft.hongkong.rule_catalogue.example.standard"

    /** 自摸的牌例說明。 */
    const val EXAMPLE_SELF_DRAW: String = "mahjongcraft.hongkong.rule_catalogue.example.self_draw"

    /** 天糊的牌例說明。 */
    const val EXAMPLE_HEAVENLY: String = "mahjongcraft.hongkong.rule_catalogue.example.heavenly"

    /** 地糊的牌例說明。 */
    const val EXAMPLE_EARTHLY: String = "mahjongcraft.hongkong.rule_catalogue.example.earthly"

    /** 槓上槓自摸的牌例說明。 */
    const val EXAMPLE_CONSECUTIVE_KONGS: String = "mahjongcraft.hongkong.rule_catalogue.example.consecutive_kongs"

    /** 槓上自摸的牌例說明。 */
    const val EXAMPLE_REPLACEMENT_WIN: String = "mahjongcraft.hongkong.rule_catalogue.example.replacement"

    /** 搶槓的牌例說明。 */
    const val EXAMPLE_ROBBING_KONG: String = "mahjongcraft.hongkong.rule_catalogue.example.robbing"

    /** 海底撈月的牌例說明。 */
    const val EXAMPLE_LAST_DRAW: String = "mahjongcraft.hongkong.rule_catalogue.example.last_draw"

    /** 圈風的牌例說明。 */
    const val EXAMPLE_ROUND_WIND: String = "mahjongcraft.hongkong.rule_catalogue.example.round_wind"

    /** 門風的牌例說明。 */
    const val EXAMPLE_SEAT_WIND: String = "mahjongcraft.hongkong.rule_catalogue.example.seat_wind"

    /** 門前清的牌例說明。 */
    const val EXAMPLE_WITHOUT_FLOWERS: String = "mahjongcraft.hongkong.rule_catalogue.example.without_flowers"

    /** 門風花的牌例說明。 */
    const val EXAMPLE_SEAT_FLOWERS: String = "mahjongcraft.hongkong.rule_catalogue.example.seat_flowers"

    /** 每個番種的說明。 */
    val FAN_DESCRIPTIONS: Map<HongKongFanType, String> = mapOf(
        HongKongFanType.BigFourWinds to "mahjongcraft.hongkong.rule_catalogue.fan.big_four_winds.description",
        HongKongFanType.SmallFourWinds to "mahjongcraft.hongkong.rule_catalogue.fan.small_four_winds.description",
        HongKongFanType.AllHonors to "mahjongcraft.hongkong.rule_catalogue.fan.all_honors.description",
        HongKongFanType.AllTerminals to "mahjongcraft.hongkong.rule_catalogue.fan.all_terminals.description",
        HongKongFanType.FourConcealedTriplets to "mahjongcraft.hongkong.rule_catalogue.fan.four_concealed_triplets.description",
        HongKongFanType.FourKongs to "mahjongcraft.hongkong.rule_catalogue.fan.four_kongs.description",
        HongKongFanType.HeavenlyHand to "mahjongcraft.hongkong.rule_catalogue.fan.heavenly_hand.description",
        HongKongFanType.EarthlyHand to "mahjongcraft.hongkong.rule_catalogue.fan.earthly_hand.description",
        HongKongFanType.ThirteenOrphans to "mahjongcraft.hongkong.rule_catalogue.fan.thirteen_orphans.description",
        HongKongFanType.ConsecutiveKongWin to "mahjongcraft.hongkong.rule_catalogue.fan.consecutive_kong_win.description",
        HongKongFanType.NineGates to "mahjongcraft.hongkong.rule_catalogue.fan.nine_gates.description",
        HongKongFanType.BigFlowerWin to "mahjongcraft.hongkong.rule_catalogue.fan.big_flower_win.description",
        HongKongFanType.FullFlush to "mahjongcraft.hongkong.rule_catalogue.fan.full_flush.description",
        HongKongFanType.BigThreeDragons to "mahjongcraft.hongkong.rule_catalogue.fan.big_three_dragons.description",
        HongKongFanType.HalfFlush to "mahjongcraft.hongkong.rule_catalogue.fan.half_flush.description",
        HongKongFanType.AllTriplets to "mahjongcraft.hongkong.rule_catalogue.fan.all_triplets.description",
        HongKongFanType.SmallThreeDragons to "mahjongcraft.hongkong.rule_catalogue.fan.small_three_dragons.description",
        HongKongFanType.SmallFlowerWin to "mahjongcraft.hongkong.rule_catalogue.fan.small_flower_win.description",
        HongKongFanType.AllSequences to "mahjongcraft.hongkong.rule_catalogue.fan.all_sequences.description",
        HongKongFanType.MixedTerminals to "mahjongcraft.hongkong.rule_catalogue.fan.mixed_terminals.description",
        HongKongFanType.DragonTriplet to "mahjongcraft.hongkong.rule_catalogue.fan.dragon_triplet.description",
        HongKongFanType.PrevailingWind to "mahjongcraft.hongkong.rule_catalogue.fan.prevailing_wind.description",
        HongKongFanType.SeatWind to "mahjongcraft.hongkong.rule_catalogue.fan.seat_wind.description",
        HongKongFanType.ConcealedHand to "mahjongcraft.hongkong.rule_catalogue.fan.concealed_hand.description",
        HongKongFanType.SelfDraw to "mahjongcraft.hongkong.rule_catalogue.fan.self_draw.description",
        HongKongFanType.KongReplacement to "mahjongcraft.hongkong.rule_catalogue.fan.kong_replacement.description",
        HongKongFanType.RobbingKong to "mahjongcraft.hongkong.rule_catalogue.fan.robbing_kong.description",
        HongKongFanType.LastWallTile to "mahjongcraft.hongkong.rule_catalogue.fan.last_wall_tile.description",
        HongKongFanType.FlowerSet to "mahjongcraft.hongkong.rule_catalogue.fan.flower_set.description",
        HongKongFanType.SeatFlower to "mahjongcraft.hongkong.rule_catalogue.fan.seat_flower.description",
        HongKongFanType.NoFlowers to "mahjongcraft.hongkong.rule_catalogue.fan.no_flowers.description",
    )
}

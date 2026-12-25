package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcasePalette
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongShowcaseTranslationKeys

/** 所有香港麻將例牌展示定義。標題 key 與貼圖都放在香港麻將專屬的命名下，越前面的例牌優先序越高。 */
internal fun hongKongWinCelebrationShowcases(): List<WinCelebrationShowcaseDefinition> = LIMIT_HAND_SHOWCASES.mapIndexed { index, showcase ->
    WinCelebrationShowcaseDefinition(
        cueKey = HongKongWinCelebrationCueIds.limitHand(showcase.type),
        titleTranslationKey = showcase.titleTranslationKey,
        titleImageResourceId = showcase.titleImageResourceId,
        palette = ShowcasePalette(primary = 0xFFFFD45A.toInt(), secondary = 0xFFC32128.toInt(), accent = 0xFFFFFFFF.toInt()),
        priority = LIMIT_HAND_SHOWCASES.size - index,
    )
}

/**
 * 一個香港麻將例牌的展示資料。標題 key 與貼圖逐一寫明，不從番種名稱推導。
 *
 * @property type 展示的番種。
 * @property titleTranslationKey 展示標題的 translation key。
 * @property titleImageResourceId 展示標題貼圖的資源 ID。
 */
private data class HongKongLimitHandShowcase(
    val type: HongKongFanType,
    val titleTranslationKey: String,
    val titleImageResourceId: String,
)

/** 香港麻將例牌展示，依挑選優先序由高到低排列。 */
private val LIMIT_HAND_SHOWCASES = listOf(
    HongKongLimitHandShowcase(HongKongFanType.BigFourWinds, HongKongShowcaseTranslationKeys.BIG_FOUR_WINDS, "mahjongcraft:textures/showcase/hongkong/big_four_winds.png"),
    HongKongLimitHandShowcase(HongKongFanType.SmallFourWinds, HongKongShowcaseTranslationKeys.SMALL_FOUR_WINDS, "mahjongcraft:textures/showcase/hongkong/small_four_winds.png"),
    HongKongLimitHandShowcase(HongKongFanType.AllHonors, HongKongShowcaseTranslationKeys.ALL_HONORS, "mahjongcraft:textures/showcase/hongkong/all_honors.png"),
    HongKongLimitHandShowcase(HongKongFanType.AllTerminals, HongKongShowcaseTranslationKeys.ALL_TERMINALS, "mahjongcraft:textures/showcase/hongkong/all_terminals.png"),
    HongKongLimitHandShowcase(HongKongFanType.FourConcealedTriplets, HongKongShowcaseTranslationKeys.FOUR_CONCEALED_TRIPLETS, "mahjongcraft:textures/showcase/hongkong/four_concealed_triplets.png"),
    HongKongLimitHandShowcase(HongKongFanType.FourKongs, HongKongShowcaseTranslationKeys.FOUR_KONGS, "mahjongcraft:textures/showcase/hongkong/four_kongs.png"),
    HongKongLimitHandShowcase(HongKongFanType.HeavenlyHand, HongKongShowcaseTranslationKeys.HEAVENLY_HAND, "mahjongcraft:textures/showcase/hongkong/heavenly_hand.png"),
    HongKongLimitHandShowcase(HongKongFanType.EarthlyHand, HongKongShowcaseTranslationKeys.EARTHLY_HAND, "mahjongcraft:textures/showcase/hongkong/earthly_hand.png"),
    HongKongLimitHandShowcase(HongKongFanType.ThirteenOrphans, HongKongShowcaseTranslationKeys.THIRTEEN_ORPHANS, "mahjongcraft:textures/showcase/hongkong/thirteen_orphans.png"),
    HongKongLimitHandShowcase(HongKongFanType.ConsecutiveKongWin, HongKongShowcaseTranslationKeys.CONSECUTIVE_KONG_WIN, "mahjongcraft:textures/showcase/hongkong/consecutive_kong_win.png"),
    HongKongLimitHandShowcase(HongKongFanType.NineGates, HongKongShowcaseTranslationKeys.NINE_GATES, "mahjongcraft:textures/showcase/hongkong/nine_gates.png"),
    HongKongLimitHandShowcase(HongKongFanType.BigFlowerWin, HongKongShowcaseTranslationKeys.BIG_FLOWER_WIN, "mahjongcraft:textures/showcase/hongkong/big_flower_win.png"),
)

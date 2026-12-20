package com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcasePalette
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanShowcaseTranslationKeys

/** 所有台灣麻將大牌展示定義。標題 key 與貼圖都放在台灣麻將專屬的命名下，越前面的大牌優先序越高。 */
internal fun taiwanWinCelebrationShowcases(): List<WinCelebrationShowcaseDefinition> = BIG_HAND_SHOWCASES.mapIndexed { index, showcase ->
    WinCelebrationShowcaseDefinition(
        cueKey = TaiwanWinCelebrationCueIds.bigHand(showcase.type),
        titleTranslationKey = showcase.titleTranslationKey,
        titleImageResourceId = showcase.titleImageResourceId,
        palette = ShowcasePalette(primary = 0xFFFFD45A.toInt(), secondary = 0xFFC32128.toInt(), accent = 0xFFFFFFFF.toInt()),
        priority = BIG_HAND_SHOWCASES.size - index,
    )
}

/**
 * 一個台灣麻將大牌的展示資料。標題 key 與貼圖逐一寫明，不從大牌台種名稱推導。
 *
 * @property type 展示的大牌台種。
 * @property titleTranslationKey 展示標題的 translation key。
 * @property titleImageResourceId 展示標題貼圖的資源 ID。
 */
private data class TaiwanBigHandShowcase(
    val type: TaiwanTaiType,
    val titleTranslationKey: String,
    val titleImageResourceId: String,
)

/** 台灣麻將大牌展示，依挑選優先序由高到低排列。 */
private val BIG_HAND_SHOWCASES = listOf(
    TaiwanBigHandShowcase(TaiwanTaiType.HeavenlyWin, TaiwanShowcaseTranslationKeys.HEAVENLY_WIN, "mahjongcraft:textures/showcase/taiwan/heavenly_win.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.EarthlyWin, TaiwanShowcaseTranslationKeys.EARTHLY_WIN, "mahjongcraft:textures/showcase/taiwan/earthly_win.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.HumanWin, TaiwanShowcaseTranslationKeys.HUMAN_WIN, "mahjongcraft:textures/showcase/taiwan/human_win.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.BigWinds, TaiwanShowcaseTranslationKeys.BIG_WINDS, "mahjongcraft:textures/showcase/taiwan/big_winds.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.AllHonors, TaiwanShowcaseTranslationKeys.ALL_HONORS, "mahjongcraft:textures/showcase/taiwan/all_honors.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.EightFlowers, TaiwanShowcaseTranslationKeys.EIGHT_FLOWERS, "mahjongcraft:textures/showcase/taiwan/eight_flowers.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.SevenFlowers, TaiwanShowcaseTranslationKeys.SEVEN_FLOWERS, "mahjongcraft:textures/showcase/taiwan/seven_flowers.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.BigDragons, TaiwanShowcaseTranslationKeys.BIG_DRAGONS, "mahjongcraft:textures/showcase/taiwan/big_dragons.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.LittleWinds, TaiwanShowcaseTranslationKeys.LITTLE_WINDS, "mahjongcraft:textures/showcase/taiwan/little_winds.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.FullFlush, TaiwanShowcaseTranslationKeys.FULL_FLUSH, "mahjongcraft:textures/showcase/taiwan/full_flush.png"),
    TaiwanBigHandShowcase(TaiwanTaiType.FiveConcealedTriplets, TaiwanShowcaseTranslationKeys.FIVE_CONCEALED_TRIPLETS, "mahjongcraft:textures/showcase/taiwan/five_concealed_triplets.png"),
)

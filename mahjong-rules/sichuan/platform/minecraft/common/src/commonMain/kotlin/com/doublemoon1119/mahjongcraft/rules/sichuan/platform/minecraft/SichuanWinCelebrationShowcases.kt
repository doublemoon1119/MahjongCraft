package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcasePalette
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanShowcaseTranslationKeys

/** 所有四川麻將大牌展示定義。標題 key 與貼圖都放在四川麻將專屬的命名下，越前面的大牌優先序越高。 */
internal fun sichuanWinCelebrationShowcases(): List<WinCelebrationShowcaseDefinition> = BIG_HAND_SHOWCASES.mapIndexed { index, showcase ->
    WinCelebrationShowcaseDefinition(
        cueKey = SichuanWinCelebrationCueIds.bigHand(showcase.type),
        titleTranslationKey = showcase.titleTranslationKey,
        titleImageResourceId = showcase.titleImageResourceId,
        palette = ShowcasePalette(primary = 0xFFFFD45A.toInt(), secondary = 0xFFC32128.toInt(), accent = 0xFFFFFFFF.toInt()),
        priority = BIG_HAND_SHOWCASES.size - index,
    )
}

/**
 * 一個四川麻將大牌的展示資料。標題 key 與貼圖逐一寫明，不從大牌番種名稱推導。
 *
 * @property type 展示的大牌番種。
 * @property titleTranslationKey 展示標題的 translation key。
 * @property titleImageResourceId 展示標題貼圖的資源 ID。
 */
private data class SichuanBigHandShowcase(
    val type: SichuanFanType,
    val titleTranslationKey: String,
    val titleImageResourceId: String,
)

/** 四川麻將大牌展示，依挑選優先序由高到低排列。 */
private val BIG_HAND_SHOWCASES = listOf(
    SichuanBigHandShowcase(SichuanFanType.HEAVENLY_WIN, SichuanShowcaseTranslationKeys.HEAVENLY_WIN, "mahjongcraft:textures/showcase/sichuan/heavenly_win.png"),
    SichuanBigHandShowcase(SichuanFanType.EARTHLY_WIN, SichuanShowcaseTranslationKeys.EARTHLY_WIN, "mahjongcraft:textures/showcase/sichuan/earthly_win.png"),
    SichuanBigHandShowcase(SichuanFanType.FULL_FLUSH_SEVEN_PAIRS, SichuanShowcaseTranslationKeys.FULL_FLUSH_SEVEN_PAIRS, "mahjongcraft:textures/showcase/sichuan/full_flush_seven_pairs.png"),
    SichuanBigHandShowcase(SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS, SichuanShowcaseTranslationKeys.TWO_FIVE_EIGHT_ALL_PUNGS, "mahjongcraft:textures/showcase/sichuan/two_five_eight_all_pungs.png"),
)

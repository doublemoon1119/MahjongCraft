package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcasePalette
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoShowcaseTranslationKeys

/** 所有國標麻將大牌展示定義。標題 key 與貼圖都放在國標麻將專屬的命名下，越前面的大牌優先序越高。 */
internal fun guobiaoWinCelebrationShowcases(): List<WinCelebrationShowcaseDefinition> = BIG_HAND_SHOWCASES.mapIndexed { index, showcase ->
    WinCelebrationShowcaseDefinition(
        cueKey = GuobiaoWinCelebrationCueIds.bigHand(showcase.type),
        titleTranslationKey = showcase.titleTranslationKey,
        titleImageResourceId = showcase.titleImageResourceId,
        palette = ShowcasePalette(primary = 0xFFFFD45A.toInt(), secondary = 0xFFC32128.toInt(), accent = 0xFFFFFFFF.toInt()),
        priority = BIG_HAND_SHOWCASES.size - index,
    )
}

/**
 * 一個國標麻將大牌的展示資料。標題 key 與貼圖逐一寫明，不從番種名稱推導。
 *
 * @property type 展示的番種。
 * @property titleTranslationKey 展示標題的 translation key。
 * @property titleImageResourceId 展示標題貼圖的資源 ID。
 */
private data class GuobiaoBigHandShowcase(
    val type: GuobiaoFanType,
    val titleTranslationKey: String,
    val titleImageResourceId: String,
)

/** 國標麻將大牌展示，依挑選優先序由高到低排列。 */
private val BIG_HAND_SHOWCASES = listOf(
    GuobiaoBigHandShowcase(GuobiaoFanType.BigFourWinds, GuobiaoShowcaseTranslationKeys.BIG_FOUR_WINDS, "mahjongcraft:textures/showcase/guobiao/big_four_winds.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.BigThreeDragons, GuobiaoShowcaseTranslationKeys.BIG_THREE_DRAGONS, "mahjongcraft:textures/showcase/guobiao/big_three_dragons.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.AllGreen, GuobiaoShowcaseTranslationKeys.ALL_GREEN, "mahjongcraft:textures/showcase/guobiao/all_green.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.NineGates, GuobiaoShowcaseTranslationKeys.NINE_GATES, "mahjongcraft:textures/showcase/guobiao/nine_gates.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.FourKongs, GuobiaoShowcaseTranslationKeys.FOUR_KONGS, "mahjongcraft:textures/showcase/guobiao/four_kongs.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.SevenShiftedPairs, GuobiaoShowcaseTranslationKeys.SEVEN_SHIFTED_PAIRS, "mahjongcraft:textures/showcase/guobiao/seven_shifted_pairs.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.ThirteenOrphans, GuobiaoShowcaseTranslationKeys.THIRTEEN_ORPHANS, "mahjongcraft:textures/showcase/guobiao/thirteen_orphans.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.AllTerminals, GuobiaoShowcaseTranslationKeys.ALL_TERMINALS, "mahjongcraft:textures/showcase/guobiao/all_terminals.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.LittleFourWinds, GuobiaoShowcaseTranslationKeys.LITTLE_FOUR_WINDS, "mahjongcraft:textures/showcase/guobiao/little_four_winds.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.LittleThreeDragons, GuobiaoShowcaseTranslationKeys.LITTLE_THREE_DRAGONS, "mahjongcraft:textures/showcase/guobiao/little_three_dragons.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.AllHonors, GuobiaoShowcaseTranslationKeys.ALL_HONORS, "mahjongcraft:textures/showcase/guobiao/all_honors.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.FourConcealedPungs, GuobiaoShowcaseTranslationKeys.FOUR_CONCEALED_PUNGS, "mahjongcraft:textures/showcase/guobiao/four_concealed_pungs.png"),
    GuobiaoBigHandShowcase(GuobiaoFanType.PureTerminalChows, GuobiaoShowcaseTranslationKeys.PURE_TERMINAL_CHOWS, "mahjongcraft:textures/showcase/guobiao/pure_terminal_chows.png"),
)

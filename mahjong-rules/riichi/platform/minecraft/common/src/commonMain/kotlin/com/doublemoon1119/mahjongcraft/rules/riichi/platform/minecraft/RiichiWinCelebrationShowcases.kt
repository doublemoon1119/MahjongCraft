package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcasePalette
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiShowcaseTranslationKeys

/** 所有日麻役滿展示定義。標題 key 與貼圖都放在日麻專屬的命名下，越前面的役滿優先序越高。 */
internal fun riichiWinCelebrationShowcases(): List<WinCelebrationShowcaseDefinition> = YAKUMAN_SHOWCASES.mapIndexed { index, showcase ->
    WinCelebrationShowcaseDefinition(
        cueKey = RiichiWinCelebrationCueIds.yakuman(showcase.type),
        titleTranslationKey = showcase.titleTranslationKey,
        titleImageResourceId = showcase.titleImageResourceId,
        palette = ShowcasePalette(primary = 0xFFFFD45A.toInt(), secondary = 0xFFC32128.toInt(), accent = 0xFFFFFFFF.toInt()),
        priority = YAKUMAN_SHOWCASES.size - index,
    )
}

/**
 * 一個日麻役滿的展示資料。標題 key 與貼圖逐一寫明，不從役種名稱推導。
 *
 * @property type 展示的役滿役種。
 * @property titleTranslationKey 展示標題的 translation key。
 * @property titleImageResourceId 展示標題貼圖的資源 ID。
 */
private data class RiichiYakumanShowcase(
    val type: RiichiYakuType,
    val titleTranslationKey: String,
    val titleImageResourceId: String,
)

/** 日麻役滿展示，依挑選優先序由高到低排列。 */
private val YAKUMAN_SHOWCASES = listOf(
    RiichiYakumanShowcase(RiichiYakuType.KokushiMusou13Wait, RiichiShowcaseTranslationKeys.KOKUSHI_MUSOU_13_WAIT, "mahjongcraft:textures/showcase/riichi/kokushi_musou_13_wait.png"),
    RiichiYakumanShowcase(RiichiYakuType.JunseiChurenPoto, RiichiShowcaseTranslationKeys.JUNSEI_CHUREN_POTO, "mahjongcraft:textures/showcase/riichi/junsei_churen_poto.png"),
    RiichiYakumanShowcase(RiichiYakuType.SuuankouTanki, RiichiShowcaseTranslationKeys.SUUANKOU_TANKI, "mahjongcraft:textures/showcase/riichi/suuankou_tanki.png"),
    RiichiYakumanShowcase(RiichiYakuType.Daisuushii, RiichiShowcaseTranslationKeys.DAISUUSHII, "mahjongcraft:textures/showcase/riichi/daisuushii.png"),
    RiichiYakumanShowcase(RiichiYakuType.KokushiMusou, RiichiShowcaseTranslationKeys.KOKUSHI_MUSOU, "mahjongcraft:textures/showcase/riichi/kokushi_musou.png"),
    RiichiYakumanShowcase(RiichiYakuType.ChurenPoto, RiichiShowcaseTranslationKeys.CHUREN_POTO, "mahjongcraft:textures/showcase/riichi/churen_poto.png"),
    RiichiYakumanShowcase(RiichiYakuType.Tsuuiisou, RiichiShowcaseTranslationKeys.TSUUIISOU, "mahjongcraft:textures/showcase/riichi/tsuuiisou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Ryuuiisou, RiichiShowcaseTranslationKeys.RYUUIISOU, "mahjongcraft:textures/showcase/riichi/ryuuiisou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Suuankou, RiichiShowcaseTranslationKeys.SUUANKOU, "mahjongcraft:textures/showcase/riichi/suuankou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Suukantsu, RiichiShowcaseTranslationKeys.SUUKANTSU, "mahjongcraft:textures/showcase/riichi/suukantsu.png"),
    RiichiYakumanShowcase(RiichiYakuType.Shousuushii, RiichiShowcaseTranslationKeys.SHOUSUUSHII, "mahjongcraft:textures/showcase/riichi/shousuushii.png"),
    RiichiYakumanShowcase(RiichiYakuType.Daisangen, RiichiShowcaseTranslationKeys.DAISANGEN, "mahjongcraft:textures/showcase/riichi/daisangen.png"),
    RiichiYakumanShowcase(RiichiYakuType.Chinroutou, RiichiShowcaseTranslationKeys.CHINROUTOU, "mahjongcraft:textures/showcase/riichi/chinroutou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Tenhou, RiichiShowcaseTranslationKeys.TENHOU, "mahjongcraft:textures/showcase/riichi/tenhou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Chiihou, RiichiShowcaseTranslationKeys.CHIIHOU, "mahjongcraft:textures/showcase/riichi/chiihou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Daichisei, RiichiShowcaseTranslationKeys.DAICHISEI, "mahjongcraft:textures/showcase/riichi/daichisei.png"),
    RiichiYakumanShowcase(RiichiYakuType.Renhou, RiichiShowcaseTranslationKeys.RENHOU, "mahjongcraft:textures/showcase/riichi/renhou.png"),
    RiichiYakumanShowcase(RiichiYakuType.Daisharin, RiichiShowcaseTranslationKeys.DAISHARIN, "mahjongcraft:textures/showcase/riichi/daisharin.png"),
    RiichiYakumanShowcase(RiichiYakuType.Daichikurin, RiichiShowcaseTranslationKeys.DAICHIKURIN, "mahjongcraft:textures/showcase/riichi/daichikurin.png"),
    RiichiYakumanShowcase(RiichiYakuType.Daisuurin, RiichiShowcaseTranslationKeys.DAISUURIN, "mahjongcraft:textures/showcase/riichi/daisuurin.png"),
    RiichiYakumanShowcase(RiichiYakuType.IshiNoUeNiMoSannen, RiichiShowcaseTranslationKeys.ISHI_NO_UE_NI_MO_SANNEN, "mahjongcraft:textures/showcase/riichi/ishi_no_ue_ni_mo_sannen.png"),
)

package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType

/** 內建日麻役種顯示名稱的 translation key 單一來源，放在 `mahjongcraft.riichi.yaku.` 底下。 */
object RiichiYakuTranslationKeys {
    /** 每個內建役種對應的 translation key。 */
    private val KEYS: Map<RiichiYakuType, String> = mapOf(
        RiichiYakuType.Dora to "mahjongcraft.riichi.yaku.dora",
        RiichiYakuType.UraDora to "mahjongcraft.riichi.yaku.ura_dora",
        RiichiYakuType.AkaDora to "mahjongcraft.riichi.yaku.aka_dora",
        RiichiYakuType.NukiDora to "mahjongcraft.riichi.yaku.nuki_dora",
        RiichiYakuType.Tanyao to "mahjongcraft.riichi.yaku.tanyao",
        RiichiYakuType.Pinfu to "mahjongcraft.riichi.yaku.pinfu",
        RiichiYakuType.Iipeikou to "mahjongcraft.riichi.yaku.iipeikou",
        RiichiYakuType.Riichi to "mahjongcraft.riichi.yaku.riichi",
        RiichiYakuType.DoubleRiichi to "mahjongcraft.riichi.yaku.double_riichi",
        RiichiYakuType.Ippatsu to "mahjongcraft.riichi.yaku.ippatsu",
        RiichiYakuType.RinshanKaihou to "mahjongcraft.riichi.yaku.rinshan_kaihou",
        RiichiYakuType.Haitei to "mahjongcraft.riichi.yaku.haitei",
        RiichiYakuType.Houtei to "mahjongcraft.riichi.yaku.houtei",
        RiichiYakuType.Chankan to "mahjongcraft.riichi.yaku.chankan",
        RiichiYakuType.MenzenTsumo to "mahjongcraft.riichi.yaku.menzen_tsumo",
        RiichiYakuType.Toitoi to "mahjongcraft.riichi.yaku.toitoi",
        RiichiYakuType.Sanankou to "mahjongcraft.riichi.yaku.sanankou",
        RiichiYakuType.Sankantsu to "mahjongcraft.riichi.yaku.sankantsu",
        RiichiYakuType.SanshokuDoukou to "mahjongcraft.riichi.yaku.sanshoku_doukou",
        RiichiYakuType.SanshokuDoujun to "mahjongcraft.riichi.yaku.sanshoku_doujun",
        RiichiYakuType.Chanta to "mahjongcraft.riichi.yaku.chanta",
        RiichiYakuType.Junchan to "mahjongcraft.riichi.yaku.junchan",
        RiichiYakuType.Honitsu to "mahjongcraft.riichi.yaku.honitsu",
        RiichiYakuType.Ryanpeikou to "mahjongcraft.riichi.yaku.ryanpeikou",
        RiichiYakuType.Ittsuu to "mahjongcraft.riichi.yaku.ittsuu",
        RiichiYakuType.Honroutou to "mahjongcraft.riichi.yaku.honroutou",
        RiichiYakuType.Chinitsu to "mahjongcraft.riichi.yaku.chinitsu",
        RiichiYakuType.Shousangen to "mahjongcraft.riichi.yaku.shousangen",
        RiichiYakuType.Chiitoitsu to "mahjongcraft.riichi.yaku.chiitoitsu",
        RiichiYakuType.RoundWind to "mahjongcraft.riichi.yaku.round_wind",
        RiichiYakuType.SeatWind to "mahjongcraft.riichi.yaku.seat_wind",
        RiichiYakuType.WhiteDragon to "mahjongcraft.riichi.yaku.white_dragon",
        RiichiYakuType.GreenDragon to "mahjongcraft.riichi.yaku.green_dragon",
        RiichiYakuType.RedDragon to "mahjongcraft.riichi.yaku.red_dragon",
        RiichiYakuType.KokushiMusou to "mahjongcraft.riichi.yaku.kokushi_musou",
        RiichiYakuType.ChurenPoto to "mahjongcraft.riichi.yaku.churen_poto",
        RiichiYakuType.Tsuuiisou to "mahjongcraft.riichi.yaku.tsuuiisou",
        RiichiYakuType.Ryuuiisou to "mahjongcraft.riichi.yaku.ryuuiisou",
        RiichiYakuType.Suuankou to "mahjongcraft.riichi.yaku.suuankou",
        RiichiYakuType.Suukantsu to "mahjongcraft.riichi.yaku.suukantsu",
        RiichiYakuType.Shousuushii to "mahjongcraft.riichi.yaku.shousuushii",
        RiichiYakuType.Daisangen to "mahjongcraft.riichi.yaku.daisangen",
        RiichiYakuType.Chinroutou to "mahjongcraft.riichi.yaku.chinroutou",
        RiichiYakuType.Tenhou to "mahjongcraft.riichi.yaku.tenhou",
        RiichiYakuType.Chiihou to "mahjongcraft.riichi.yaku.chiihou",
        RiichiYakuType.KokushiMusou13Wait to "mahjongcraft.riichi.yaku.kokushi_musou_13_wait",
        RiichiYakuType.JunseiChurenPoto to "mahjongcraft.riichi.yaku.junsei_churen_poto",
        RiichiYakuType.SuuankouTanki to "mahjongcraft.riichi.yaku.suuankou_tanki",
        RiichiYakuType.Daisuushii to "mahjongcraft.riichi.yaku.daisuushii",
        RiichiYakuType.TsubameGaeshi to "mahjongcraft.riichi.yaku.tsubame_gaeshi",
        RiichiYakuType.Kanburi to "mahjongcraft.riichi.yaku.kanburi",
        RiichiYakuType.ShiiaruRaotai to "mahjongcraft.riichi.yaku.shiiaru_raotai",
        RiichiYakuType.UumenChii to "mahjongcraft.riichi.yaku.uumen_chii",
        RiichiYakuType.Sanrenkou to "mahjongcraft.riichi.yaku.sanrenkou",
        RiichiYakuType.IsshokuSanjun to "mahjongcraft.riichi.yaku.isshoku_sanjun",
        RiichiYakuType.IipinMoyue to "mahjongcraft.riichi.yaku.iipin_moyue",
        RiichiYakuType.ChuupinRaoyui to "mahjongcraft.riichi.yaku.chuupin_raoyui",
        RiichiYakuType.Renhou to "mahjongcraft.riichi.yaku.renhou",
        RiichiYakuType.Daisharin to "mahjongcraft.riichi.yaku.daisharin",
        RiichiYakuType.Daichikurin to "mahjongcraft.riichi.yaku.daichikurin",
        RiichiYakuType.Daisuurin to "mahjongcraft.riichi.yaku.daisuurin",
        RiichiYakuType.IshiNoUeNiMoSannen to "mahjongcraft.riichi.yaku.ishi_no_ue_ni_mo_sannen",
        RiichiYakuType.Daichisei to "mahjongcraft.riichi.yaku.daichisei",
    )

    /** 取得指定役種的完整 translation key。 */
    fun keyFor(type: RiichiYakuType): String = KEYS.getValue(type)

    /** 流局滿貫的役種名稱 key。流局滿貫不經過一般役種偵測流程，不屬於 [RiichiYakuType]。 */
    const val NAGASHI_MANGAN: String = "mahjongcraft.riichi.yaku.nagashi_mangan"

    /**
     * 取得胡牌詳情役種條目的名稱 key。
     *
     * @param entryId [RiichiWinSettlementIds] 定義的役種或流局滿貫條目 ID。
     * @return 名稱 key。不是日麻役種條目時為 null。
     */
    fun keyForEntry(entryId: String): String? = when (entryId) {
        RiichiWinSettlementIds.NAGASHI_MANGAN -> NAGASHI_MANGAN
        else -> RiichiWinSettlementIds.yakuType(entryId)?.let(::keyFor)
    }

    /** 平台語系資源必須提供的全部役種 translation key。 */
    val ALL: Set<String> = RiichiYakuType.entries.mapTo(mutableSetOf(), ::keyFor) + NAGASHI_MANGAN
}

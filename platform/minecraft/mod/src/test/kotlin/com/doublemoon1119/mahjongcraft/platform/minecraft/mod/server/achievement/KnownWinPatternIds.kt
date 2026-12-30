package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType

/** 各規則和牌詳情的全部條目，與資料包說明比對。 */
internal object KnownWinPatternIds {
    /** 資料包說明中的各節。 */
    val SECTIONS: List<Section> = listOf(
        Section("Riichi yaku", setOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER), RiichiYakuType.entries.map(RiichiWinSettlementIds::yaku).toSet()),
        Section("Taiwan tai patterns", setOf(TaiwanRuleModuleIds.TAIWAN), TaiwanTaiType.entries.map(TaiwanWinSettlementIds::tai).toSet()),
        Section("Sichuan fan", setOf(SichuanRuleModuleIds.SICHUAN), SichuanFanType.entries.map(SichuanWinSettlementIds::fan).toSet()),
        Section("Guobiao fan", setOf(GuobiaoRuleModuleIds.GUOBIAO), GuobiaoFanType.entries.map(GuobiaoWinSettlementIds::fan).toSet()),
        Section("Hong Kong fan", setOf(HongKongRuleModuleIds.HONG_KONG), HongKongFanType.entries.map(HongKongWinSettlementIds::fan).toSet()),
    )

    /**
     * 資料包說明中的一節。
     *
     * @property title 標題。
     * @property ruleModuleIds 使用這些條目的規則模組。
     * @property entryIds 全部條目，包括不累計次數的條目。
     */
    class Section(val title: String, val ruleModuleIds: Set<String>, val entryIds: Set<String>)
}

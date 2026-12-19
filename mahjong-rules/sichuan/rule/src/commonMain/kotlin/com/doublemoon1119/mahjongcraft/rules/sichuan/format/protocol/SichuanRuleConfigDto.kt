package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MultiRonPolicyDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [SichuanRuleConfig] 的網路 DTO。起始手牌張數、保留區張數、玩家人數與暗槓揭示是規則固定值，不傳送。
 *
 * @property exchangeThree 是否換三張。
 * @property afterWin 有人和牌之後這一局怎麼繼續。
 * @property voidSuit 是否要定缺。
 * @property sevenPairs 是否承認七對。
 * @property heavenlyAndEarthlyWins 是否計天胡、地胡。
 * @property exchangeDirection 換三張時把牌交給哪一家。
 * @property kanTransfer 槓後打出的牌被和時是否轉移槓錢。
 * @property kanRefundWhenNotReady 流局時沒聽牌的人是否退回槓錢。
 * @property flowerPigCheck 流局時是否查花豬。
 * @property notReadyCheck 流局時是否查沒聽牌的人。
 * @property passedWinRestriction 是否限制過水後和牌。
 * @property freeDiscardAfterWin 血流成河時和過牌的人是否可以自由換牌。
 * @property minimumWinConstraint 和牌所需的最低番數。
 * @property scoreConfig 計分設定。
 * @property gameLength 一場打幾局。
 * @property multiRonPolicy 一炮多響時的處理方式。
 */
@Serializable
@SerialName("mahjongcraft:sichuan/rule_config")
data class SichuanRuleConfigDto(
    val exchangeThree: Boolean,
    val afterWin: SichuanAfterWinDto,
    val voidSuit: Boolean,
    val sevenPairs: Boolean,
    val heavenlyAndEarthlyWins: Boolean,
    val exchangeDirection: SichuanExchangeDirectionDto,
    val kanTransfer: Boolean,
    val kanRefundWhenNotReady: Boolean,
    val flowerPigCheck: Boolean,
    val notReadyCheck: Boolean,
    val passedWinRestriction: Boolean,
    val freeDiscardAfterWin: Boolean,
    val minimumWinConstraint: Int,
    val scoreConfig: SichuanScoreConfigDto,
    val gameLength: SichuanGameLengthDto,
    val multiRonPolicy: MultiRonPolicyDto,
) : MahjongRuleConfigDto

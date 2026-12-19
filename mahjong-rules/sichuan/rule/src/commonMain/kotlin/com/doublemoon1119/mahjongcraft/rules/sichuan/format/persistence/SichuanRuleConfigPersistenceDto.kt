package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.MultiRonPolicyPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [SichuanRuleConfig] 的 persistence DTO。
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
 * @property baseScore 底分。
 * @property fanCap 封頂番數。
 * @property selfDrawBonus 自摸時多付的方式。
 * @property initialScore 每位玩家開局的分數。
 * @property totalRounds 一場打幾局。
 * @property multiRonPolicy 一炮多響時的處理方式。
 */
@Serializable
@SerialName("sichuan_rule_config")
data class SichuanRuleConfigPersistenceDto(
    val exchangeThree: Boolean,
    val afterWin: SichuanAfterWinPersistenceDto,
    val voidSuit: Boolean,
    val sevenPairs: Boolean,
    val heavenlyAndEarthlyWins: Boolean,
    val exchangeDirection: SichuanExchangeDirectionPersistenceDto,
    val kanTransfer: Boolean,
    val kanRefundWhenNotReady: Boolean,
    val flowerPigCheck: Boolean,
    val notReadyCheck: Boolean,
    val passedWinRestriction: Boolean,
    val freeDiscardAfterWin: Boolean,
    val minimumWinConstraint: Int,
    val baseScore: Int,
    val fanCap: Int,
    val selfDrawBonus: SichuanSelfDrawBonusPersistenceDto,
    val initialScore: Int,
    val totalRounds: Int,
    val multiRonPolicy: MultiRonPolicyPersistenceDto,
)

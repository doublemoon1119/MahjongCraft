package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.validate

/**
 * 四川麻將的規則設定。
 *
 * @property exchangeThree 是否換三張：發完牌後每人拿出三張同花色的牌，交給 [exchangeDirection] 決定的玩家。
 * @property afterWin 有人和牌之後這一局怎麼繼續。
 * @property voidSuit 是否要定缺：開局選一門花色，手上有那一門的牌時要先打掉，也不能和牌。
 * @property sevenPairs 是否承認七對。
 * @property heavenlyAndEarthlyWins 是否計天胡、地胡。
 * @property exchangeDirection 換三張時把牌交給哪一家。
 * @property kanTransfer 槓後打出的牌被和時，這次槓收到的槓錢是否轉給和牌的人。
 * @property kanRefundWhenNotReady 流局時沒聽牌的人是否退回這局收到的槓錢。
 * @property flowerPigCheck 流局時手上還有缺門牌的人（花豬）是否付給其他不是花豬的人封頂的分數。
 * @property notReadyCheck 流局時沒聽牌的人是否付給每位聽牌的人該人可能和到的最高分數。
 * @property passedWinRestriction 放過一次和牌後，到自己下次摸牌前是否不能和同等或更低分數的牌。
 * @property freeDiscardAfterWin 血流成河時，和過牌的人是否可以自由換牌。否時只能打剛摸的牌，不能碰、明槓，暗槓與補槓
 *   必須用剛摸的牌而且不改變聽的牌。其他和牌後的玩法不看這一項。
 * @property minimumWinConstraint 和牌所需的最低番數，不可超過封頂番數（[SichuanScoreConfig.fanCap]）：番數照封頂計，超過封頂的最低番數會讓每手牌都不能和。
 * @property scoreConfig 計分設定。
 * @property gameLength 一場打幾局。
 * @property multiRonPolicy 一炮多響時的處理方式，預設同一張牌的和牌者都成立。
 */
data class SichuanRuleConfig(
    val exchangeThree: Boolean = true,
    val afterWin: SichuanAfterWin = SichuanAfterWin.BLOOD_BATTLE,
    val voidSuit: Boolean = true,
    val sevenPairs: Boolean = true,
    val heavenlyAndEarthlyWins: Boolean = false,
    val exchangeDirection: SichuanExchangeDirection = SichuanExchangeDirection.RANDOM,
    val kanTransfer: Boolean = true,
    val kanRefundWhenNotReady: Boolean = true,
    val flowerPigCheck: Boolean = true,
    val notReadyCheck: Boolean = true,
    val passedWinRestriction: Boolean = true,
    val freeDiscardAfterWin: Boolean = false,
    override val minimumWinConstraint: Int = 0,
    override val scoreConfig: SichuanScoreConfig = SichuanScoreConfig(),
    override val gameLength: SichuanGameLength = SichuanGameLength(),
    override val multiRonPolicy: MultiRonPolicy = MultiRonPolicy(
        doubleRonResolution = RonResolution.ALL_WINNERS,
        tripleRonResolution = RonResolution.ALL_WINNERS,
    ),
) : MahjongRuleConfig {
    override val initialHandSize: Int = 13
    override val reservedTileCount: Int = 0
    override val minPlayers: Int = 4
    override val maxPlayers: Int = 4
    override val revealsClosedKanTiles: Boolean = false

    init {
        validate()
        require(minimumWinConstraint <= scoreConfig.fanCap) { "Minimum fan ($minimumWinConstraint) must not exceed the fan cap (${scoreConfig.fanCap})" }
    }
}

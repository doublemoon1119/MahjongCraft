package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.validate

/**
 * 四川麻將的規則設定。
 *
 * [variant] 為 [SichuanVariant.DISCARD_THREE] 時手上只剩 10 張，[sevenPairs] 與 [voidSuit] 不看設定值，
 * 改用 [sevenPairsAllowed] 與 [voidSuitRequired] 的結果。
 *
 * @property variant 開局時的玩法。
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
 * @property minimumWinConstraint 和牌所需的最低番數。
 * @property scoreConfig 計分設定。
 * @property gameLength 一場打幾局。
 * @property multiRonPolicy 一炮多響時的處理方式，預設同一張牌的和牌者都成立。
 */
data class SichuanRuleConfig(
    val variant: SichuanVariant = SichuanVariant.THREE_TILE_EXCHANGE,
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

    /** 這個設定下是否承認七對。打三張後手上只剩 10 張，做不成七對。 */
    val sevenPairsAllowed: Boolean get() = sevenPairs && variant != SichuanVariant.DISCARD_THREE

    /** 這個設定下是否要定缺。打三張一定要定缺。 */
    val voidSuitRequired: Boolean get() = voidSuit || variant == SichuanVariant.DISCARD_THREE

    /** 和牌所需的面子數：一般為 4 組，打三張後為 3 組。 */
    val targetMelds: Int get() = if (variant == SichuanVariant.DISCARD_THREE) DISCARD_THREE_TARGET_MELDS else STANDARD_TARGET_MELDS

    init {
        validate()
    }

    private companion object {
        /** 一般和牌所需的面子數。 */
        const val STANDARD_TARGET_MELDS = 4

        /** 打三張後和牌所需的面子數。 */
        const val DISCARD_THREE_TARGET_MELDS = 3
    }
}

package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.validate

/**
 * 國標麻將的規則設定。
 *
 * @property useFlowerTiles 是否使用八張花牌。
 * @property optionalFlowerReplacement 玩家是否可以不補花。沒有使用花牌時不作用，見 [canKeepFlowers]。
 * @property minimumWinConstraint 起和番數，不計花牌。標準為 8 番，可以調低，不能調高。
 * @property gameLength 一場打幾局。
 */
data class GuobiaoRuleConfig(
    val useFlowerTiles: Boolean = true,
    val optionalFlowerReplacement: Boolean = false,
    override val minimumWinConstraint: Int = STANDARD_MINIMUM_FAN,
    override val gameLength: GuobiaoGameLength = GuobiaoGameLength.OneGame,
) : MahjongRuleConfig {
    /** 摸到花牌後是否由玩家決定補花、留在手上或直接打出。為 false 時花牌一律自動補。 */
    val canKeepFlowers: Boolean get() = useFlowerTiles && optionalFlowerReplacement

    override val scoreConfig: GuobiaoScoreConfig get() = GuobiaoScoreConfig
    override val initialHandSize: Int get() = 13
    override val reservedTileCount: Int get() = 0
    override val minPlayers: Int get() = 4
    override val maxPlayers: Int get() = 4
    override val revealsClosedKanTiles: Boolean get() = false

    /** 同一張牌只有一人能和，由打牌者之後最近的玩家和牌。 */
    override val multiRonPolicy: MultiRonPolicy
        get() = MultiRonPolicy(doubleRonResolution = RonResolution.NEAREST_WINNER, tripleRonResolution = RonResolution.NEAREST_WINNER)

    init {
        validate()
        require(minimumWinConstraint in 1..STANDARD_MINIMUM_FAN) { "Minimum fan ($minimumWinConstraint) must be between 1 and $STANDARD_MINIMUM_FAN" }
    }

    /** 規則固定值。 */
    companion object {
        /** 標準的起和番數。 */
        const val STANDARD_MINIMUM_FAN: Int = 8
    }
}

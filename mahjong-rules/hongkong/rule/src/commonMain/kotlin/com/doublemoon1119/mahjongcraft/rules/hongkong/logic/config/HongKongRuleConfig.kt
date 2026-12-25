package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.validate

/**
 * 香港麻將的規則設定。
 *
 * @property useFlowerTiles 是否使用八張花牌。不使用時改計門前清。
 * @property multipleWinners 多人食同一張牌時是否都算。為 false 時只有打牌者之後最近的玩家食糊。
 * @property liability 是否採用十二章包與大三元包。
 * @property dealerRepeats 莊家食糊後是否續莊。流局一律換莊。
 * @property minimumWinConstraint 起糊番數，包含花牌的番數。標準為 3 番，可以調低，不能調高。
 * @property gameLength 一場打幾局。
 * @property scoreConfig 計分設定。
 */
data class HongKongRuleConfig(
    val useFlowerTiles: Boolean = true,
    val multipleWinners: Boolean = false,
    val liability: Boolean = true,
    val dealerRepeats: Boolean = false,
    override val minimumWinConstraint: Int = STANDARD_MINIMUM_FAN,
    override val gameLength: HongKongGameLength = HongKongGameLength.OneGame,
    override val scoreConfig: HongKongScoreConfig = HongKongScoreConfig(),
) : MahjongRuleConfig {
    override val initialHandSize: Int get() = 13

    override val reservedTileCount: Int get() = 0

    override val minPlayers: Int get() = 4

    override val maxPlayers: Int get() = 4

    override val revealsClosedKanTiles: Boolean get() = true

    override val multiRonPolicy: MultiRonPolicy
        get() {
            val resolution = if (multipleWinners) RonResolution.ALL_WINNERS else RonResolution.NEAREST_WINNER
            return MultiRonPolicy(doubleRonResolution = resolution, tripleRonResolution = resolution)
        }

    init {
        validate()
        require(minimumWinConstraint in MINIMUM_FAN_RANGE) { "Minimum fan ($minimumWinConstraint) must be in $MINIMUM_FAN_RANGE" }
    }

    /** 規則固定值。 */
    companion object {
        /** 標準的起糊番數。 */
        const val STANDARD_MINIMUM_FAN: Int = 3

        /** 可以使用的起糊番數。 */
        val MINIMUM_FAN_RANGE: IntRange = 1..STANDARD_MINIMUM_FAN
    }
}

package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig

/**
 * 四川麻將的計分設定。一手牌的分數為底分乘以 2 的番數次方，番數超過封頂時以封頂計。
 *
 * @property baseScore 底分。
 * @property fanCap 封頂番數。
 * @property selfDrawBonus 自摸時多付的方式。
 * @property initialScore 每位玩家開局的分數。
 * @property bustThreshold 四川麻將不會被擊飛，固定為 null。
 */
data class SichuanScoreConfig(
    val baseScore: Int = 1,
    val fanCap: Int = 3,
    val selfDrawBonus: SichuanSelfDrawBonus = SichuanSelfDrawBonus.ADD_BASE,
    override val initialScore: Int = 0,
) : ScoreConfig {
    override val bustThreshold: Int? = null

    init {
        require(baseScore > 0) { "Base score must be positive" }
        require(fanCap >= 0) { "Fan cap must not be negative" }
    }
}

package com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.MultiRonPolicyPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [TaiwanRuleConfig] 的完整 persistence DTO。
 *
 * @property useFlowerTiles 是否使用花牌。
 * @property fourWindsAbortiveDraw 是否啟用四風連打流局。
 * @property kanClearsPassedWin 暗槓或加槓前後等待牌相同時，是否額外解除過水。
 * @property generalReadyDeclaration 是否可在天聽、地聽以外的時機宣告聽牌（報聽）並計報聽台。
 * @property paoLiability 是否採用大三元、大四喜的包牌。
 * @property minimumWinConstraint 和牌所需的最低台數限制。
 * @property baseScore 和牌的基本分數。
 * @property pointPerTai 每一台增加的分數。
 * @property initialScore 對局開始時每位玩家的分數。
 * @property bustThreshold 低於此分數時判定為擊飛。沒有設定時為 null。
 * @property gameLength 對局長度。
 * @property multiRonPolicy 一炮多響的處理方式。
 */
@Serializable
@SerialName("taiwan_rule_config")
data class TaiwanRuleConfigPersistenceDto(
    val useFlowerTiles: Boolean,
    val fourWindsAbortiveDraw: Boolean,
    val kanClearsPassedWin: Boolean,
    val generalReadyDeclaration: Boolean,
    val paoLiability: Boolean,
    val minimumWinConstraint: Int,
    val baseScore: Int,
    val pointPerTai: Int,
    val initialScore: Int,
    val bustThreshold: Int?,
    val gameLength: TaiwanGameLengthPersistenceDto,
    val multiRonPolicy: MultiRonPolicyPersistenceDto,
)

package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MultiRonPolicyDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [RiichiRuleConfig] 的完整網路 DTO。起始手牌張數、王牌張數、玩家人數與暗槓揭示欄位還原時使用規則固定值。
 *
 * @property initialHandSize 起始手牌張數。
 * @property reservedTileCount 規則保留區的牌張數。
 * @property scoreConfig 計分設定。
 * @property gameLength 對局長度。
 * @property minimumWinConstraint 和牌所需的最低翻數或點數限制。
 * @property minPlayers 最少玩家數量。
 * @property maxPlayers 最多玩家數量。
 * @property multiRonPolicy 多家榮和處理政策。
 * @property redDoraCount 赤寶牌數量。
 * @property allowOpenTanyao 是否允許副露斷么九。
 * @property useLocalYaku 是否使用本地役種。
 * @property revealsClosedKanTiles 暗槓時是否揭示牌面。
 * @property transparentTiles 是否使用透明牌。
 * @property buildsWall 是否砌牌牆。
 * @property paoLiability 是否採用包牌。
 */
@Serializable
@SerialName("mahjongcraft:riichi/rule_config")
data class RiichiRuleConfigDto(
    val initialHandSize: Int,
    val reservedTileCount: Int,
    val scoreConfig: RiichiScoreConfigDto,
    val gameLength: GameLengthDto,
    val minimumWinConstraint: Int,
    val minPlayers: Int,
    val maxPlayers: Int,
    val multiRonPolicy: MultiRonPolicyDto,
    val redDoraCount: Int,
    val allowOpenTanyao: Boolean,
    val useLocalYaku: Boolean,
    val revealsClosedKanTiles: Boolean,
    val transparentTiles: Boolean,
    val buildsWall: Boolean,
    val paoLiability: Boolean,
) : MahjongRuleConfigDto

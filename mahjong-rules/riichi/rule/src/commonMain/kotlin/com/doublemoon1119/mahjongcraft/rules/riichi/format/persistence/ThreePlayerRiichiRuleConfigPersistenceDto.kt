package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0.MultiRonPolicyPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [ThreePlayerRiichiRuleConfig] 的完整 persistence DTO。
 *
 * @property redDoraCount 紅寶牌數量。
 * @property allowOpenTanyao 是否允許副露斷么九。
 * @property useLocalYaku 是否啟用規則專屬役種。
 * @property minimumWinConstraint 和牌所需的最低翻數限制。
 * @property initialScore 對局開始時每位玩家的分數。
 * @property bustThreshold 低於此分數時判定為擊飛。沒有設定時為 null。
 * @property minPointsToWin 和牌至少需要的基本分數。
 * @property notenPenaltyUnit 流局未聽罰符的單位分數。
 * @property gameLength 對局長度。
 * @property multiRonPolicy 一炮多響的處理方式。
 * @property transparentTiles 是否使用透明牌。
 * @property buildsWall 是否砌牌牆。
 * @property paoLiability 是否採用包牌。舊資料沒有這個欄位，視為採用。
 */
@Serializable
@SerialName("three_player_riichi_rule_config")
data class ThreePlayerRiichiRuleConfigPersistenceDto(
    val redDoraCount: Int,
    val allowOpenTanyao: Boolean,
    val useLocalYaku: Boolean,
    val minimumWinConstraint: Int,
    val initialScore: Int,
    val bustThreshold: Int?,
    val minPointsToWin: Int,
    val notenPenaltyUnit: Int,
    val gameLength: RiichiGameLengthPersistenceDto,
    val multiRonPolicy: MultiRonPolicyPersistenceDto,
    val transparentTiles: Boolean,
    val buildsWall: Boolean,
    val paoLiability: Boolean = true,
)

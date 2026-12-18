package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [SichuanScoreConfig] 的網路 DTO。
 *
 * @property baseScore 底分。
 * @property fanCap 封頂番數。
 * @property selfDrawBonus 自摸時多付的方式。
 * @property initialScore 每位玩家開局的分數。
 */
@Serializable
@SerialName("mahjongcraft:sichuan/score_config")
data class SichuanScoreConfigDto(
    val baseScore: Int,
    val fanCap: Int,
    val selfDrawBonus: SichuanSelfDrawBonusDto,
    val initialScore: Int,
) : ScoreConfigDto

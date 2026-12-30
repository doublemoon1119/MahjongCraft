package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsConditionsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto

/**
 * 對局數據畫面選擇的查詢條件。
 *
 * @property ruleModuleId 規則模組 ID。null 時由伺服器選最近打過的規則。
 * @property humans 依真人玩家人數的篩選。
 * @property recentOnly 是否只計算最近 [RECENT_MATCH_LIMIT] 場。
 */
internal data class PlayerStatisticsConditions(
    val ruleModuleId: String? = null,
    val humans: StatisticsHumanFilterDto = StatisticsHumanFilterDto.ALL,
    val recentOnly: Boolean = false,
) {
    /** @return 線路資料。 */
    fun toDto(): StatisticsConditionsDto = StatisticsConditionsDto(
        ruleModuleId = ruleModuleId,
        humans = humans,
        recentMatchLimit = if (recentOnly) RECENT_MATCH_LIMIT else null,
    )

    internal companion object {
        /** 「最近幾場」的場數。 */
        const val RECENT_MATCH_LIMIT: Int = 100
    }
}

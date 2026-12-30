package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

/**
 * 玩家一個已成立的動作，用來計算 [PlayerStatisticsItem.RoundShare]。
 *
 * @property type 動作種類。
 * @property extensionActionId 規則擴充動作的 ID。其他動作為 null。
 */
data class StatisticsAction(
    val type: StatisticsActionType,
    val extensionActionId: String? = null,
) {
    init {
        require((extensionActionId != null) == (type == StatisticsActionType.EXTENSION)) { "Only extension actions have an extension action ID" }
    }
}
